"""Оформление группы-сообщества BlackDemon одной командой /setup (по брендбуку).

Как пользоваться: создать группу, включить «Темы», добавить бота администратором
(права: изменение профиля, удаление сообщений, блокировка, закрепление, управление темами)
и написать в группе /setup — от владельца бота (ADMIN_IDS). Команду можно повторять:
уже созданные разделы не дублируются, обновляются название, иконка и закреп.
"""
import json
import logging
import pathlib

from . import config, db, links
from .service import as_main, as_service, tg_call, tg_send, tg_upload

log = logging.getLogger("blackdemon.forum")

TITLE = "BlackDemon · Сообщество"
CHANNEL_TITLE = "BlackDemon"
CHANNEL_DESCRIPTION = ("Твой интернет. Без границ. Новости, гайды и акции BlackDemon. "
                       f"Подключиться — @{config.BOT_USERNAME} · все чаты — {links.short('all')}")
NAV_CAPTION = ("😈 <b>BlackDemon</b>\n<i>Твой интернет. Без границ.</i>\n\n"
               "Своя защищённая сеть: приложение, бот и роутер. Одна подписка — телефон, компьютер и весь дом.\n\n"
               "Выбирай раздел 👇")
DESCRIPTION = ("Сообщество BlackDemon: новости, статус серверов, помощь с подключением, приложение и роутер. "
               f"Подписка и оплата — @{config.BOT_USERNAME} · поддержка — @blackdemon_support2")
RED = 16478047  # запасной цвет иконки темы, если подходящей иконки нет

BOT = config.BOT_URL


def _kb(*rows: list[tuple[str, str]]) -> dict:
    return {"inline_keyboard": [[{"text": t, "url": u} for t, u in row] for row in rows]}


ROUTER_URL = "https://github.com/loudsolaris646-dev/BlackDemon/releases/tag/router-wbr3000uax"


def topics() -> list:
    """Разделы: ключ, название, иконки по предпочтению, закрыт для участников, закреп, кнопки.
    Функция, а не константа: ссылки берутся из реестра в момент /setup."""
    return [
        ("status", "Статус серверов", ["🟢", "✅", "⚡️", "📊"], True,
         "🟢 <b>Статус серверов</b>\n\nСюда бот сам пишет о сбоях и восстановлении серверов. "
         "Приложение при сбое переключается на рабочую страну без вашего участия.\n\nПроверить сейчас — /status",
         _kb([("Открыть BlackDemon", BOT)])),
        ("connect", "Подключение", ["⚡️", "🔌", "🔧", "❓"], False,
         "⚡ <b>Подключение</b>\n\nНе подключается или медленно? Напишите сюда: устройство, оператор и что видите на экране.\n\n"
         "Перед вопросом:\n• обновите подписку в приложении (Профиль)\n• проверьте раздел «Статус серверов»\n\n"
         "Никогда не публикуйте ключ и ссылку подписки — бот скроет их автоматически.",
         _kb([("Открыть BlackDemon", BOT)], [("Поддержка", links.get("support"))])),
        ("app", "Приложение", ["📱", "📲", "💻"], False,
         "📲 <b>BlackDemon App</b>\n\nAndroid-приложение: одна кнопка, сервер выбирается сам, обновления ставятся сами.\n"
         "Вопросы, идеи и ошибки — сюда.",
         _kb([("Скачать приложение", config.APP_URL)], [("Добавить подписку", f"{BOT}?start=app")])),
        ("router", "Роутер Gate", ["📡", "🏠", "🛜", "🖥"], False,
         "📡 <b>Роутер BlackDemon Gate</b>\n\nПрошивка DemonOS для Cudy WBR3000UAX: поставил — и весь дом в сети, включая телевизор.\n"
         "Установка, настройка и вопросы по роутеру — сюда.",
         _kb([("Прошивка и инструкция", ROUTER_URL)])),
        ("plans", "Тарифы и оплата", ["💳", "💰", "💎", "⭐️"], False,
         "💳 <b>Тарифы и оплата</b>\n\nРанги, оплата звёздами Telegram, картой через ЮMoney или с баланса — в боте.\n"
         "Новый срок добавляется к текущему. Вопросы по оплате аккаунта — в поддержку, не в общий чат.",
         _kb([("Выбрать ранг", f"{BOT}?start=renew")], [("Поддержка", links.get("support"))])),
        ("chat", "Общий чат", ["💬", "🗣", "😈"], False,
         "💬 <b>Общий чат</b>\n\nСвободное общение. Без рекламы, политики и чужих ссылок — правила в разделе «Правила».",
         None),
        ("reviews", "Отзывы", ["⭐️", "❤️", "👍", "🔥"], False,
         "⭐ <b>Отзывы</b>\n\nРасскажите, как работает BlackDemon у вас: город, оператор, устройство. "
         "Лучшие отзывы с вашего согласия публикуем в канале.",
         None),
        ("rules", "Правила", ["📜", "📝", "❗️", "📌"], True,
         None,  # закреп — правила из group.RULES
         _kb([("Открыть BlackDemon", BOT)], [("Поддержка", links.get("support"))])),
    ]


