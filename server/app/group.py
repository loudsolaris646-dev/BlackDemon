"""Модератор групп BlackDemon: приветствие, скрытие ключей, антиреклама, предупреждения, /status, /rules.

Бот добавляется в чат администратором с правами «Удалять сообщения» и «Блокировать пользователей».
Сообщения от администраторов чата не трогаются.
"""
import html
import re
import time

from . import config, db, forum, remna
from . import links as brand_links
from .service import tg_call, tg_send

# ключи и ссылки подписки — пользователи часто публикуют их случайно
SECRET = re.compile(
    r"(vless|vmess|trojan|ss|ssr|hysteria2?|hy2|tuic|wireguard)://\S+"
    r"|https?://(?:sub\.)?layersync\.online/\S+"
    r"|\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b",
    re.IGNORECASE,
)
# ссылки: свои домены разрешены, остальные — реклама
# только настоящие ссылки и t.me — голые домены («не открывается youtube.com») не трогаем
LINK = re.compile(r"(https?://\S+|(?:t|telegram)\.me/\S+)", re.IGNORECASE)
ALLOWED = ("blackdemon.online", "layersync.online", "t.me/blackdemonkvn_bot", "t.me/blackdemon_support2",
           "t.me/blackdemon", "telegram.me/blackdemon")
# конкуренты и спам — по словам
# продажа/реклама — по фразам (названия других VPN в вопросах не трогаем)
SPAM = re.compile(r"(купи\w*\s+(?:мой\s+|наш\s+)?vpn|продам\s+(?:акк|ключ|подписк)|продаю\s+(?:акк|ключ|подписк)|"
                  r"дешев\w+\s+vpn|пиши\w*\s+в\s+лс|казино|ставк\w+\s+на\s+спорт|заработ\w+\s+от\s+\d|крипт\w+\s+сигнал)",
                  re.IGNORECASE)

WARN_LIMIT = 3
MUTE_SECONDS = 24 * 3600

RULES = (
    "📜 <b>Правила BlackDemon · Сообщество</b>\n\n"
    "1. Уважение. Без оскорблений, политики и флуда.\n"
    "2. Без рекламы, ссылок на другие VPN и продажи аккаунтов.\n"
    "3. Не публикуй ключ, ссылку подписки, логин и пароль — это доступ к твоему аккаунту.\n"
    "4. Оплата и аккаунт — @blackdemon_support2 или «Поддержка» в приложении.\n"
    "5. Помогаешь другим — респект 🌑\n\n"
    f"Нарушение — предупреждение, {WARN_LIMIT}-е — тишина на сутки."
)

FLAGS = {"DE": "🇩🇪 Германия", "PL": "🇵🇱 Польша", "CA": "🇨🇦 Канада", "NL": "🇳🇱 Нидерланды", "FI": "🇫🇮 Финляндия",
         "US": "🇺🇸 США", "GB": "🇬🇧 Великобритания", "FR": "🇫🇷 Франция", "SE": "🇸🇪 Швеция", "TR": "🇹🇷 Турция",
         "KZ": "🇰🇿 Казахстан", "WL": "🛡 Белые списки", "RU": "🛡 Белые списки"}

_admins: dict[int, tuple[float, set[int]]] = {}

# Служебные сообщения Telegram, которые засоряют сообщество: «тема изменена», «сообщение закреплено»,
# «название обновлено», «фото изменено», видеочаты, таймер удаления и т. п. — бот удаляет их сразу.
SERVICE = (
    "forum_topic_created", "forum_topic_edited", "forum_topic_closed", "forum_topic_reopened",
    "general_forum_topic_hidden", "general_forum_topic_unhidden", "pinned_message",
    "new_chat_title", "new_chat_photo", "delete_chat_photo", "message_auto_delete_timer_changed",
    "video_chat_scheduled", "video_chat_started", "video_chat_ended", "video_chat_participants_invited",
    "chat_background_set", "boost_added", "write_access_allowed", "group_chat_created", "supergroup_chat_created",
    "migrate_from_chat_id", "chat_shared", "users_shared", "proximity_alert_triggered",
)

# Последние сообщения по темам — для /clean (Telegram не даёт боту читать историю чата)
from collections import deque  # noqa: E402
_seen: dict[tuple[int, int], deque] = {}


def _track(chat: int, thread: int, mid: int):
    _seen.setdefault((chat, thread), deque(maxlen=1500)).append(mid)


def _thread(m: dict) -> int:
    return m.get("message_thread_id", 0) if m.get("is_topic_message") else 0


async def _delete_many(chat: int, ids: list[int]) -> int:
    n = 0
    for i in range(0, len(ids), 100):
        part = ids[i:i + 100]
        r = await tg_call("deleteMessages", {"chat_id": chat, "message_ids": part})
        if r and r.get("ok"):
            n += len(part)
    return n


