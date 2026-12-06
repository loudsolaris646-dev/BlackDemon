"""Единые ссылки бренда BlackDemon.

Все площадки (бот, Mini App, сайт, приложение, роутер) ссылаются на постоянные адреса
{SITE_URL}/tg/<ключ>, а куда они ведут — решает сервер. Сменилась группа или канал —
достаточно /setlink в боте (или /setup в новой группе), и все старые ссылки сразу ведут на новое место.
"""
import re

from . import config, db
from .service import as_service, tg_send

KEYS = {
    "chat": "Сообщество (группа с разделами)",
    "news": "Канал новостей",
    "support": "Поддержка",
    "bot": "Бот и Mini App",
    "all": "Папка «BlackDemon» (все чаты одной ссылкой)",
}

# Разделы сообщества @blackdemon_hub: ключ = ключ темы в forum.topics()
TOPICS = {
    "connect": "Подключение",
    "app": "Приложение",
    "router": "Роутер Gate",
    "plans": "Тарифы и оплата",
    "reviews": "Отзывы",
    "rules": "Правила",
    "status": "Статус серверов",
    "talk": "Общий чат",
}


def get(key: str) -> str:
    v = db.kv_get(f"link:{key}", "")
    if v:
        return v
    nl = news_link()
    news = nl if nl.startswith("https://") else f"https://t.me/{nl.lstrip('@')}"
    return {
        "news": news,
        "support": config.SUPPORT_URL,
        "bot": config.BOT_URL,
        "chat": config.COMMUNITY_URL,
        "all": db.kv_get("link:chat", "") or config.COMMUNITY_URL,
    }.get(key) or topic(key)


def topic(key: str) -> str:
    """Ссылка на раздел сообщества: t.me/blackdemon_hub/<тема>. Раздела ещё нет — ведём в само сообщество."""
    hub = get("chat")
    chat = db.kv_get("forum:hub_chat", "")
    tid = 0
    if chat:
        import json
        saved = json.loads(db.kv_get(f"forum:{chat}", "{}") or "{}")
        tid = saved.get("chat" if key == "talk" else key) or 0
    if not tid or key not in TOPICS:
        return hub
    m = re.match(r"https://t\.me/([A-Za-z0-9_]{5,})/?$", hub)
    if m:
        return f"https://t.me/{m.group(1)}/{tid}"
    if chat.startswith("-100"):
        return f"https://t.me/c/{chat[4:]}/{tid}"
    return hub


def set_link(key: str, url: str):
    db.kv_set(f"link:{key}", url.strip())


def short(key: str) -> str:
    """Постоянный адрес для публикации: не меняется, даже если сменится группа."""
    return f"{config.SITE_URL}/tg/{key}"


def allowed_hosts() -> list[str]:
    """Свои ссылки для антиспама в группе."""
    out = []
    for k in KEYS:
        u = get(k).lower().replace("https://", "").replace("http://", "")
        if u.startswith(("t.me/", "telegram.me/")):
            out.append(u.rstrip("/"))
    return out


# ── куда идут новости ─────────────────────────────────────────
_C = re.compile(r"t\.me/c/(\d+)(?:/(\d+))?")


def news_link() -> str:
    return db.kv_get("news_target", "") or config.NEWS_TARGET or config.NEWS_CHANNEL


def news_target() -> tuple[str | int, int | None]:
    """(chat_id, тема): t.me/c/5873636395/12 → (-1005873636395, 12); тема 1 — общая, отправляем без неё."""
    v = news_link().strip()
    m = _C.search(v)
    if m:
        thread = int(m.group(2)) if m.group(2) else None
        return int("-100" + m.group(1)), (thread if thread and thread != 1 else None)
    if "t.me/" in v:
        v = "@" + v.split("t.me/", 1)[1].split("/")[0]
    return v, None


async def send_news(text: str, **kw) -> dict | None:
    """Новости публикует служебный бот сообщества (если подключён), иначе клиентский."""
    async with as_service():
        return await _send_news(text, **kw)


async def _send_news(text: str, **kw) -> dict | None:
    chat, thread = news_target()
    r = await tg_send(chat, text, **({"message_thread_id": thread} if thread else {}), **kw)
    if thread and not (r and r.get("ok")):  # тему удалили — публикуем в общий чат группы
        r = await tg_send(chat, text, **kw)
    return r
