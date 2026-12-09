"""Переезд с Remnawave (3.x и 2.x) в BlackDemon Control — одноразово, без простоя.

Сохраняется всё, от чего зависят клиенты и бот:
  • числовой id клиента (на нём держатся баланс, логин кабинета, платежи и прокси в базе бота);
  • shortUuid — ссылки подписок остаются прежними;
  • VLESS UUID и профили с теми же ключами Reality — уже скачанные конфиги продолжают работать;
  • сроки, лимиты, трафик, Telegram ID, лимит устройств и сами устройства (HWID).
"""
import asyncio
import json
import sqlite3
import time
import uuid as uuidlib

import httpx

from . import core, db, installer


class Remna:
    def __init__(self, url: str, token: str, extra: str = ""):
        headers = {"Authorization": f"Bearer {token}", "X-Forwarded-Proto": "https", "X-Forwarded-For": "127.0.0.1"}
        for part in (extra or "").split(";"):         # "X-Api-Key: abc; Cookie: k=v"
            if ":" in part:
                k, v = part.split(":", 1)
                headers[k.strip()] = v.strip()
        self.c = httpx.AsyncClient(base_url=url.rstrip("/"), headers=headers, timeout=60)

    async def get(self, path, **params):
        r = await self.c.get("/api" + path, params=params)
        if r.status_code >= 400:
            raise RuntimeError(f"{path}: {r.status_code} {r.text[:200]}")
        if not r.content:
            return None
        d = r.json()
        return d.get("response", d) if isinstance(d, dict) else d


def _items(data, *keys) -> list:
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        for k in keys + ("items", "records", "data"):
            if isinstance(data.get(k), list):
                return data[k]
    return []


def _strip_clients(cfg: dict) -> dict:
    for ib in cfg.get("inbounds", []):
        if isinstance(ib.get("settings"), dict):
            ib["settings"].pop("clients", None)
    for k in ("api", "stats"):
        cfg.pop(k, None)
    cfg["inbounds"] = [ib for ib in cfg.get("inbounds", []) if ib.get("tag") != "api"]
    return cfg


def _vless(u: dict) -> str | None:
    cred = u.get("credentials") or {}
    return u.get("vlessUuid") or cred.get("vlessUuid") or cred.get("vless") or None


async def _users_page(rw: Remna, start: int, size: int) -> tuple[list, int | None]:
    for path in ("/users", "/users/stream"):
        try:
            data = await rw.get(path, start=start, size=size)
        except RuntimeError:
            continue
        items = _items(data, "users")
        total = data.get("total") if isinstance(data, dict) else None
        return items, total
    raise RuntimeError("не удалось получить список пользователей (/api/users)")


