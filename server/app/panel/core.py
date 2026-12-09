"""Ядро BlackDemon Control: клиенты, устройства, статусы, сборка конфигов нод, синхронизация с агентами,
учёт трафика, подписки. Им пользуются панель, бот, сайт, кабинет и API приложения (через app/remna.py)."""
import asyncio
import copy
import hashlib
import json
import logging
import secrets
import time
import uuid as uuidlib
from datetime import datetime, timezone

import httpx

from . import config, db, pki, telegram
from . import templates_lib as tl

log = logging.getLogger("bd.core")
GB = 1024 ** 3


# ====================================================================== утилиты
def now() -> int:
    return int(time.time())


def iso(ts: int | None) -> str | None:
    if not ts:
        return None
    return datetime.fromtimestamp(ts, timezone.utc).isoformat().replace("+00:00", "Z")


def parse_ts(v) -> int | None:
    if v in (None, ""):
        return None
    if isinstance(v, (int, float)):
        return int(v)
    return int(datetime.fromisoformat(str(v).replace("Z", "+00:00")).timestamp())


def new_short() -> str:
    return secrets.token_urlsafe(18).replace("-", "").replace("_", "")[:22]


def jload(v, default):
    try:
        return json.loads(v) if v else default
    except Exception:
        return default


# ====================================================================== клиенты
def effective_status(u: dict, t: int | None = None) -> str:
    t = t or now()
    if u["status"] == "DISABLED":
        return "DISABLED"
    if u["expire_at"] and u["expire_at"] < t:
        return "EXPIRED"
    if u["traffic_limit"] and u["used_bytes"] >= u["traffic_limit"]:
        return "LIMITED"
    return "ACTIVE"


def user_view(u: dict) -> dict:
    return {
        "id": u["id"], "uuid": u["uuid"], "vlessUuid": u["vless_uuid"], "shortUuid": u["short_uuid"],
        "username": u["username"], "telegramId": u["telegram_id"], "email": u["email"],
        "description": u["description"], "status": effective_status(u), "rawStatus": u["status"],
        "expireAt": iso(u["expire_at"]), "trafficLimitBytes": u["traffic_limit"],
        "usedTrafficBytes": u["used_bytes"], "lifetimeUsedTrafficBytes": u["lifetime_bytes"],
        "trafficLimitStrategy": u["reset_strategy"], "onlineAt": iso(u["online_at"]),
        "subLastOpenedAt": iso(u["sub_updated_at"]), "subLastUserAgent": u["sub_ua"],
        "createdAt": iso(u["created_at"]), "updatedAt": iso(u["updated_at"]),
        "subscriptionUrl": f"{config.SUB_BASE_URL}/{u['short_uuid']}",
        "hwidDeviceLimit": device_limit(u),
    }


def device_limit(u: dict) -> int:
    v = u.get("device_limit")
    from .. import config as sc
    return int(v) if v is not None else sc.DEVICE_LIMIT


def get_user(key) -> dict | None:
    """Поиск по id, uuid, shortUuid, vlessUuid, username или Telegram ID."""
    key = str(key).strip()
    if not key:
        return None
    if key.isdigit():
        u = db.one("SELECT * FROM users WHERE telegram_id=? ORDER BY expire_at DESC", (int(key),))
        if u:
            return u
        return db.one("SELECT * FROM users WHERE id=?", (int(key),))
    return db.one("SELECT * FROM users WHERE uuid=? OR short_uuid=? OR vless_uuid=? OR username=?",
                  (key, key, key, key))


