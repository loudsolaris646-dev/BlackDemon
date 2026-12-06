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
    await tg_call("deleteMessage", {"chat_id": chat, "message_id": mid})


async def _say_temp(chat: int, text: str, ttl: int = 60):
    """Служебное сообщение, которое само исчезает — чат не засоряется."""
    import asyncio
    r = await tg_send(chat, text)
    mid = ((r or {}).get("result") or {}).get("message_id")
    if mid:
        async def later():
            await asyncio.sleep(ttl)
            await _delete(chat, mid)
        asyncio.create_task(later())


async def _warn(chat: int, u: dict, reason: str):
    key = f"warn:{chat}:{u['id']}"
    n = int(db.kv_get(key, "0")) + 1
    db.kv_set(key, str(n))
    if n >= WARN_LIMIT:
        db.kv_set(key, "0")
        await tg_call("restrictChatMember", {"chat_id": chat, "user_id": u["id"], "until_date": int(time.time()) + MUTE_SECONDS,
                                             "permissions": {"can_send_messages": False}})
        await _say_temp(chat, f"🔇 {_name(u)} — тишина на сутки ({reason}).")
    else:
        await _say_temp(chat, f"⚠️ {_name(u)}, {reason}. Предупреждение {n}/{WARN_LIMIT}. Правила — /rules")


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


async def on_group(m: dict):
    chat = m["chat"]["id"]
    frm = m.get("from") or {}
    text = (m.get("text") or m.get("caption") or "").strip()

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
    if cmd == "/status":
        await tg_send(chat, await status_text(), reply_to_message_id=m["message_id"])
        return
    if cmd == "/rules":
        await tg_send(chat, RULES, reply_to_message_id=m["message_id"])
        return
    if cmd == "/warn" and m.get("reply_to_message") and await _is_admin(chat, frm.get("id", 0)):
        target = m["reply_to_message"].get("from") or {}
        await _delete(chat, m["message_id"])
        await _warn(chat, target, "предупреждение от администратора")
        return
    if not text or frm.get("is_bot") or await _is_admin(chat, frm.get("id", 0)):
        return

    low = text.lower()
    # 1. ключ/ссылка подписки — скрываем, это не нарушение, а забота о пользователе
    if SECRET.search(text):
        await _delete(chat, m["message_id"])
        await _say_temp(chat, f"🔒 {_name(frm)}, я скрыл сообщение: в нём был ключ или ссылка подписки — по ним можно "
                              "пользоваться твоим аккаунтом. Если ключ уже видели — обнови его в @BlackDemonkvn_bot → «Профиль».")
        return
    # 2. реклама: чужие ссылки и приглашения
    own = ALLOWED + tuple(brand_links.allowed_hosts())
    links = [l for l in LINK.findall(text) if not any(a in l.lower() for a in own)]
    if links or "t.me/+" in low or "joinchat" in low:
        await _delete(chat, m["message_id"])
        await _warn(chat, frm, "ссылки на сторонние ресурсы запрещены")
        return
    # 3. спам и чужие VPN
    if SPAM.search(text):
        await _delete(chat, m["message_id"])
        await _warn(chat, frm, "реклама и чужие VPN запрещены")
        return