async def run_import(jid: str, url: str, token: str, extra: str, with_users: bool, with_nodes: bool,
                     with_devices: bool):
    ok = False
    rw = Remna(url, token, extra)
    log = lambda m: installer.jlog(jid, m)  # noqa: E731
    try:
        log(f"▶ Переезд с {url}")
        prof_map: dict[str, int] = {}
        profiles = _items(await rw.get("/config-profiles"), "configProfiles")
        for p in profiles:
            cfg = _strip_clients(p.get("config") or {})
            t = int(time.time())
            row = db.one("SELECT id FROM profiles WHERE uuid=?", (p["uuid"],))
            if row:
                db.ex("UPDATE profiles SET name=?, config=?, updated_at=? WHERE id=?",
                      (p["name"], json.dumps(cfg), t, row["id"]))
                prof_map[p["uuid"]] = row["id"]
            else:
                prof_map[p["uuid"]] = db.ex("INSERT INTO profiles(uuid,name,config,created_at,updated_at) VALUES(?,?,?,?,?)",
                                            (p["uuid"], p["name"], json.dumps(cfg), t, t))
            log(f"Профиль «{p['name']}»: {len(cfg.get('inbounds', []))} инбаундов, ключи Reality сохранены")

        if with_nodes:
            for n in _items(await rw.get("/nodes"), "nodes"):
                cp = n.get("configProfile") or {}
                tags = [i.get("tag") for i in cp.get("activeInbounds") or [] if isinstance(i, dict) and i.get("tag")]
                pid = prof_map.get(cp.get("activeConfigProfileUuid"))
                nuuid = str(n.get("uuid") or n.get("id"))
                if db.one("SELECT id FROM nodes WHERE uuid=? OR host=?", (nuuid, n["address"])):
                    log(f"Нода {n['name']} уже есть — пропуск")
                    continue
                db.ex("""INSERT INTO nodes(uuid,name,country,address,host,profile_id,inbound_tags,traffic_limit,
                         used_bytes,reset_day,enabled,installed,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,0,?)""",
                      (nuuid, n["name"], (n.get("countryCode") or "XX").upper(), n["address"], n["address"], pid,
                       json.dumps(tags), int(n.get("trafficLimitBytes") or 0), int(n.get("trafficUsedBytes") or 0),
                       int(n.get("trafficResetDay") or 0), 0 if n.get("isDisabled") else 1, int(time.time())))
                log(f"Нода {n['name']} ({n['address']}) — дальше «Установить агент»")

        if with_users:
            start, size, done, no_vless, skipped = 0, 250, 0, 0, []
            ids = []
            while True:
                users, total = await _users_page(rw, start, size)
                if not users:
                    break
                rows = []
                for u in users:
                    tr = u.get("userTraffic") or {}
                    used = int(tr.get("usedTrafficBytes", u.get("usedTrafficBytes")) or 0)
                    life = int(tr.get("lifetimeUsedTrafficBytes", u.get("lifetimeUsedTrafficBytes")) or used)
                    vl = _vless(u)
                    if not vl:
                        no_vless += 1
                    uid = u.get("id") if isinstance(u.get("id"), int) else None
                    rows.append((uid, str(u.get("uuid") or uuidlib.uuid4()), vl or str(uuidlib.uuid4()), u["shortUuid"],
                                 u["username"], u.get("telegramId"), u.get("email"), u.get("description"),
                                 "DISABLED" if (u.get("status") or "").upper() == "DISABLED" else "ACTIVE",
                                 core.parse_ts(u.get("expireAt")) or 0, int(u.get("trafficLimitBytes") or 0), used, life,
                                 "MONTH" if u.get("trafficLimitStrategy") == "MONTH" else "NO_RESET",
                                 core.parse_ts(tr.get("onlineAt", u.get("onlineAt"))), u.get("hwidDeviceLimit"),
                                 core.parse_ts(u.get("createdAt")) or int(time.time()), int(time.time())))
                    if uid is not None:
                        ids.append(uid)
                sql = """INSERT INTO users(id,uuid,vless_uuid,short_uuid,username,telegram_id,email,description,status,
                           expire_at,traffic_limit,used_bytes,lifetime_bytes,reset_strategy,online_at,device_limit,
                           created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                           ON CONFLICT(short_uuid) DO UPDATE SET vless_uuid=excluded.vless_uuid,
                           telegram_id=excluded.telegram_id, status=excluded.status, expire_at=excluded.expire_at,
                           traffic_limit=excluded.traffic_limit, used_bytes=excluded.used_bytes,
                           lifetime_bytes=excluded.lifetime_bytes, device_limit=excluded.device_limit,
                           updated_at=excluded.updated_at"""
                try:
                    db.many(sql, rows)
                except sqlite3.IntegrityError:
                    for row in rows:              # по одному: пропускаем только конфликтующие записи
                        try:
                            db.ex(sql, row)
                        except sqlite3.IntegrityError as e:
                            skipped.append(f"{row[4]} (id {row[0]}): {e}")
                done += len(rows)
                log(f"Клиенты: {done}" + (f"/{total}" if total else ""))
                start += len(users)
                if total is not None and start >= total:
                    break
            if skipped:
                log(f"⚠ Не перенесены {len(skipped)} клиентов (конфликт id/имени с уже созданными в панели): "
                    + "; ".join(skipped[:10]))
            if no_vless:
                log(f"⚠ У {no_vless} клиентов Remnawave не отдал VLESS UUID — выданы новые. Их приложения и роутеры "
                    f"подхватят новый ключ при обновлении подписки (приложение обновляет её перед каждым подключением).")

            if with_devices and ids:
                sem, n_dev = asyncio.Semaphore(8), 0

                async def one_user(uid):
                    nonlocal n_dev
                    async with sem:
                        try:
                            devs = _items(await rw.get(f"/hwid/devices/{uid}"), "devices")
                        except RuntimeError:
                            return
                    t = int(time.time())
                    for d in devs:
                        if not d.get("hwid"):
                            continue
                        db.ex("""INSERT OR IGNORE INTO devices(user_id,hwid,platform,os_version,model,user_agent,
                                 created_at,last_seen) VALUES(?,?,?,?,?,?,?,?)""",
                              (uid, d["hwid"], d.get("platform"), d.get("osVersion"), d.get("deviceModel"),
                               d.get("userAgent"), core.parse_ts(d.get("createdAt")) or t, t))
                        n_dev += 1

                await asyncio.gather(*(one_user(i) for i in ids))
                log(f"Устройства: {n_dev}")
        core.mark_dirty()
        if with_users:
            db.set_setting("service_ready", True)
        log("✔ Готово. Дальше: «Ноды» → «Установить агент» на каждой ноде; затем DNS sub.layersync.online → этот VDS.")
        ok = True
    except Exception as e:  # noqa: BLE001
        log(f"✖ Ошибка: {e}")
    finally:
        await rw.c.aclose()
        installer.finish(jid, ok)