def create_user(username: str, days: int = 0, expire_at: int | None = None, traffic_gb: float = 0,
                telegram_id: int | None = None, email: str | None = None, description: str | None = None,
                reset_strategy: str = "NO_RESET", status: str = "ACTIVE", uuid: str | None = None,
                vless_uuid: str | None = None, short_uuid: str | None = None,
                traffic_limit: int | None = None, user_id: int | None = None,
                device_limit: int | None = None) -> dict:
    t = now()
    exp = expire_at or (t + int(days) * 86400)
    limit = traffic_limit if traffic_limit is not None else int(traffic_gb * GB)
    base = username
    while db.one("SELECT 1 FROM users WHERE username=?", (username,)):
        username = f"{base}_{secrets.token_hex(2)}"
    db.ex("""INSERT INTO users(id,uuid,vless_uuid,short_uuid,username,telegram_id,email,description,status,
             expire_at,traffic_limit,reset_strategy,last_reset_at,device_limit,created_at,updated_at)
             VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
          (user_id, uuid or str(uuidlib.uuid4()), vless_uuid or str(uuidlib.uuid4()), short_uuid or new_short(),
           username, telegram_id, email, description, status, exp, limit, reset_strategy, t, device_limit, t, t))
    mark_dirty()
    return db.one("SELECT * FROM users WHERE username=?", (username,))


def update_user(uid: int, **f) -> dict:
    allowed = {"username", "telegram_id", "email", "description", "status", "expire_at", "traffic_limit",
               "reset_strategy", "used_bytes", "short_uuid", "vless_uuid", "notified", "device_limit"}
    f = {k: v for k, v in f.items() if k in allowed}
    if f:
        f["updated_at"] = now()
        sets = ",".join(f"{k}=?" for k in f)
        db.ex(f"UPDATE users SET {sets} WHERE id=?", (*f.values(), uid))
        mark_dirty()
    return db.one("SELECT * FROM users WHERE id=?", (uid,))


def extend_user(uid: int, days: int) -> dict:
    u = db.one("SELECT * FROM users WHERE id=?", (uid,))
    base = max(u["expire_at"] or 0, now())
    return update_user(uid, expire_at=base + days * 86400, notified="{}", status="ACTIVE")


def reset_traffic(uid: int) -> dict:
    db.ex("UPDATE users SET used_bytes=0, last_reset_at=? WHERE id=?", (now(), uid))
    mark_dirty()
    return db.one("SELECT * FROM users WHERE id=?", (uid,))


def revoke_user(uid: int) -> dict:
    """Новая ссылка подписки и новый UUID — старые конфиги перестают работать."""
    db.ex("DELETE FROM devices WHERE user_id=?", (uid,))
    return update_user(uid, short_uuid=new_short(), vless_uuid=str(uuidlib.uuid4()))


def delete_user(uid: int):
    db.ex("DELETE FROM users WHERE id=?", (uid,))
    mark_dirty()


# ====================================================================== профили и конфиги нод
def profile_cfg(profile_id: int | None) -> dict | None:
    p = db.one("SELECT config FROM profiles WHERE id=?", (profile_id,)) if profile_id else None
    return jload(p["config"], None) if p else None


def node_inbounds(node: dict, cfg: dict | None = None) -> list[dict]:
    cfg = cfg or profile_cfg(node["profile_id"]) or {}
    tags = jload(node["inbound_tags"], [])
    from . import camo
    return [camo.apply_reality(node, ib) for ib in cfg.get("inbounds", []) if not tags or ib.get("tag") in tags]


def active_users() -> list[dict]:
    t = now()
    return [u for u in db.q("SELECT id,vless_uuid,status,expire_at,traffic_limit,used_bytes FROM users")
            if effective_status(u, t) == "ACTIVE"]


def build_node_config(node: dict, users: list[dict]) -> dict | None:
    base = profile_cfg(node["profile_id"])
    if not base:
        return None
    cfg = copy.deepcopy(base)
    cfg["inbounds"] = []
    for ib in node_inbounds(node, base):
        ib = copy.deepcopy(ib)
        if ib.get("protocol") == "vless":
            ss = ib.get("streamSettings") or {}
            vision = ss.get("network", "tcp") in ("tcp", "raw") and ss.get("security") in ("reality", "tls")
            ib.setdefault("settings", {})["clients"] = [
                {"id": u["vless_uuid"], "email": f"u{u['id']}", "flow": "xtls-rprx-vision" if vision else ""}
                for u in users]
            ib["settings"]["decryption"] = "none"
        cfg["inbounds"].append(ib)
    # Статистика по пользователям + горячее добавление/удаление клиентов без перезапуска Xray
    cfg["api"] = {"tag": "api", "listen": "127.0.0.1:10085", "services": ["HandlerService", "StatsService"]}
    cfg["stats"] = {}
    pol = cfg.setdefault("policy", {})
    lv = pol.setdefault("levels", {}).setdefault("0", {})
    lv.update({"statsUserUplink": True, "statsUserDownlink": True})
    pol["system"] = {"statsInboundUplink": True, "statsInboundDownlink": True}
    cfg.setdefault("log", {"loglevel": "warning"})
    return cfg


def config_hash(cfg: dict) -> str:
    return hashlib.sha256(json.dumps(cfg, sort_keys=True).encode()).hexdigest()[:24]


# ====================================================================== связь с агентами
_http: httpx.AsyncClient | None = None


def http() -> httpx.AsyncClient:
    global _http
    if _http is None:
        pki.ensure_ca()
        _http = httpx.AsyncClient(verify=pki.client_context(), timeout=httpx.Timeout(25, connect=6))
    return _http


def agent_url(node: dict, path: str) -> str:
    host = node["host"]
    if ":" in host and not host.startswith("["):
        host = f"[{host}]"
    return f"https://{host}:{node['agent_port']}{path}"


async def agent(node: dict, method: str, path: str, **kw) -> dict:
    r = await http().request(method, agent_url(node, path), **kw)
    data = r.json() if r.content else {}
    if r.status_code >= 400:
        raise RuntimeError(data.get("error") or f"агент ответил {r.status_code}")
    return data


# ====================================================================== синхронизация
state = {"last_sync": 0, "running": False}
_prev_online: dict[int, bool] = {}


_bg_tasks: set = set()


def _bg(coro):
    """Фоновая задача (уведомления не должны задерживать синхронизацию нод)."""
    t = asyncio.create_task(coro)
    _bg_tasks.add(t)
    t.add_done_callback(_bg_tasks.discard)


def sync_interval() -> int:
    return max(5, int(db.get_setting("sync_interval", config.SYNC_INTERVAL) or config.SYNC_INTERVAL))


def mark_dirty():
    """Изменились клиенты/ноды/профили. Метка в базе видна и процессу сайта (там цикл синхронизации),
    и боту — изменения из бота применяются на нодах за ~3 секунды."""
    db.set_setting("dirty_at", time.time())


def _day() -> str:
    return time.strftime("%Y-%m-%d", time.gmtime())


async def sync_node(node: dict, users: list[dict], deltas: dict[int, int]) -> None:
    t0 = time.perf_counter()
    cfg = build_node_config(node, users)
    try:
        if cfg is not None:
            h = config_hash(cfg)
            if h != node["config_hash"]:
                res = await agent(node, "POST", "/config", json={"config": cfg, "hash": h})
                db.ex("UPDATE nodes SET config_hash=? WHERE id=?", (h, node["id"]))
                log.info("node %s: config %s (%s)", node["name"], h, res.get("mode"))
        st = await agent(node, "GET", "/stats?reset=1")
        ping = int((time.perf_counter() - t0) * 1000)
        traffic = st.get("traffic", {})
        node_bytes, online = 0, 0
        for email, v in traffic.items():
            if not email.startswith("u"):
                continue
            try:
                uid = int(email[1:])
            except ValueError:
                continue
            b = int(v.get("up", 0)) + int(v.get("down", 0))
            if b > 0:
                deltas[uid] = deltas.get(uid, 0) + b
                node_bytes += b
                online += 1
        sysinfo = st.get("system", {})
        db.ex("""UPDATE nodes SET online=1, installed=1, last_seen=?, xray_version=?, users_online=?, ping_ms=?,
                 sys=?, used_bytes=used_bytes+?, last_error=NULL WHERE id=?""",
              (now(), st.get("xray_version"), online, ping, json.dumps(sysinfo), node_bytes, node["id"]))
        if node_bytes:
            db.ex("""INSERT INTO traffic_daily(day,node_id,bytes) VALUES(?,?,?)
                     ON CONFLICT(day,node_id) DO UPDATE SET bytes=bytes+excluded.bytes""",
                  (_day(), node["id"], node_bytes))
        alive = bool(st.get("xray_running", True))
    except Exception as e:  # noqa: BLE001
        db.ex("UPDATE nodes SET online=0, last_error=?, config_hash=NULL WHERE id=?", (str(e)[:300], node["id"]))
        alive = False
    prev = _prev_online.get(node["id"])
    if prev is not None and prev != alive:
        n = db.one("SELECT name,host,last_error FROM nodes WHERE id=?", (node["id"],))
        _bg(telegram.alert(f"🟢 Нода <b>{n['name']}</b> снова в строю" if alive else
                             f"🔴 Нода <b>{n['name']}</b> ({n['host']}) недоступна\n{n['last_error'] or ''}"))
    _prev_online[node["id"]] = alive


async def sync_all() -> None:
    if state["running"]:
        return
    state["running"] = True
    try:
        periodic_resets()
        users = active_users()
        nodes = db.q("SELECT * FROM nodes WHERE enabled=1 AND installed=1")
        deltas: dict[int, int] = {}
        await asyncio.gather(*(sync_node(n, users, deltas) for n in nodes))
        if deltas:
            t = now()
            db.many("UPDATE users SET used_bytes=used_bytes+?, lifetime_bytes=lifetime_bytes+?, online_at=? WHERE id=?",
                    [(b, b, t, uid) for uid, b in deltas.items()])
        if not state.get("reminding"):
            _bg(_remind())
        await check_node_limits()
        state["last_sync"] = now()
    finally:
        state["running"] = False


def periodic_resets():
    """Месячный сброс трафика: клиенты со стратегией MONTH и ноды с днём сброса."""
    t = time.gmtime()
    month_start = int(time.mktime((t.tm_year, t.tm_mon, 1, 0, 0, 0, 0, 0, 0)))
    rows = db.q("SELECT id FROM users WHERE reset_strategy='MONTH' AND (last_reset_at IS NULL OR last_reset_at<?)",
                (month_start,))
    for r in rows:
        reset_traffic(r["id"])
    for n in db.q("SELECT id,reset_day,last_reset_at FROM nodes WHERE reset_day>0"):
        if t.tm_mday >= n["reset_day"]:
            point = int(time.mktime((t.tm_year, t.tm_mon, n["reset_day"], 0, 0, 0, 0, 0, 0)))
            if (n["last_reset_at"] or 0) < point:
                db.ex("UPDATE nodes SET used_bytes=0, last_reset_at=? WHERE id=?", (now(), n["id"]))


async def check_node_limits():
    for n in db.q("SELECT id,name,used_bytes,traffic_limit,sys FROM nodes WHERE traffic_limit>0"):
        pct = n["used_bytes"] / n["traffic_limit"] * 100
        flag = "nl90" if pct >= 90 else None
        key = f"node_limit_{n['id']}"
        if flag and db.get_setting(key) != time.strftime("%Y-%m"):
            db.set_setting(key, time.strftime("%Y-%m"))
            _bg(telegram.alert(f"⚠️ Нода <b>{n['name']}</b> израсходовала {pct:.0f}% месячного трафика"))


REMIND = {
    "expires_in_72h": "⏳ <b>Тень рассеется через 3 дня.</b>\nПродли ранг заранее — подключение не прервётся.",
    "expires_in_24h": "⏳ <b>Остались сутки.</b>\nЗавтра подписка закончится — продли ранг сейчас.",
    "expired": "⛔ <b>Подписка закончилась.</b>\nVPN отключён. Продли ранг — всё заработает сразу, без перенастройки.",
    "limited": "⛔ <b>Трафик закончился.</b>\nПродли ранг или дождись сброса.",
}


async def _remind():
    state["reminding"] = True
    try:
        await check_events()
    except Exception as e:  # noqa: BLE001
        log.warning("reminders: %s", e)
    finally:
        state["reminding"] = False


async def check_events():
    """Напоминания клиентам в Telegram (от клиентского бота): за 3 дня, за сутки, истекла, кончился трафик.
    Каждое событие — один раз на срок подписки (после продления счётчик сбрасывается)."""
    if not db.get_setting("reminders_enabled", True):
        return
    from .. import config as sc, service  # отложенный импорт
    t = now()
    sent_now = 0
    for u in db.q("SELECT * FROM users WHERE telegram_id IS NOT NULL AND status='ACTIVE' AND expire_at > ?",
                  (t - 7 * 86400,)):
        sent = jload(u["notified"], {})
        st = effective_status(u, t)
        ev = ("expired" if st == "EXPIRED" else "limited" if st == "LIMITED"
              else "expires_in_24h" if u["expire_at"] - t < 86400
              else "expires_in_72h" if u["expire_at"] - t < 3 * 86400 else None)
        if not ev or sent.get(ev) or (u["expire_at"] or 0) > 4_000_000_000:
            continue
        sent[ev] = t
        db.ex("UPDATE users SET notified=? WHERE id=?", (json.dumps(sent), u["id"]))
        kb = {"inline_keyboard": [[{"text": "🌑 Продлить ранг", "url": sc.miniapp_link("ranks")}]]}
        try:
            await service.tg_send(int(u["telegram_id"]), REMIND[ev], reply_markup=kb)
        except Exception as e:  # noqa: BLE001
            log.warning("remind %s: %s", u["id"], e)
        sent_now += 1
        if sent_now >= 25:   # не упираемся в лимиты Telegram: остальные — в следующий цикл
            break


async def loop():
    """Цикл синхронизации (только в процессе сайта): по таймеру и через ~3 с после любых изменений."""
    await asyncio.sleep(2)
    while True:
        started = time.time()
        try:
            await sync_all()
        except Exception as e:  # noqa: BLE001
            log.exception("sync: %s", e)
        while time.time() - started < sync_interval():
            await asyncio.sleep(3)
            if float(db.get_setting("dirty_at", 0) or 0) > started:
                break


# ====================================================================== подписки
COUNTRY_RU = {"PL": "Польша", "DE": "Германия", "CA": "Канада", "NL": "Нидерланды", "FI": "Финляндия",
              "US": "США", "GB": "Великобритания", "FR": "Франция", "SE": "Швеция", "TR": "Турция",
              "KZ": "Казахстан", "LV": "Латвия", "EE": "Эстония", "AT": "Австрия", "CH": "Швейцария"}
NET_LABEL = {"tcp": "Vision", "xhttp": "XHTTP", "grpc": "gRPC"}


def flag(cc: str | None) -> str:
    if not cc or len(cc) != 2 or cc.upper() == "XX":
        return "🌐"
    return "".join(chr(127397 + ord(c)) for c in cc.upper())


def sub_nodes() -> list[dict]:
    return db.q("SELECT * FROM nodes WHERE enabled=1 AND profile_id IS NOT NULL ORDER BY sort, id")


def sub_endpoints(node: dict) -> list[dict]:
    return tl.profile_endpoints({"inbounds": node_inbounds(node)})


def sub_links(u: dict) -> list[str]:
    links = []
    for n in sub_nodes():
        for ep in sub_endpoints(n):
            name = f"{flag(n['country'])} {COUNTRY_RU.get((n['country'] or '').upper(), n['name'])} · {ep.get('label') or ep['network']}"
            links += tl.share_links([{"name": n["name"], "address": n["address"]}], [ep], u["vless_uuid"],
                                    remark=name)
    return links


def client_nodes_endpoints():
    """Для клиентских JSON (роутер/моб.): все ноды с их Reality-эндпоинтами."""
    out = []
    for n in sub_nodes():
        eps = sub_endpoints(n)
        if eps:
            out.append(({"name": n["name"], "address": n["address"]}, eps))
    return out


def sub_userinfo(u: dict) -> str:
    return (f"upload=0; download={u['used_bytes']}; total={u['traffic_limit']}; "
            f"expire={u['expire_at'] or 0}")


# ====================================================================== устройства (HWID)
def devices(uid: int) -> list[dict]:
    return db.q("SELECT * FROM devices WHERE user_id=? ORDER BY created_at", (uid,))


def delete_device(uid: int, hwid: str) -> bool:
    db.ex("DELETE FROM devices WHERE user_id=? AND hwid=?", (uid, hwid))
    return True


def register_device(u: dict, headers, ip: str = "") -> bool:
    """Учёт устройства при запросе подписки (заголовки x-hwid, x-device-os, x-ver-os, x-device-model —
    их шлют приложение BlackDemon, роутер и популярные клиенты). False — превышен лимит устройств.
    Клиенты без x-hwid пропускаются (не все приложения его отправляют)."""
    hwid = (headers.get("x-hwid") or "").strip()[:128]
    if not hwid:
        return True
    t = now()
    if db.one("SELECT 1 FROM devices WHERE user_id=? AND hwid=?", (u["id"], hwid)):
        db.ex("UPDATE devices SET last_seen=?, ip=?, os_version=COALESCE(?,os_version), user_agent=? WHERE user_id=? AND hwid=?",
              (t, ip, headers.get("x-ver-os"), (headers.get("user-agent") or "")[:200], u["id"], hwid))
        return True
    limit = device_limit(u)
    if limit > 0 and db.one("SELECT COUNT(*) c FROM devices WHERE user_id=?", (u["id"],))["c"] >= limit:
        return False
    db.ex("""INSERT INTO devices(user_id,hwid,platform,os_version,model,user_agent,ip,created_at,last_seen)
             VALUES(?,?,?,?,?,?,?,?,?)""",
          (u["id"], hwid, (headers.get("x-device-os") or "")[:40], (headers.get("x-ver-os") or "")[:40],
           (headers.get("x-device-model") or "")[:80], (headers.get("user-agent") or "")[:200], ip, t, t))
    return True


def device_kind(d: dict) -> str:
    p = (d.get("platform") or "").lower()
    ua = (d.get("user_agent") or "").lower()
    if "router" in p or "router" in ua:
        return "router"
    if "blackdemon" in ua:
        return "app"
    return "other"


# ====================================================================== готовность сервиса
def service_ready() -> bool:
    """Сервис принимает новых клиентов: переезд завершён или владелец запустил панель «с нуля»."""
    if db.get_setting("service_ready", False):
        return True
    if db.one("SELECT 1 FROM users LIMIT 1"):
        db.set_setting("service_ready", True)
        return True
    return False


# ====================================================================== объявление
def announce() -> str:
    return str(db.get_setting("announce", "") or "")