async def _is_admin(chat: int, uid: int) -> bool:
    cached = _admins.get(chat)
    if not cached or time.time() - cached[0] > 600:
        r = await tg_call("getChatAdministrators", {"chat_id": chat})
        ids = {a["user"]["id"] for a in ((r or {}).get("result") or [])}
        _admins[chat] = (time.time(), ids)
        cached = _admins[chat]
    return uid in cached[1] or uid in config.ADMIN_IDS


def _name(u: dict) -> str:
    n = (u.get("first_name") or "") + (" " + u["last_name"] if u.get("last_name") else "")
    return f'<a href="tg://user?id={u["id"]}">{html.escape(n.strip() or "друг")}</a>'


async def _delete(chat: int, mid: int):
    r = await tg_call("deleteMessage", {"chat_id": chat, "message_id": mid})
    if r and r.get("ok"):
        db.ex("DELETE FROM junk WHERE chat_id=? AND msg_id=?", chat, mid)
    else:  # сразу не вышло (нет прав, сбой) — попробует ночная уборка
        from . import cleaner
        cleaner.mark(chat, mid)


async def _say_temp(chat: int, text: str, ttl: int = 60, thread: int = 0, **kw):
    """Служебное сообщение, которое само исчезает — чат не засоряется. thread — тема сообщества."""
    import asyncio
    r = await tg_send(chat, text, **({"message_thread_id": thread} if thread else {}), **kw)
    mid = ((r or {}).get("result") or {}).get("message_id")
    if mid:
        from . import cleaner
        cleaner.mark(chat, mid)  # если бот перезапустится раньше таймера — уберёт ночная уборка
        async def later():
            await asyncio.sleep(ttl)
            await _delete(chat, mid)
        asyncio.create_task(later())


async def _warn(chat: int, u: dict, reason: str, thread: int = 0):
    key = f"warn:{chat}:{u['id']}"
    n = int(db.kv_get(key, "0")) + 1
    db.kv_set(key, str(n))
    if n >= WARN_LIMIT:
        db.kv_set(key, "0")
        await tg_call("restrictChatMember", {"chat_id": chat, "user_id": u["id"], "until_date": int(time.time()) + MUTE_SECONDS,
                                             "permissions": {"can_send_messages": False}})
        await _say_temp(chat, f"🔇 {_name(u)} — тишина на сутки ({reason}).", thread=thread)
    else:
        await _say_temp(chat, f"⚠️ {_name(u)}, {reason}. Предупреждение {n}/{WARN_LIMIT}. Правила — /rules", thread=thread)


async def status_text() -> str:
    try:
        ns = await remna.nodes()
    except Exception:  # noqa: BLE001
        return "⚠️ Панель серверов сейчас недоступна, попробуйте позже."
    agg: dict[str, dict] = {}
    for n in ns:
        name = n.get("name") or ""
        code = "WL" if config.WL_NODE_TAG and config.WL_NODE_TAG.lower() in name.lower() else (n.get("countryCode") or "XX").upper()
        a = agg.setdefault(code, {"on": 0, "all": 0, "users": 0})
        a["all"] += 1
        a["users"] += int(n.get("usersOnline") or n.get("onlineUsers") or 0)
        if n.get("isConnected", True) and not n.get("isDisabled"):
            a["on"] += 1
    if not agg:
        return "Серверов пока нет."
    lines = []
    for code, a in sorted(agg.items(), key=lambda kv: FLAGS.get(kv[0], kv[0])):
        dot = "🟢" if a["on"] == a["all"] else ("🟡" if a["on"] else "🔴")
        lines.append(f"{dot} {FLAGS.get(code, code)} — {a['users']} онлайн")
    ok = all(a["on"] == a["all"] for a in agg.values())
    head = "🟢 Все серверы работают" if ok else "🟡 Есть проблемы — приложение переключает на рабочие серверы"
    return f"🌑 <b>Статус BlackDemon</b>\n{head}\n\n" + "\n".join(lines)


def help_text() -> tuple[str, dict]:
    t = ("😈 <b>BlackDemon · Сообщество</b>\n\nРазделы — вкладками сверху. Куда писать:\n"
         "⚡ не подключается — «Подключение»\n📲 приложение — «Приложение»\n📡 роутер — «Роутер Gate»\n"
         "💳 оплата и ранги — «Тарифы и оплата»\n⭐ впечатления — «Отзывы»\n\n/status — серверы · /rules — правила")
    kb = {"inline_keyboard": [
        [{"text": "⚡ Подключение", "url": brand_links.get("connect")}, {"text": "📲 Приложение", "url": brand_links.get("app")}],
        [{"text": "📡 Роутер Gate", "url": brand_links.get("router")}, {"text": "💳 Тарифы", "url": brand_links.get("plans")}],
        [{"text": "😈 Открыть BlackDemon", "url": config.BOT_URL}],
    ]}
    return t, kb