def _norm(e: str) -> str:
    return (e or "").replace("️", "")


async def _icons() -> dict[str, str]:
    r = await tg_call("getForumTopicIconStickers", {})
    return {_norm(s.get("emoji")): s["custom_emoji_id"] for s in ((r or {}).get("result") or []) if s.get("custom_emoji_id")}


def _saved(chat: int) -> dict:
    return json.loads(db.kv_get(f"forum:{chat}", "{}") or "{}")


def status_thread() -> tuple[str, int] | None:
    """Группа и тема «Статус серверов», куда бот дублирует сбои/восстановления."""
    v = db.kv_get("forum:status_target", "")
    if not v:
        return None
    chat, _, tid = v.partition(":")
    return chat, int(tid)


async def post_status(text: str):
    t = status_thread()
    if t:
        async with as_service():
            await tg_send(int(t[0]), text, message_thread_id=t[1])


def nav_kb() -> dict:
    return _kb([("⚡ Подключиться", config.miniapp_link()), ("💳 Тарифы", config.miniapp_link("ranks"))],
               [("📲 Приложение", config.APP_URL), ("📡 Роутер", ROUTER_URL)],
               [("💬 Сообщество", links.get("chat")), ("🆘 Поддержка", links.get("support"))])


async def bot_profile():
    """Описание клиентского бота со ссылками бренда (вызывается при старте и после смены ссылок)."""
    async with as_main():
        await _bot_profile()


async def _bot_profile():
    await tg_call("setMyDescription", {"description":
        "BlackDemon — твой интернет без границ.\n\nОдна подписка на телефон, компьютер и весь дом. "
        "Сервер выбирается сам, работает на мобильной сети. Пробный период — без карты.\n\n"
        f"Сообщество: {links.get('chat')}\nНовости: {links.get('news')}"})
    await tg_call("setMyShortDescription", {"short_description":
        f"Твой интернет. Без границ. Сообщество: {links.get('chat').replace('https://', '')}"[:120]})


async def adapt_bot(chat: int, out: list | None = None, name: str = "BlackDemon") -> None:
    """Бот перестраивает себя под сообщество: имя, меню команд в группе (своё для участников и админов),
    права, которые Telegram предлагает при добавлении бота в группы и каналы."""
    def ok(step, r):
        if out is not None:
            good = bool(r and r.get("ok"))
            out.append(("✅ " if good else "⚠️ ") + "бот: " + step + ("" if good else f" — {(r or {}).get('description', 'нет ответа')}"))
    ok(f"имя «{name}»", await tg_call("setMyName", {"name": name}))
    members = [{"command": "help", "description": "Разделы сообщества и куда писать"},
               {"command": "status", "description": "Статус серверов"},
               {"command": "rules", "description": "Правила сообщества"}]
    ok("меню команд в сообществе", await tg_call("setMyCommands", {"scope": {"type": "chat", "chat_id": chat}, "commands": members}))
    ok("меню команд для админов", await tg_call("setMyCommands", {"scope": {"type": "chat_administrators", "chat_id": chat}, "commands": members + [
        {"command": "clean", "description": "Убрать мусор: ответом — от сообщения, или /clean 50"},
        {"command": "warn", "description": "Предупреждение (ответом на сообщение)"},
        {"command": "setup", "description": "Обновить оформление сообщества"}]}))
    rights = {"is_anonymous": False, "can_manage_chat": True, "can_delete_messages": True, "can_manage_video_chats": False,
              "can_restrict_members": True, "can_promote_members": False, "can_change_info": True, "can_invite_users": True,
              "can_post_stories": False, "can_edit_stories": False, "can_delete_stories": False,
              "can_pin_messages": True, "can_manage_topics": True}
    ok("права по умолчанию в группах", await tg_call("setMyDefaultAdministratorRights", {"rights": rights}))
    ch = {**rights, "can_post_messages": True, "can_edit_messages": True}
    for k in ("can_restrict_members", "can_pin_messages", "can_manage_topics"):
        ch.pop(k, None)
    ok("права по умолчанию в каналах", await tg_call("setMyDefaultAdministratorRights", {"rights": ch, "for_channels": True}))


