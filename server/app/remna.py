"""
Клиент Remnawave 3.x.

Отличия 3.x от 2.x, учтённые здесь:
  • пользователь определяется числовым id (uuid убран); PATCH /api/users принимает {"id": ...};
  • поиск по telegramId — через GET /api/users/stream?telegramId=…;
  • HWID: GET /api/hwid/devices/{userId}, POST /api/hwid/devices/delete {"userId", "hwid"};
  • DELETE и массовые операции отвечают без тела.
Поля ответа читаются терпимо (несколько возможных имён), чтобы мелкие изменения схемы не ломали бота.
"""
import json
import time
from datetime import datetime, timedelta, timezone

from . import config
from .http import HttpError, request


class RemnaError(Exception):
    def __init__(self, status: int, msg: str):
        super().__init__(f"Remnawave {status}: {msg[:300]}")
        self.status = status


def _headers() -> dict:
    return {
        "Authorization": f"Bearer {config.REMNA_TOKEN}",
        # панель за обратным прокси ждёт эти заголовки при обращении по http
        "X-Forwarded-Proto": "https",
        "X-Forwarded-For": "127.0.0.1",
        **config.REMNA_EXTRA_HEADERS,
    }


async def _call(method: str, path: str, body=None):
    code, raw, _ = await request(method, config.REMNA_URL + path, json_body=body, headers=_headers())
    if code >= 400:
        raise RemnaError(code, raw.decode(errors="replace"))
    if not raw:
        return None
    data = json.loads(raw)
    return data.get("response", data) if isinstance(data, dict) else data


def iso(dt: datetime) -> str:
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.000Z")


def parse_dt(s: str | None) -> datetime | None:
    if not s:
        return None
    try:
        return datetime.fromisoformat(s.replace("Z", "+00:00"))
    except ValueError:
        return None


# ── поля пользователя ─────────────────────────────────────────

def uid(u: dict) -> int:
    return int(u.get("id"))


def used_bytes(u: dict) -> int:
    t = u.get("userTraffic") or {}
    return int(t.get("usedTrafficBytes") or u.get("usedTrafficBytes") or 0)


def limit_bytes(u: dict) -> int:
    return int(u.get("trafficLimitBytes") or 0)


def days_left(u: dict) -> int | None:
    exp = parse_dt(u.get("expireAt"))
    if not exp:
        return None
    if exp.year >= 2099:
        return None  # «навсегда»
    return max(0, int((exp - datetime.now(timezone.utc)).total_seconds() // 86400))


def status(u: dict) -> str:
    return (u.get("status") or "ACTIVE").upper()


def sub_url(u: dict) -> str:
    return u.get("subscriptionUrl") or f"{config.SUB_URL}/{u.get('shortUuid')}"


# ── запросы ───────────────────────────────────────────────────

async def user_by_short(short: str) -> dict | None:
    try:
        return await _call("GET", f"/api/users/by-short-uuid/{short}")
    except RemnaError as e:
        if e.status == 404:
            return None
        raise


async def user_by_id(user_id: int) -> dict | None:
    try:
        return await _call("GET", f"/api/users/{user_id}")
    except RemnaError as e:
        if e.status == 404:
            return None
        raise


async def users_by_tg(tg_id: int) -> list[dict]:
    r = await _call("GET", f"/api/users/stream?telegramId={tg_id}&size=10")
    if isinstance(r, list):
        return r
    if isinstance(r, dict):
        for k in ("users", "items", "records", "data"):
            if isinstance(r.get(k), list):
                return r[k]
    return []


async def create_user(username: str, days: int, tg_id: int | None = None, description: str = "") -> dict:
    body = {
        "username": username,
        "expireAt": iso(datetime.now(timezone.utc) + timedelta(days=days)),
        "trafficLimitBytes": 0,
        "trafficLimitStrategy": "NO_RESET",
        "hwidDeviceLimit": config.DEVICE_LIMIT,
        "description": description or "BlackDemon bot",
    }
    if tg_id:
        body["telegramId"] = tg_id
    if config.REMNA_SQUADS:
        body["activeInternalSquads"] = config.REMNA_SQUADS
    return await _call("POST", "/api/users", body)


async def update_user(user_id: int, **fields) -> dict:
    return await _call("PATCH", "/api/users", {"id": user_id, **fields})


async def extend(user: dict, days: int) -> dict:
    """Продление: к текущему сроку (если ещё активен) или от сегодня."""
    now = datetime.now(timezone.utc)
    exp = parse_dt(user.get("expireAt")) or now
    base = exp if exp > now else now
    return await update_user(uid(user), expireAt=iso(base + timedelta(days=days)), status="ACTIVE")


async def devices(user_id: int) -> list[dict]:
    r = await _call("GET", f"/api/hwid/devices/{user_id}")
    if isinstance(r, dict):
        return r.get("devices") or []
    return r or []


async def delete_device(user_id: int, hwid: str) -> bool:
    try:
        await _call("POST", "/api/hwid/devices/delete", {"userId": user_id, "hwid": hwid})
        return True
    except RemnaError:
        return False


_nodes_cache: tuple[float, list] = (0.0, [])


async def nodes() -> list[dict]:
    """Список нод с кэшем на 20 с — приложение опрашивает часто."""
    global _nodes_cache
    if time.time() - _nodes_cache[0] < 20:
        return _nodes_cache[1]
    r = await _call("GET", "/api/nodes")
    lst = r if isinstance(r, list) else (r or {}).get("nodes", [])
    _nodes_cache = (time.time(), lst)
    return lst


async def announce() -> str:
    """Объявление из настроек подписки панели (happAnnounce / announce). Пусто — нет объявления."""
    r = await _call("GET", "/api/subscription-settings")
    r = r or {}
    return str(r.get("happAnnounce") or r.get("announce") or "")


__all__ = ["RemnaError", "HttpError"]
