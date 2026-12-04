"""Онлайн-поддержка: чат в приложении ⇄ Telegram (@blackdemon_support2).

Пользователь пишет в приложении → бот пересылает в чат поддержки с подписью.
Поддержка отвечает в Telegram кнопкой «Ответить» на это сообщение → ответ появляется в приложении.
"""
import html

from . import config, db, service


def chat_id() -> int | None:
    v = config.SUPPORT_CHAT_ID or db.kv_get("support_chat")
    try:
        return int(v) if v else None
    except ValueError:
        return None


def history(short: str, after: int = 0) -> list[dict]:
    rows = db.q("SELECT id, dir, text, created_at FROM support_msgs WHERE short=? AND id>? ORDER BY id LIMIT 200", short, after)
    return [{"id": r["id"], "from": "me" if r["dir"] == "in" else "support", "text": r["text"], "at": r["created_at"]} for r in rows]


async def user_message(u: dict, text: str) -> tuple[bool, str]:
    text = text.strip()[:3000]
    if not text:
        return False, "Пустое сообщение"
    short = u["shortUuid"]
    cid = chat_id()
    if cid is None:
        return False, "Поддержка ещё не подключена — напишите нам в Telegram"
    who = u.get("username") or short
    tg = u.get("telegramId")
    head = f"💬 <b>{html.escape(str(who))}</b>" + (f" · tg <code>{tg}</code>" if tg else "") + f" · <code>{short}</code>"
    r = await service.tg_send(cid, f"{head}\n\n{html.escape(text)}\n\n<i>Ответьте на это сообщение — ответ придёт в приложение.</i>")
    mid = ((r or {}).get("result") or {}).get("message_id")
    db.ex("INSERT INTO support_msgs(short,dir,text,tg_msg_id,created_at) VALUES(?,?,?,?,?)", short, "in", text, mid, db.now())
    return bool(r and r.get("ok")), "Отправлено" if r and r.get("ok") else "Telegram недоступен, попробуйте позже"


async def on_support_chat(m: dict) -> bool:
    """Сообщение из чата поддержки. True — обработано."""
    cid = chat_id()
    if cid is None or m["chat"]["id"] != cid:
        return False
    rep = m.get("reply_to_message") or {}
    text = (m.get("text") or m.get("caption") or "").strip()
    if not rep or not text:
        return False
    row = db.one("SELECT short FROM support_msgs WHERE tg_msg_id=? ORDER BY id DESC LIMIT 1", rep.get("message_id"))
    if not row:
        return False
    db.ex("INSERT INTO support_msgs(short,dir,text,tg_msg_id,created_at) VALUES(?,?,?,?,?)", row["short"], "out", text[:3000], m.get("message_id"), db.now())
    await service.tg_call("setMessageReaction", {"chat_id": cid, "message_id": m["message_id"],
                                                 "reaction": [{"type": "emoji", "emoji": "👌"}]})
    return True


async def maybe_register(m: dict) -> bool:
    """Аккаунт поддержки нажал /start или /support_here — запоминаем этот чат."""
    frm = m.get("from") or {}
    text = (m.get("text") or "").strip()
    is_support = (frm.get("username") or "").lower() == config.SUPPORT_USERNAME
    if text.startswith("/support_here") and (is_support or frm.get("id") in config.ADMIN_IDS) or \
            (is_support and text.startswith("/start") and not config.SUPPORT_CHAT_ID):
        db.kv_set("support_chat", str(m["chat"]["id"]))
        await service.tg_send(m["chat"]["id"], "✅ Этот чат подключён к онлайн-поддержке приложения BlackDemon.\n"
                                               "Сообщения пользователей будут приходить сюда. Чтобы ответить — «Ответить» на сообщение.")
        return True
    return False


async def send_logs(u: dict, text: str, note: str = "") -> tuple[bool, str]:
    """Логи и диагностика из приложения → файлом в чат поддержки."""
    cid = chat_id()
    if cid is None:
        return False, "Поддержка ещё не подключена"
    import uuid
    from .http import request
    short = u["shortUuid"]
    who = u.get("username") or short
    caption = f"🧾 Логи · <b>{html.escape(str(who))}</b> · <code>{short}</code>" + (f"\n{html.escape(note[:500])}" if note else "")
    b = uuid.uuid4().hex
    parts = []
    for k, v in (("chat_id", str(cid)), ("caption", caption), ("parse_mode", "HTML")):
        parts.append(f"--{b}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode())
    parts.append(f"--{b}\r\nContent-Disposition: form-data; name=\"document\"; filename=\"blackdemon-{short}.txt\"\r\n"
                 f"Content-Type: text/plain; charset=utf-8\r\n\r\n".encode() + text.encode()[:4_000_000] + b"\r\n")
    parts.append(f"--{b}--\r\n".encode())
    try:
        code, raw, _ = await request("POST", f"{config.TG_API}/bot{config.BOT_TOKEN}/sendDocument", data=b"".join(parts),
                                     headers={"Content-Type": f"multipart/form-data; boundary={b}"}, timeout=60)
    except Exception:  # noqa: BLE001 — сеть до Telegram
        return False, "Telegram недоступен, попробуйте позже"
    if code != 200:
        return False, "Telegram не принял файл"
    db.ex("INSERT INTO support_msgs(short,dir,text,tg_msg_id,created_at) VALUES(?,?,?,?,?)", short, "in",
          "🧾 Отправлены логи для диагностики" + (f": {note[:200]}" if note else ""), None, db.now())
    return True, "Логи отправлены в поддержку"
