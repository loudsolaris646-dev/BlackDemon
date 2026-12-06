"""Служебный бот сообщества @blackdemon_hub.

Клиентский бот (@BlackDemonkvn_bot) остаётся для клиентов: подписка, оплата, Mini App.
Этот бот работает только с сообществом: оформление (/setup), уборка служебного мусора (сразу и каждую ночь
в 04:00 МСК — всё ненужное за день, см. cleaner.py), /clean, модерация,
/help, /status, /rules, раздел «Статус серверов» и публикация новостей.

Подключение: создать бота в @BotFather и отправить клиентскому боту (в личку, от владельца)
/servicebot <токен>. Либо задать SERVICE_BOT_TOKEN в .env. Работает в том же процессе, что и клиентский бот.
"""
import asyncio
import html
import logging

from . import cleaner, config, db, forum, group, service
from .service import TOKEN, tg_call, tg_send

log = logging.getLogger("blackdemon.hub")

NAME = "BlackDemon · Hub"
_me: dict = {}


async def _private(m: dict):
    chat = m["chat"]["id"]
    tg = (m.get("from") or {}).get("id")
    text = (m.get("text") or "").strip()
    if tg in config.ADMIN_IDS:
        # команды админа и ответы на них — служебные: уйдут при ночной уборке
        cleaner.JUNK.set(True)
        cleaner.mark(chat, m["message_id"])
        if text.split()[0:1] == ["/clean"]:
            n, total = await cleaner.run()
            return await tg_send(chat, f"🧹 <b>Уборка</b>: удалено {n} из {total} служебных сообщений "
                                       "(сообщество и личка ботов).\nАвтоматически — каждую ночь в 04:00 МСК.")
    if tg in config.ADMIN_IDS and text.split()[0] in ("/start", "/admin", "/help"):
        return await tg_send(chat, "🛠 <b>Админка BlackDemon</b>\n\n"
                                   "/stats — аккаунты и оплаты\n/news Заголовок⏎текст — новость в сообщество\n"
                                   "/broadcast Заголовок⏎текст — рассылка всем клиентам (от клиентского бота) + новость\n"
                                   "/give id дни · /addbal id ₽\n/proxy — прокси для Telegram\n"
                                   "/setnews · /links · /setlink — куда ведут ссылки\n/brand — аватарки\n"
                                   "/setup — оформить сообщество\n/store — витрина клиентского бота в сообществе\n/clean — уборка служебных сообщений сейчас "
                                   f"(сама — каждую ночь в 04:00 МСК; последняя: {db.kv_get('clean_last', '—')})\n\n"
                                   "Сюда же приходят уведомления об обновлениях.")
    if tg in config.ADMIN_IDS and text.startswith("/") and not text.startswith("/setup"):
        from . import bot  # отложенный импорт: bot импортирует этот модуль
        if await bot.admin(chat, text):
            return
    if tg in config.ADMIN_IDS and text.startswith("/setup"):
        hub = db.kv_get("forum:hub_chat", "")
        if not hub:
            return await tg_send(chat, "Напишите /setup в самом сообществе — я оформлю его и запомню.")
        report = await forum.setup(int(hub), group.RULES)
        return await tg_send(chat, "🎨 <b>Оформление сообщества</b>\n\n" + html.escape(report))
    await tg_send(chat, "😈 <b>BlackDemon · Hub</b>\n\nЯ служебный бот сообщества @blackdemon_hub: слежу за порядком, "
                        "публикую новости и статус серверов.\n\nПодписка, оплата и ключи — в клиентском боте.",
                  reply_markup={"inline_keyboard": [
                      [{"text": "😈 Открыть BlackDemon", "url": config.BOT_URL}],
                      [{"text": "💬 Сообщество", "url": forum.links.get("chat")}]]})


async def _handle(upd: dict):
    m = upd.get("message")
    if not m:
        return
    try:
        if m["chat"].get("type") in ("group", "supergroup"):
            await group.on_group(m)
        elif m["chat"].get("type") == "private":
            await _private(m)
    except Exception:  # noqa: BLE001
        log.exception("update %s", upd.get("update_id"))


async def _start(token: str) -> bool:
    global _me
    r = await tg_call("getMe", {})
    if not (r and r.get("ok")):
        log.warning("служебный бот: токен не подошёл")
        return False
    _me = r["result"]
    await tg_call("deleteWebhook", {"drop_pending_updates": False})
    await tg_call("setMyCommands", {"commands": [{"command": "start", "description": "О боте"}]})
    await tg_call("setMyDescription", {"description": "Служебный бот сообщества BlackDemon (@blackdemon_hub): порядок, новости, "
                                                      f"статус серверов. Подписка и оплата — @{config.BOT_USERNAME}"})
    hub = db.kv_get("forum:hub_chat", "")
    if hub:
        await forum.adapt_bot(int(hub), None, NAME)
    log.info("служебный бот @%s запущен", _me.get("username"))
    return True


async def loop():
    """Опрос служебного бота. Токен появился (или сменился) — подхватываем без перезапуска."""
    current = None
    while True:
        tok = service.service_token()
        if not tok:
            current = None
            await asyncio.sleep(20)
            continue
        TOKEN.set(tok)  # всё, что делает эта задача и её подзадачи, — от имени служебного бота
        if tok != current:
            if not await _start(tok):
                await asyncio.sleep(60)
                continue
            current = tok
        offset = int(db.kv_get("hub_offset", "0"))
        r = await tg_call("getUpdates", {"offset": offset, "timeout": 30, "allowed_updates": ["message"]})
        if not r or not r.get("ok"):
            await asyncio.sleep(3)
            continue
        for upd in r["result"]:
            offset = upd["update_id"] + 1
            db.kv_set("hub_offset", str(offset))
            asyncio.create_task(_handle(upd))


def username() -> str:
    return _me.get("username", "")
