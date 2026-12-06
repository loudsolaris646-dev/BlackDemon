"""Клиентский бот в сообществе @blackdemon_hub — «витрина» BlackDemon.

Порядком в сообществе занимается служебный бот. Клиентский бот там — касса и вход:
  • при добавлении в сообщество публикует и закрепляет в разделе «Тарифы и оплата» карточку-витрину:
    обложка, ранги с ценами, кнопки «Подключиться», «Тарифы», «Пробный период», «Приложение», «Роутер»;
    при каждом запуске обновляет цены в карточке (редактирует, не дублирует);
  • на /plans /buy /shop /try /app в любом разделе отвечает такой же карточкой, которая исчезает через 3 минуты;
    сама команда удаляется сразу — чат остаётся чистым.
Кнопки в группах — только ссылки (Telegram не открывает Mini App из группы кнопкой web_app):
t.me/<бот>?startapp открывает Mini App сразу.
"""
import asyncio
import html
import json
import pathlib

from . import cleaner, config, db, forum, links
from .service import tg_call, tg_upload

ME: dict = {}
COVER = pathlib.Path(__file__).parent / "static" / "og.png"
LINE = "━━━━━━━━━━━━━━━━"


def caption() -> str:
    rows = []
    for p in config.PLANS:
        disc = f" · <i>−{p['discount']}%</i>" if p.get("discount") else ""
        rows.append(f"🔥 <b>{html.escape(p['title'])}</b> — {p['rub']} ₽ · {p['stars']} ⭐{disc}")
    return (f"😈 <b>BLACKDEMON</b> · <i>Shadow Network</i>\n{LINE}\n"
            "Твой интернет. Без границ.\n"
            "Сервер выбирается сам, работает на мобильной сети, российские сайты — напрямую.\n"
            f"{LINE}\n" + "\n".join(rows) + f"\n{LINE}\n"
            "Новый срок добавляется к текущему. Оплата — картой, звёздами или с баланса.\n"
            "Одна подписка: телефон, компьютер и весь дом через роутер 👇")


def keyboard() -> dict:
    u = lambda t, url: {"text": t, "url": url}  # noqa: E731
    return {"inline_keyboard": [
        [u("😈 Подключиться", config.miniapp_link())],
        [u("🔥 Тарифы", config.miniapp_link("ranks")), u("🎁 Попробовать бесплатно", f"{config.BOT_URL}?start=trial")],
        [u("📲 Приложение", config.APP_URL), u("📡 Роутер", forum.ROUTER_URL)],
        [u("🆘 Поддержка", links.get("support"))],
    ]}


async def card(chat: int, text: str, markup: dict, thread: int | None = None, **extra) -> dict | None:
    """Карточка с фирменной обложкой. Обложку загружаем один раз, дальше — по file_id (быстро и без трафика)."""
    fid = db.kv_get("store_cover_fid", "")
    base = {"chat_id": chat, "caption": text, "parse_mode": "HTML", **({"message_thread_id": thread} if thread else {}), **extra}
    if fid:
        r = await tg_call("sendPhoto", {**base, "photo": fid, "reply_markup": markup}, attempts=2)
        if r and r.get("ok"):
            return r
    form = {k: (str(v).lower() if isinstance(v, bool) else v) for k, v in base.items()}
    r = await tg_upload("sendPhoto", {**form, "reply_markup": json.dumps(markup, ensure_ascii=False)},
                        "photo", "blackdemon.png", COVER.read_bytes())
    if r and r.get("ok"):
        db.kv_set("store_cover_fid", r["result"]["photo"][-1]["file_id"])
    return r


async def _photo(chat: int, thread: int | None, **extra) -> dict | None:
    return await card(chat, caption(), keyboard(), thread, **extra)


def _plans_thread(chat: int) -> int | None:
    saved = json.loads(db.kv_get(f"forum:{chat}", "{}") or "{}")
    return saved.get("plans") or None


async def post_store(chat: int) -> bool:
    """Закреплённая витрина в разделе «Тарифы и оплата»: есть — обновляем, нет — публикуем и закрепляем."""
    mid = int(db.kv_get(f"store_msg:{chat}", "0") or 0)
    if mid:
        r = await tg_call("editMessageCaption", {"chat_id": chat, "message_id": mid, "caption": caption(),
                                                  "parse_mode": "HTML", "reply_markup": keyboard()}, attempts=2)
        if r and (r.get("ok") or "not modified" in str(r.get("description", "")).lower()):
            return True
    r = await _photo(chat, _plans_thread(chat), disable_notification=True)
    if not (r and r.get("ok")):
        return False
    mid = r["result"]["message_id"]
    db.kv_set(f"store_msg:{chat}", str(mid))
    await tg_call("pinChatMessage", {"chat_id": chat, "message_id": mid, "disable_notification": True}, attempts=2)
    return True


async def on_group(m: dict):
    chat = m["chat"]["id"]
    text = (m.get("text") or "").strip()
    thread = m.get("message_thread_id") if m.get("is_topic_message") else None

    if any(u.get("id") == ME.get("id") for u in m.get("new_chat_members") or []):
        db.kv_set("store_chat", str(chat))
        await post_store(chat)
        return
    if not text.startswith("/"):
        return
    first = text.split()[0]
    cmd, _, to = first.partition("@")
    # команда другому боту — не наша
    if to and to.lower() != (ME.get("username") or config.BOT_USERNAME).lower():
        return
    if cmd.lower() not in ("/plans", "/buy", "/shop", "/try", "/app", "/vpn") and not (to and cmd.lower() == "/start"):
        return
    await tg_call("deleteMessage", {"chat_id": chat, "message_id": m["message_id"]}, attempts=1)
    r = await _photo(chat, thread, disable_notification=True)
    if r and r.get("ok"):
        mid = r["result"]["message_id"]
        cleaner.mark(chat, mid)

        async def later():
            await asyncio.sleep(180)
            await tg_call("deleteMessage", {"chat_id": chat, "message_id": mid}, attempts=1)
        asyncio.create_task(later())


async def start():
    """При запуске: узнаём себя, обновляем витрину (цены могли смениться) и команды в сообществе."""
    r = await tg_call("getMe", {})
    if r and r.get("ok"):
        ME.update(r["result"])
    chat = db.kv_get("store_chat", "") or db.kv_get("forum:hub_chat", "")
    if not chat:
        return
    chat = int(chat)
    if db.kv_get("store_chat", ""):
        await post_store(chat)
    await tg_call("setMyCommands", {"scope": {"type": "chat", "chat_id": chat}, "commands": [
        {"command": "plans", "description": "🔥 Тарифы и подключение"},
        {"command": "try", "description": "🎁 Пробный период"},
        {"command": "app", "description": "📲 Приложение и роутер"}]})


def add_link() -> str:
    """Ссылка «добавить клиентского бота в сообщество» с нужными правами (закреплять и убирать свои карточки)."""
    return f"{config.BOT_URL}?startgroup=store&admin=pin_messages+delete_messages"