async def brand_channel(out: list) -> None:
    """Канал новостей: название, описание, аватарка и закреп-навигация с кнопками (обновляется при повторе)."""
    ch = config.NEWS_CHANNEL
    if not ch or db.kv_get("newsmove:done") == "1":  # новости переехали в сообщество — старый канал не трогаем
        return

    def ok(step, r):
        good = bool(r and r.get("ok"))
        out.append(("✅ " if good else "⚠️ ") + "канал: " + step + ("" if good else f" — {(r or {}).get('description', 'нет ответа')}"))
        return good

    ok("название", await tg_call("setChatTitle", {"chat_id": ch, "title": CHANNEL_TITLE}))
    ok("описание", await tg_call("setChatDescription", {"chat_id": ch, "description": CHANNEL_DESCRIPTION[:255]}))
    photo = (pathlib.Path(__file__).parent / "static" / "avatar.png").read_bytes()
    ok("аватарка", await tg_upload("setChatPhoto", {"chat_id": ch}, "photo", "avatar.png", photo))
    mid = int(db.kv_get("forum:nav_msg", "0") or 0)
    if mid:
        r = await tg_call("editMessageCaption", {"chat_id": ch, "message_id": mid, "caption": NAV_CAPTION,
                                                  "parse_mode": "HTML", "reply_markup": nav_kb()})
        if r and (r.get("ok") or "modified" in str(r.get("description", "")).lower()):
            out.append("✅ канал: навигация обновлена")
            return
    cover = (pathlib.Path(__file__).parent / "static" / "og.png").read_bytes()
    r = await tg_upload("sendPhoto", {"chat_id": ch, "caption": NAV_CAPTION, "parse_mode": "HTML",
                                      "reply_markup": json.dumps(nav_kb(), ensure_ascii=False)}, "photo", "blackdemon.png", cover)
    if ok("пост-навигация", r):
        db.kv_set("forum:nav_msg", str(r["result"]["message_id"]))
        await tg_call("pinChatMessage", {"chat_id": ch, "message_id": r["result"]["message_id"], "disable_notification": True})


async def _community_link(chat: int) -> str | None:
    info = ((await tg_call("getChat", {"chat_id": chat})) or {}).get("result") or {}
    if info.get("username"):
        return f"https://t.me/{info['username']}"
    r = await tg_call("exportChatInviteLink", {"chat_id": chat})
    return (r or {}).get("result")


