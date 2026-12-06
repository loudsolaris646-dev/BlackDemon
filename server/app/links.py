"""Единые ссылки бренда BlackDemon.

Все площадки (бот, Mini App, сайт, приложение, роутер) ссылаются на постоянные адреса
{SITE_URL}/tg/<ключ>, а куда они ведут — решает сервер. Сменилась группа или канал —
достаточно /setlink в боте (или /setup в новой группе), и все старые ссылки сразу ведут на новое место.
"""
from . import config, db

KEYS = {
    "chat": "Сообщество (группа с разделами)",
    "news": "Канал новостей",
    "support": "Поддержка",
    "bot": "Бот и Mini App",
    "all": "Папка «BlackDemon» (все чаты одной ссылкой)",
}


def get(key: str) -> str:
    v = db.kv_get(f"link:{key}", "")
    if v:
        return v
    news = f"https://t.me/{config.NEWS_CHANNEL.lstrip('@')}" if config.NEWS_CHANNEL.startswith("@") else config.SITE_URL
    return {
        "news": news,
        "support": config.SUPPORT_URL,
        "bot": config.BOT_URL,
        "chat": news,                       # пока группы нет — ведём в канал
        "all": db.kv_get("link:chat", "") or news,
    }.get(key, config.SITE_URL)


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
