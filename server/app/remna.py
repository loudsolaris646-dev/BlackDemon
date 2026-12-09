"""
Доступ к клиентам и нодам BlackDemon для бота, сайта, кабинета, Mini App и API приложения.

Раньше это был HTTP-клиент Remnawave. Теперь данные живут в собственной панели BlackDemon Control
(app/panel) в той же базе, поэтому всё работает локально, без сетевых запросов и без Remnawave.
Имена функций и форма ответов (как у Remnawave 3.x) сохранены — остальной код сервиса не менялся.
"""
from datetime import datetime, timezone

from . import config
from .http import HttpError
from .panel import core, db


class RemnaError(Exception):
    def __init__(self, status: int, msg: str):
        super().__init__(f"panel {status}: {msg[:300]}")
        self.status = status


def iso(dt: datetime) -> str:
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.000Z")


def parse_dt(s: str | None) -> datetime | None:
    if not s:
        return None
    try:
        return datetime.fromisoformat(s.replace("Z", "+00:00"))
    except ValueError:
        return None


def to_rw(u: dict | None) -> dict | None:
    """Строка users панели → словарь в формате Remnawave 3.x, который ждёт остальной код."""
    if not u:
        return None
    v = core.user_view(u)
    v["userTraffic"] = {"usedTrafficBytes": u["used_bytes"], "lifetimeUsedTrafficBytes": u["lifetime_bytes"],
                        "onlineAt": core.iso(u["online_at"])}
    return v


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


# ── запросы (async — как раньше; внутри — локальная база) ─────

async def user_by_short(short: str) -> dict | None:
    return to_rw(db.one("SELECT * FROM users WHERE short_uuid=?", (short,)))


async def user_by_id(user_id: int) -> dict | None:
    return to_rw(db.one("SELECT * FROM users WHERE id=?", (int(user_id),)))


async def users_by_tg(tg_id: int) -> list[dict]:
    return [to_rw(u) for u in db.q("SELECT * FROM users WHERE telegram_id=? ORDER BY expire_at DESC", (tg_id,))]


async def create_user(username: str, days: int, tg_id: int | None = None, description: str = "") -> dict:
    if not core.service_ready():
        # до переезда с Remnawave новых клиентов не заводим: их номера совпали бы с переносимыми
        raise RemnaError(503, "панель ещё не готова: завершите переезд с Remnawave")
    u = core.create_user(username, days=days, telegram_id=tg_id, description=description or "BlackDemon bot",
                         device_limit=config.DEVICE_LIMIT)   # значение из панели («Настройки»)
    return to_rw(u)


_FIELDS = {"expireAt": "expire_at", "status": "status", "trafficLimitBytes": "traffic_limit",
           "hwidDeviceLimit": "device_limit", "description": "description", "telegramId": "telegram_id",
           "username": "username", "trafficLimitStrategy": "reset_strategy"}


async def update_user(user_id: int, **fields) -> dict:
    f = {}
    for k, v in fields.items():
        if k not in _FIELDS:
            continue
        if k == "expireAt":
            v = core.parse_ts(v)
            f["notified"] = "{}"
        if k == "status":
            v = "DISABLED" if str(v).upper() == "DISABLED" else "ACTIVE"
        f[_FIELDS[k]] = v
    return to_rw(core.update_user(int(user_id), **f))


async def extend(user: dict, days: int) -> dict:
    """Продление: к текущему сроку (если ещё активен) или от сегодня; подписка включается."""
    return to_rw(core.extend_user(uid(user), int(days)))


async def devices(user_id: int) -> list[dict]:
    return [{"hwid": d["hwid"], "platform": d["platform"] or "", "osVersion": d["os_version"] or "",
             "deviceModel": d["model"] or "", "userAgent": d["user_agent"] or "",
             "createdAt": core.iso(d["created_at"]), "updatedAt": core.iso(d["last_seen"])}
            for d in core.devices(int(user_id))]


async def delete_device(user_id: int, hwid: str) -> bool:
    return core.delete_device(int(user_id), hwid)


async def nodes() -> list[dict]:
    """Ноды в формате Remnawave + живые данные мониторинга панели (пинг, нагрузка)."""
    import time
    out = []
    for n in db.q("SELECT * FROM nodes ORDER BY sort, id"):
        alive = bool(n["online"]) and (n["last_seen"] or 0) > time.time() - 120
        sysinfo = core.jload(n["sys"], {})
        out.append({"uuid": n["uuid"], "name": n["name"], "address": n["address"], "countryCode": n["country"],
                    "isConnected": alive, "isNodeOnline": alive, "isDisabled": not n["enabled"],
                    "usersOnline": n["users_online"], "xrayVersion": n["xray_version"],
                    "trafficUsedBytes": n["used_bytes"], "trafficLimitBytes": n["traffic_limit"],
                    "pingMs": n["ping_ms"], "load": (sysinfo.get("load") or [None])[0]})
    return out


async def announce() -> str:
    """Объявление (раздел «Уведомления» панели): заголовок подписки + автоновости бота."""
    return core.announce()


__all__ = ["RemnaError", "HttpError"]
