"""Ночная уборка: служебный бот удаляет всё ненужное, что накопилось за день.

Мусор помечается в момент появления (таблица junk, переживает перезапуски):
  • сообщество — ответы на /help /status /rules, приветствия, предупреждения, отчёты /clean,
    служебные «вступил / закреплено / тема изменена», которые не удалось убрать сразу;
  • личка служебного бота — админ-команды и ответы на них;
  • личка клиентского бота — ошибки и ссылки подписки по запросу (меню и команды убираются сразу).
Не трогаем: сообщения участников, новости, статус серверов, оплаты, переписку поддержки.

Каждый бот удаляет только свои сообщения (Telegram не даёт одному боту удалить сообщение другого
в личке). Удалить можно не старше 48 ч — поэтому уборка каждую ночь, в 04:00 по Москве.
"""
import asyncio
import contextvars
import logging
import time
from datetime import datetime, timedelta, timezone

from . import db, service

log = logging.getLogger("blackdemon.cleaner")
MSK = timezone(timedelta(hours=3))
HOUR = 4
MAX_AGE = 47 * 3600

# «всё, что этот обработчик отправит, — служебное» (личка админа и т.п.)
JUNK: contextvars.ContextVar[bool] = contextvars.ContextVar("junk", default=False)


def _bot() -> str:
    t = service.TOKEN.get()
    return "hub" if t and t == service.service_token() else "main"


def mark(chat_id, msg_id, bot: str | None = None):
    if chat_id is None or not msg_id:
        return
    db.ex("INSERT OR IGNORE INTO junk(chat_id,msg_id,ts,bot) VALUES(?,?,?,?)",
          int(chat_id), int(msg_id), int(time.time()), bot or _bot())


def mark_sent(r: dict | None):
    if r and r.get("ok") and isinstance(r.get("result"), dict):
        mark(r["result"]["chat"]["id"], r["result"]["message_id"])
    return r


async def _delete(chat: int, ids: list[int]) -> int:
    n = 0
    for i in range(0, len(ids), 100):
        part = ids[i:i + 100]
        r = await service.tg_call("deleteMessages", {"chat_id": chat, "message_ids": part}, attempts=2)
        if r and r.get("ok"):
            n += len(part)
        else:  # часть уже удалена или нет прав — по одному, молча
            for mid in part:
                one = await service.tg_call("deleteMessage", {"chat_id": chat, "message_id": mid}, attempts=1)
                n += bool(one and one.get("ok"))
        await asyncio.sleep(0.1)
    return n


async def run(older_than: int = 0, chat: int | None = None) -> tuple[int, int]:
    """Удалить помеченное (не моложе older_than секунд; chat — только в одном чате). → (удалено, всего)."""
    now = int(time.time())
    db.ex("DELETE FROM junk WHERE ts < ?", now - MAX_AGE)
    sql, args = "SELECT chat_id, msg_id, bot FROM junk WHERE ts <= ?", [now - older_than]
    if chat is not None:
        sql += " AND chat_id = ?"; args.append(chat)
    rows = db.q(sql + " ORDER BY bot, chat_id, msg_id", *args)
    groups: dict[tuple[str, int], list[int]] = {}
    for r in rows:
        groups.setdefault((r["bot"] or "main", r["chat_id"]), []).append(r["msg_id"])
    deleted = 0
    for (bot, ch), ids in groups.items():
        token = service.service_token() if bot == "hub" else service.config.BOT_TOKEN
        if not token:
            continue
        async with service.as_bot(token):
            deleted += await _delete(ch, ids)
        db.ex(f"DELETE FROM junk WHERE chat_id=? AND msg_id IN ({','.join('?' * len(ids))})", ch, *ids)
    log.info("уборка: удалено %s из %s", deleted, len(rows))
    db.kv_set("clean_last", f"{datetime.now(MSK):%d.%m %H:%M} · удалено {deleted}")
    return deleted, len(rows)


async def loop():
    """Каждую ночь в 04:00 МСК — уборка за прошедший день (свежее часа не трогаем)."""
    while True:
        now = datetime.now(MSK)
        nxt = now.replace(hour=HOUR, minute=0, second=0, microsecond=0)
        if nxt <= now:
            nxt += timedelta(days=1)
        await asyncio.sleep((nxt - now).total_seconds())
        try:
            await run(older_than=3600)
        except Exception:  # noqa: BLE001
            log.exception("уборка")
