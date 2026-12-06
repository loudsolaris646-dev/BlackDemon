"""Переезд новостей: старый канал @blackdemon_news → сообщество @blackdemon_hub (тема 1 — общий чат).

1. Все посты старого канала копируются в новое место по порядку (copyMessages, без «Переслано из»).
2. Боты (клиентский и служебный) выходят из старого канала — новости и уведомления идут только в новое место.
3. Ссылка «Новости» везде (бот, Mini App, сайт, приложение, роутер) начинает вести в новое место.

Запускается сам один раз после обновления сервера; повторить — /movenews [@старый_канал] в админке.
Telegram не даёт боту читать историю канала, поэтому номер последнего поста узнаём пробным постом
(сразу удаляется), а копируем по номерам 1…N — несуществующие и служебные Telegram пропускает сам.
"""
import asyncio
import html
import logging

from . import config, db, links
from .service import as_bot, service_token, tg_call, tg_send

log = logging.getLogger("blackdemon.newsmove")

OLD = config.env("OLD_NEWS_CHANNEL", "@blackdemon_news")
NEW = config.env("NEW_NEWS_TARGET", "https://t.me/blackdemon_hub/1")


def _tokens() -> list[tuple[str, str]]:
    out = []
    if service_token():
        out.append(("служебный", service_token()))
    if config.BOT_TOKEN:
        out.append(("клиентский", config.BOT_TOKEN))
    return out


async def _last_id(chat: str) -> int:
    """Номер последнего поста канала: публикуем пробный пост и сразу удаляем."""
    r = await tg_call("sendMessage", {"chat_id": chat, "text": "·", "disable_notification": True}, attempts=2)
    if not (r and r.get("ok")):
        return 0
    mid = r["result"]["message_id"]
    await tg_call("deleteMessage", {"chat_id": chat, "message_id": mid}, attempts=2)
    return mid - 1


async def move(old: str = OLD) -> str:
    db.kv_set("news_target", NEW)          # новости — сразу в новое место
    dest, thread = links.news_target()
    report = [f"Новости теперь идут сюда: {NEW}"]
    done_upto = int(db.kv_get(f"newsmove:{old}", "0") or 0)

    copied = 0
    for name, tok in _tokens():
        async with as_bot(tok):
            last = await _last_id(old)
            if not last:
                report.append(f"• {name} бот: нет доступа к {old} (не админ канала) — пропускаю")
                continue
            if done_upto >= last:
                report.append(f"• архив уже перенесён ранее ({last} постов)")
                copied = -1
                break
            head = await tg_send(dest, f"📦 <b>Архив новостей</b> из {html.escape(old)} — всё, что публиковалось раньше, ниже.\n"
                                       "Дальше новости BlackDemon выходят здесь.",
                                 **({"message_thread_id": thread} if thread else {}), disable_notification=True)
            if not (head and head.get("ok")):
                report.append(f"• {name} бот: не может писать в {dest} — пропускаю")
                continue
            for start in range(max(1, done_upto + 1), last + 1, 100):
                ids = list(range(start, min(start + 100, last + 1)))
                r = await tg_call("copyMessages", {"chat_id": dest, "from_chat_id": old, "message_ids": ids,
                                                   "disable_notification": True,
                                                   **({"message_thread_id": thread} if thread else {})}, attempts=3)
                if r and r.get("ok"):
                    copied += len(r.get("result") or [])
                db.kv_set(f"newsmove:{old}", str(ids[-1]))
                await asyncio.sleep(1.5)       # бережём лимиты Telegram
            report.append(f"• перенесено постов: {copied} (через {name} бот)")
            break
    if copied == 0 and not any("уже" in x for x in report):
        report.append("⚠️ Архив не перенесён: добавьте любого из ботов админом в старый канал и повторите /movenews")
        return "\n".join(report)

    # отвязываем ботов от старого канала
    for name, tok in _tokens():
        async with as_bot(tok):
            r = await tg_call("leaveChat", {"chat_id": old}, attempts=2)
            report.append(f"• {name} бот вышел из {old}" if r and r.get("ok") else f"• {name} бота в {old} уже нет")
    db.kv_set("newsmove:done", "1")
    return "\n".join(report)


async def auto():
    """Один раз после обновления: ждём запуска ботов и переносим, отчёт — админам."""
    if db.kv_get("newsmove:done") == "1":
        return
    await asyncio.sleep(40)
    try:
        text = await move()
    except Exception as e:  # noqa: BLE001
        log.exception("перенос новостей")
        text = f"Перенос новостей: ошибка {e}"
    log.info("перенос новостей:\n%s", text)
    async with as_bot(service_token() or config.BOT_TOKEN):
        for a in config.ADMIN_IDS:
            await tg_send(a, "📰 <b>Переезд новостей</b>\n" + html.escape(text))