async def setup(chat: int, rules: str) -> str:
    out = []

    def ok(step: str, r: dict | None):
        good = bool(r and r.get("ok"))
        out.append(("✅ " if good else "⚠️ ") + step + ("" if good else f" — {(r or {}).get('description', 'нет ответа')}"))
        return good

    ok("название", await tg_call("setChatTitle", {"chat_id": chat, "title": TITLE}))
    ok("описание", await tg_call("setChatDescription", {"chat_id": chat, "description": DESCRIPTION[:255]}))
    photo = (pathlib.Path(__file__).parent / "static" / "avatar.png").read_bytes()
    ok("аватарка", await tg_upload("setChatPhoto", {"chat_id": chat}, "photo", "avatar.png", photo))
    ok("права участников", await tg_call("setChatPermissions", {"chat_id": chat, "use_independent_chat_permissions": True, "permissions": {
        "can_send_messages": True, "can_send_audios": True, "can_send_documents": True, "can_send_photos": True,
        "can_send_videos": True, "can_send_video_notes": True, "can_send_voice_notes": True, "can_send_polls": False,
        "can_send_other_messages": True, "can_add_web_page_previews": True, "can_change_info": False,
        "can_invite_users": True, "can_pin_messages": False, "can_manage_topics": False}}))

    info = await tg_call("getChat", {"chat_id": chat})
    if not ((info or {}).get("result") or {}).get("is_forum"):
        out.append("\n❗ В группе не включены «Темы»: Настройки группы → Темы → включить (вид «Вкладки»). Потом снова /setup.")
        return "\n".join(out)

    ok("общая тема → «Новости и обсуждения»",
       await tg_call("editGeneralForumTopic", {"chat_id": chat, "name": "Новости и обсуждения"}))
    icons = await _icons()
    saved = _saved(chat)
    for key, name, emojis, closed, intro, kb in topics():
        icon = next((icons[_norm(e)] for e in emojis if _norm(e) in icons), None)
        tid = saved.get(key)
        if tid:
            r = await tg_call("editForumTopic", {"chat_id": chat, "message_thread_id": tid, "name": name,
                                                  **({"icon_custom_emoji_id": icon} if icon else {})})
            if not (r and r.get("ok")) and "modified" not in str((r or {}).get("description", "")).lower():
                tid = None  # тему удалили вручную — создадим заново
        if not tid:
            r = await tg_call("createForumTopic", {"chat_id": chat, "name": name,
                                                    **({"icon_custom_emoji_id": icon} if icon else {"icon_color": RED})})
            if not ok(f"раздел «{name}»", r):
                continue
            tid = r["result"]["message_thread_id"]
            saved[key] = tid
            db.kv_set(f"forum:{chat}", json.dumps(saved))
            text = rules if key == "rules" else intro
            m = await tg_send(chat, text, message_thread_id=tid, **({"reply_markup": kb} if kb else {}))
            if m and m.get("ok"):
                saved[f"{key}_msg"] = m["result"]["message_id"]
                db.kv_set(f"forum:{chat}", json.dumps(saved))
                await tg_call("pinChatMessage", {"chat_id": chat, "message_id": m["result"]["message_id"],
                                                 "disable_notification": True})
        else:
            # закреп раздела — с актуальными ссылками
            mid = saved.get(f"{key}_msg")
            if mid:
                await tg_call("editMessageText", {"chat_id": chat, "message_id": mid, "text": rules if key == "rules" else intro,
                                                  "parse_mode": "HTML", "disable_web_page_preview": True,
                                                  **({"reply_markup": kb} if kb else {})})
            out.append(f"✅ раздел «{name}» обновлён")
        if closed:
            await tg_call("closeForumTopic", {"chat_id": chat, "message_thread_id": tid})
        else:
            await tg_call("reopenForumTopic", {"chat_id": chat, "message_thread_id": tid})
        if key == "status":
            db.kv_set("forum:status_target", f"{chat}:{tid}")
    db.kv_set("forum:hub_chat", str(chat))
    link = await _community_link(chat)
    if link:
        links.set_link("chat", link)
        out.append(f"✅ ссылка сообщества: {link} — все ссылки {links.short('chat')} теперь ведут сюда")
    else:
        out.append("⚠️ не удалось получить ссылку группы (дайте боту право «Приглашение пользователей»)")
    await bot_profile()
    out.append("✅ описание бота обновлено")
    from .service import TOKEN, service_token
    hub_bot = bool(service_token()) and TOKEN.get() == service_token()
    await adapt_bot(chat, out, "BlackDemon · Hub" if hub_bot else "BlackDemon")
    await brand_channel(out)
    out.append("\nОсталось вручную: Настройки канала → Обсуждение → эта группа "
               "(посты канала будут появляться в «Новостях и обсуждениях»). "
               "Папка со всеми чатами: Настройки → Папки → «BlackDemon» → Поделиться, затем /setlink all <ссылка>.")
    return "\n".join(out)