async def clean(chat: int, thread: int, m: dict, arg: str) -> int:
    """/clean (ответом на сообщение) — всё в этой теме от него до команды; /clean N — последние N сообщений темы."""
    ids = list(_seen.get((chat, thread), ()))
    rep = (m.get("reply_to_message") or {}).get("message_id")
    # ответ на «шапку» темы Telegram подставляет сам — это не выбор пользователя
    if rep and rep == thread:
        rep = None
    if rep:
        ids = [i for i in ids if i >= rep]
    else:
        n = int(arg) if arg.isdigit() else 20
        ids = ids[-min(n, 500):]
    ids = [i for i in ids if i != thread]  # саму тему не трогаем
    done = await _delete_many(chat, ids)
    dq = _seen.get((chat, thread))
    if dq is not None:
        for i in ids:
            try:
                dq.remove(i)
            except ValueError:
                pass
    return done


async def on_group(m: dict):
    chat = m["chat"]["id"]
    frm = m.get("from") or {}
    text = (m.get("text") or m.get("caption") or "").strip()
    thread = _thread(m)

    # служебный мусор: «тема изменена», «закреплено», «название/фото обновлено» — удаляем сразу
    if any(k in m for k in SERVICE) and db.kv_get(f"clean:{chat}", "1") == "1":
        await _delete(chat, m["message_id"])
        return
    _track(chat, thread, m["message_id"])

    # новые участники — приветствие (исчезает через 5 минут), служебное «вступил» — удаляем
    if m.get("new_chat_members"):
        await _delete(chat, m["message_id"])
        for u in m["new_chat_members"]:
            if u.get("is_bot"):
                continue
            await _say_temp(chat, f"👋 {_name(u)}, добро пожаловать в BlackDemon!\n"
                                  "Разделы — вкладками сверху: подключение, приложение, роутер, тарифы, отзывы.\n"
                                  f"Подписка — @{config.BOT_USERNAME} · правила — /rules · статус — /status", ttl=300)
        return
    if m.get("left_chat_member"):
        await _delete(chat, m["message_id"])
        return

    cmd = text.split()[0].split("@")[0].lower() if text.startswith("/") else ""
    if cmd == "/setup" and frm.get("id") in config.ADMIN_IDS:
        await _delete(chat, m["message_id"])
        report = await forum.setup(chat, RULES)
        await tg_send(frm["id"], "🎨 <b>Оформление группы BlackDemon</b>\n\n" + html.escape(report))
        return
    if cmd == "/clean" and await _is_admin(chat, frm.get("id", 0)):
        arg = text.split(maxsplit=1)[1].strip().lower() if " " in text else ""
        await _delete(chat, m["message_id"])
        if arg in ("day", "день", "all"):
            from . import cleaner
            n, total = await cleaner.run(chat=chat)
            await _say_temp(chat, f"🧹 Уборка за день: убрано {n} служебных сообщений", 10, thread)
            return
        if arg in ("on", "off"):
            db.kv_set(f"clean:{chat}", "1" if arg == "on" else "0")
            await _say_temp(chat, "🧹 Автоуборка служебных сообщений " + ("включена" if arg == "on" else "выключена"), 15, thread)
            return
        n = await clean(chat, thread, m, arg)
        await _say_temp(chat, f"🧹 Убрано сообщений: {n}", 10, thread)
        return
    # ответы на команды в сообществе исчезают сами, сама команда удаляется — чат остаётся чистым
    if cmd in ("/help", "/start", "/menu"):
        await _delete(chat, m["message_id"])
        t, kb = help_text()
        await _say_temp(chat, t, 300, thread, reply_markup=kb)
        return
    if cmd == "/status":
        await _delete(chat, m["message_id"])
        await _say_temp(chat, await status_text(), 180, thread)
        return
    if cmd == "/rules":
        await _delete(chat, m["message_id"])
        await _say_temp(chat, RULES, 180, thread)
        return
    if cmd == "/warn" and m.get("reply_to_message") and await _is_admin(chat, frm.get("id", 0)):
        target = m["reply_to_message"].get("from") or {}
        await _delete(chat, m["message_id"])
        await _warn(chat, target, "предупреждение от администратора", thread)
        return
    if not text or frm.get("is_bot") or await _is_admin(chat, frm.get("id", 0)):
        return

    low = text.lower()
    # 1. ключ/ссылка подписки — скрываем, это не нарушение, а забота о пользователе
    if SECRET.search(text):
        await _delete(chat, m["message_id"])
        await _say_temp(chat, f"🔒 {_name(frm)}, я скрыл сообщение: в нём был ключ или ссылка подписки — по ним можно "
                              "пользоваться твоим аккаунтом. Если ключ уже видели — обнови его в @BlackDemonkvn_bot → «Профиль».", thread=thread)
        return
    # 2. реклама: чужие ссылки и приглашения
    own = ALLOWED + tuple(brand_links.allowed_hosts())
    links = [l for l in LINK.findall(text) if not any(a in l.lower() for a in own)]
    if links or "t.me/+" in low or "joinchat" in low:
        await _delete(chat, m["message_id"])
        await _warn(chat, frm, "ссылки на сторонние ресурсы запрещены", thread)
        return
    # 3. спам и чужие VPN
    if SPAM.search(text):
        await _delete(chat, m["message_id"])
        await _warn(chat, frm, "реклама и чужие VPN запрещены", thread)
        return
