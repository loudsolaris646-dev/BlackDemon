"""
Telegram-бот BlackDemon (брендбук «Shadow Network») — напрямую через Bot API (long polling), без сторонних библиотек.

Вместо кнопочного меню — Mini App ({SITE_URL}/miniapp): кнопка в сообщении и кнопка меню чата.
Оплата: звёзды Telegram (XTR), картой через ЮMoney, с баланса — всё внутри Mini App.
Админ: /panel, /nodes, /stats, /broadcast <текст>, /give <tg_id> <дней>, /addbal <tg_id> <₽>, /proxy, /brand [@чат ...]
"""
import asyncio
import html
import json
import logging
import secrets

from . import autonews, cleaner, config, db, forum, group, hub_bot, links, newsmove, remna, service, storefront, support, tgproxy
from .service import tg_call

log = logging.getLogger("blackdemon.bot")


def kb(rows: list[list[tuple[str, str]]]) -> dict:
    """Инлайн-клавиатура: ("текст", "cb:данные") или ("текст", "https://ссылка")."""
    return {"inline_keyboard": [[{"text": t, **({"url": d} if d.startswith(("http", "tg:")) else {"callback_data": d})}
                                 for t, d in row] for row in rows]}


MINIAPP_URL = f"{config.SITE_URL}/miniapp"


def miniapp_kb(page: str = "home", label: str = "🌑 Открыть") -> dict:
    """Компактно: Mini App сверху, остальное — по 2–3 короткие кнопки в ряд."""
    help_btn = {"ranks": ("💳 Оплата", "plans"), "app": ("📲 Как установить", "app"),
                "me": ("⚡ Не подключается?", "connect")}.get(page, ("⚡ Подключение", "connect"))
    return {"inline_keyboard": [
        [{"text": label, "web_app": {"url": f"{MINIAPP_URL}?p={page}"}}],
        [{"text": "✈️ Прокси", "callback_data": "tgproxy"}, {"text": help_btn[0], "url": links.get(help_btn[1])}],
        [{"text": "💬 Чат", "url": links.get("chat")}, {"text": "📢 Новости", "url": links.get("news")},
         {"text": "🆘 Поддержка", "url": links.get("support")}],
    ]}


# постоянная кнопка /start внизу чата
START_KB = {"keyboard": [[{"text": "/start"}]], "resize_keyboard": True, "is_persistent": True,
            "input_field_placeholder": "/start — меню BlackDemon"}


async def ensure_start_button(chat: int):
    """Кнопку /start ставим один раз; сообщение с ней не удаляем — так кнопка точно не пропадёт."""
    if db.kv_get(f"startkb:{chat}") == "1":
        return
    r = await service.tg_send(chat, "⌨️ Кнопка /start теперь всегда внизу — меню в одно касание.", reply_markup=START_KB)
    if r and r.get("ok"):
        db.kv_set(f"startkb:{chat}", "1")


async def miniapp_msg(chat: int, u: dict, page: str = "home"):
    days = remna.days_left(u)
    active = remna.status(u) == "ACTIVE"
    left = "без ограничения по сроку" if days is None else f"осталось <b>{days}</b> дн."
    state = f"🟢 <b>Защита активна</b> · {left}" if active else "⚪️ <b>Подписка неактивна</b> — включи за минуту"
    hint = {"ranks": "🔥 Выбери ранг и способ оплаты 👇", "app": "📲 Скачай приложение и добавь подписку в одно касание 👇"}.get(
        page, "Ключ, тарифы, приложение и роутер — всё внутри 👇")
    line = storefront.LINE
    # прошлое меню больше не нужно — убираем сразу, чтобы чат не захламлялся
    old = db.kv_get(f"menu:{chat}")
    if old:
        await tg_call("deleteMessage", {"chat_id": chat, "message_id": int(old)}, attempts=1)
    text = (f"😈 <b>BLACKDEMON</b> · <i>Shadow Network</i>\n{line}\n{state}\n{line}\n"
            f"<i>Твой интернет. Без границ.</i>\n\n{hint}")
    kb_ = miniapp_kb(page, "🔥 Выбрать ранг" if page == "ranks" else "😈 Открыть BlackDemon")
    r = await storefront.card(chat, text, kb_)
    if not (r and r.get("ok")):  # обложка не ушла — обычным сообщением
        r = await service.tg_send(chat, text, reply_markup=kb_)
    if r and r.get("ok"):
        db.kv_set(f"menu:{chat}", str(r["result"]["message_id"]))
    await ensure_start_button(chat)


MENU = kb([
    [("🌑 Профиль", "profile"), ("🔥 Ранги", "plans")],
    [("📲 Приложение", "app"), ("💳 Баланс", "balance")],
    [("🆘 Поддержка", config.SUPPORT_URL)],
])
BACK = [("← В меню", "menu")]


def gb(b: int) -> str:
    return f"{b / 1073741824:.1f} ГБ"


async def latest_version() -> str:
    try:
        m = json.loads((config.DATA_DIR / "apk" / "latest.json").read_text())
        return f"{m.get('versionName')} (сборка {m.get('versionCode')})"
    except (OSError, ValueError):
        return "—"


# ── экраны ────────────────────────────────────────────────────

async def screen_menu(u: dict) -> tuple[str, dict]:
    days = remna.days_left(u)
    state = "🟢 <b>Подключено.</b> Можно жить." if remna.status(u) == "ACTIVE" else "⚪️ <b>Подписка неактивна.</b>"
    left = "без ограничения по сроку" if days is None else f"осталось <b>{days}</b> дн."
    return (f"<b>BlackDemon</b>\n<i>Твой интернет. Без границ.</i>\n\n{state}\n{left}\n\n"
            f"Выбери, что нужно 👇"), MENU


async def screen_profile(u: dict) -> tuple[str, dict]:
    acc = service.account(u)
    days = remna.days_left(u)
    used, limit = remna.used_bytes(u), remna.limit_bytes(u)
    text = (
        "🌑 <b>Профиль</b>\n\n"
        f"💰 Баланс: <b>{acc['balance']} ₽</b>\n"
        f"🔥 Ранг: <b>{html.escape(service.tariff_title(acc, u))}</b>\n"
        f"⏳ Дней осталось: <b>{'∞' if days is None else days}</b>\n"
        f"📊 Трафик: <b>{gb(used)}</b> из {gb(limit) if limit else '∞'}\n\n"
        "🔐 <b>Личный кабинет</b>\n"
        f"Логин: <code>{acc['login']}</code>\n"
        f"Пароль: <tg-spoiler><code>{html.escape(service.password(acc))}</code></tg-spoiler>\n"
        f"Вход: {config.SITE_URL}/cabinet\n\n"
        f"🔗 Ссылка подписки:\n<code>{remna.sub_url(u)}</code>\n\n"
        f"📲 Актуальная версия приложения: {await latest_version()}"
    )
    return text, kb([
        [("🔥 Продлить", "plans"), ("💳 Пополнить", "balance")],
        [("🖥 Кабинет", f"{config.SITE_URL}/cabinet"), ("📲 В приложение", f"{config.APP_URL}/import/{u.get('shortUuid')}")],
        BACK,
    ])


async def screen_plans(u: dict) -> tuple[str, dict]:
    lines = ["🔥 <b>Ранги</b>\nНовый срок добавляется к текущему.\n"]
    rows = []
    for p in config.PLANS:
        disc = f" · −{p['discount']}%" if p["discount"] else ""
        lines.append(f"<b>{html.escape(p['title'])}</b> — {p['rub']} ₽ / {p['stars']} ⭐{disc}")
        rows.append([(f"{p['title']} · {p['rub']} ₽", f"plan:{p['code']}")])
    rows.append(BACK)
    return "\n".join(lines), kb(rows)


async def screen_plan(u: dict, code: str) -> tuple[str, dict]:
    p = config.plan(code)
    if not p:
        return await screen_plans(u)
    acc = service.account(u)
    rows = [[(f"⭐ Звёздами · {p['stars']} ⭐", f"stars:{code}")]]
    ym = service.ym_link(f"p:{acc['panel_id']}:{code}:{secrets.token_hex(3)}", p["rub"], f"BlackDemon · {p['title']}")
    if ym:
        rows.append([(f"💳 Картой (ЮMoney) · {p['rub']} ₽", ym)])
    if acc["balance"] >= p["rub"]:
        rows.append([(f"💰 С баланса · {p['rub']} ₽", f"bal:{code}")])
    rows.append([("← Ранги", "plans")])
    return (f"🔥 <b>{html.escape(p['title'])}</b>\n{p['days']} дней тени.\n\n"
            f"Цена: <b>{p['rub']} ₽</b> или <b>{p['stars']} ⭐</b>\nБаланс: {acc['balance']} ₽\n\nКак оплатить?"), kb(rows)


async def screen_balance(u: dict) -> tuple[str, dict]:
    acc = service.account(u)
    rows = []
    links = [(s, service.ym_link(f"t:{acc['panel_id']}:{secrets.token_hex(3)}", s, "BlackDemon · баланс")) for s in (100, 300, 500, 1000)]
    if links[0][1]:
        rows.append([(f"{s} ₽", l) for s, l in links[:2]])
        rows.append([(f"{s} ₽", l) for s, l in links[2:]])
    rows.append(BACK)
    note = "Пополни картой через ЮMoney — деньги зачислятся автоматически." if links[0][1] else "Пополнение картой скоро появится."
    return f"💳 <b>Баланс: {acc['balance']} ₽</b>\n\n{note}\nС баланса можно оплатить любой ранг.", kb(rows)


async def screen_app(u: dict) -> tuple[str, dict]:
    return (f"📲 <b>Приложение BlackDemon</b>\nВерсия: {await latest_version()}\n\n"
            "1. Скачай и установи приложение.\n2. Нажми «Добавить подписку» — она подключится в одно касание.\n"
            "3. Коснись солнца — и ты в тени."), kb([
        [("⬇️ Скачать для Android", f"{config.APP_URL}/downloads/blackdemon-latest.apk")],
        [("➕ Добавить подписку", f"{config.APP_URL}/import/{u.get('shortUuid')}")],
        [("🔗 Ссылка для других клиентов", "sublink")],
        BACK,
    ])


SCREENS = {"menu": screen_menu, "profile": screen_profile, "plans": screen_plans, "balance": screen_balance, "app": screen_app}


# ── обработка апдейтов ───────────────────────────────────────

async def show(chat_id: int, screen: tuple[str, dict], edit_id: int | None = None):
    text, markup = screen
    if edit_id:
        r = await tg_call("editMessageText", {"chat_id": chat_id, "message_id": edit_id, "text": text, "parse_mode": "HTML",
                                               "reply_markup": markup, "disable_web_page_preview": True})
        if r and r.get("ok"):
            return
    await service.tg_send(chat_id, text, reply_markup=markup)


async def send_invoice(chat_id: int, u: dict, code: str):
    p = config.plan(code)
    if not p:
        return
    await tg_call("sendInvoice", {
        "chat_id": chat_id, "title": f"BlackDemon · {p['title']}", "description": f"{p['days']} дней тени. Срок добавится к текущему.",
        "payload": f"plan:{remna.uid(u)}:{code}", "currency": "XTR", "provider_token": "",
        "prices": [{"label": p["title"], "amount": p["stars"]}],
    })


async def _post_news(title: str, body: str) -> str:
    """Пост в канал новостей. Фото: если в тексте первой строкой ссылка на картинку — отправляем с обложкой."""
    text = f"🌑 <b>{html.escape(title.strip())}</b>\n\n{html.escape(body.strip())}" if body.strip() else f"🌑 <b>{html.escape(title.strip())}</b>"
    r = await links.send_news(text)
    return f"Новости ({links.news_link()}): опубликовано ✅" if r and r.get("ok") else \
        f"Новости ({links.news_link()}): не получилось — бот должен быть в этом чате с правом писать сообщения."


async def on_message(m: dict):
    chat = m["chat"]["id"]
    frm = m.get("from") or {}
    tg = frm.get("id")
    text = (m.get("text") or "").strip()
    # онлайн-поддержка: регистрация чата поддержки и ответы пользователям приложения
    if await support.maybe_register(m) or await support.on_support_chat(m):
        return
    # группы и чаты: модератор (приветствие, скрытие ключей, антиреклама, /status, /rules)
    if m["chat"].get("type") in ("group", "supergroup"):
        # подключён служебный бот — сообществом занимается он, клиентский бот в группах молчит
        if not service.service_token():
            await group.on_group(m)
        else:
            await storefront.on_group(m)  # клиентский бот в сообществе — витрина: тарифы и быстрое подключение
        return

    if "successful_payment" in m:
        sp = m["successful_payment"]
        _, pid, code = sp["invoice_payload"].split(":")
        u = await remna.user_by_id(int(pid))
        if u:
            await service.apply_plan(u, code, "stars", sp["total_amount"], "XTR", "tg:" + sp["telegram_payment_charge_id"])
        return

    if tg in config.ADMIN_IDS and text.startswith("/"):
        cleaner.JUNK.set(True)  # админ-команды и ответы — служебные, уйдут ночью
        cleaner.mark(chat, m["message_id"])
        # служебный бот подключён — админка живёт в нём; здесь остаётся только управление им самим
        if service.service_token() and text.split()[0] in ADMIN_CMDS:
            await service.tg_send(chat, f"🛠 Админ-команды теперь в служебном боте @{hub_bot.username() or '…'} — "
                                        "напишите ему то же самое. Здесь остался только /servicebot.")
            return
        if await admin(chat, text):
            return

    # команда пользователя (/start, /app…) — убираем сразу; прочий текст — ночная уборка
    if text.startswith("/"):
        await tg_call("deleteMessage", {"chat_id": chat, "message_id": m["message_id"]}, attempts=1)
    elif text:
        cleaner.mark(chat, m["message_id"])
    u = await service.user_for_tg(tg, frm.get("username"))
    arg = text.split(maxsplit=1)[1] if text.startswith("/start") and " " in text else ""
    if arg.startswith("buy_") or arg == "renew" or text == "/plans":
        return await miniapp_msg(chat, u, "ranks")
    if text in ("/app",) or arg == "app":
        return await miniapp_msg(chat, u, "app")
    if text in ("/proxy", "/tgproxy") or arg == "proxy":
        return await send_proxy(chat, u, tg)
    if text in ("/profile", "/me") or arg == "me":
        return await miniapp_msg(chat, u, "me")
    await miniapp_msg(chat, u)


async def on_callback(c: dict):
    tg = c["from"]["id"]
    data = c.get("data") or ""
    msg = c.get("message") or {}
    chat, mid = msg.get("chat", {}).get("id", tg), msg.get("message_id")
    await tg_call("answerCallbackQuery", {"callback_query_id": c["id"]})
    u = await service.user_for_tg(tg, c["from"].get("username"))
    if data == "tgproxy":
        return await send_proxy(chat, u, tg)
    if data in SCREENS or data.startswith(("plan:", "bal:")):
        # старые кнопки из прошлых сообщений — переводим в Mini App
        return await miniapp_msg(chat, u, {"plans": "ranks", "app": "app", "profile": "me"}.get(data, "ranks" if ":" in data else "home"))
    if data in SCREENS:
        return await show(chat, await SCREENS[data](u), mid)
    if data.startswith("plan:"):
        return await show(chat, await screen_plan(u, data[5:]), mid)
    if data.startswith("stars:"):
        return await send_invoice(chat, u, data[6:])
    if data.startswith("bal:"):
        ok, text = await service.buy_from_balance(u, data[4:])
        await service.tg_send(chat, ("🌑 " if ok else "⚠️ ") + text)
        return await show(chat, await screen_profile(await remna.user_by_id(remna.uid(u))))
    if data == "sublink":
        return cleaner.mark_sent(await service.tg_send(chat, f"🔗 Подписка (v2rayNG, Hiddify, Streisand и др.):\n<code>{remna.sub_url(u)}</code>"))


async def send_proxy(chat: int, u: dict, tg: int):
    l, why = await tgproxy.get_link(u, tg)
    if not l:
        return await service.tg_send(chat, "✈️ " + why, reply_markup=miniapp_kb("ranks", "🔥 Выбрать ранг"))
    await service.tg_send(
        chat,
        "✈️ <b>Прокси для Telegram</b>\n"
        "Telegram летает даже без основного подключения. Ссылка личная — не делись ею: при подозрении на раздачу ключ перевыпускается.\n\n"
        "Нажми кнопку — Telegram сам предложит подключить.\n"
        f"Вручную: сервер <code>{l['server']}</code>, порт <code>{l['port']}</code>,\nсекрет <code>{l['secret']}</code>",
        reply_markup={"inline_keyboard": [[{"text": "✈️ Подключить прокси", "url": l["https"]}]]},
    )


async def on_pre_checkout(q: dict):
    ok = q.get("currency") == "XTR" and q.get("invoice_payload", "").startswith("plan:")
    await tg_call("answerPreCheckoutQuery", {"pre_checkout_query_id": q["id"], "ok": ok,
                                             **({} if ok else {"error_message": "Платёж не распознан"})})


async def admin_brand(chat: int, rest: str) -> bool:
    """Аватарка по брендбуку на каналы и группы, где бот — админ с правом менять профиль.
    /brand — канал новостей; /brand @chat1 @chat2 — указанные чаты."""
    chats = rest.split() or [c for c in (db.kv_get("forum:hub_chat", ""), config.NEWS_CHANNEL) if c]
    photo = (__import__("pathlib").Path(__file__).parent / "static" / "avatar.png").read_bytes()
    lines = []
    for c in chats:
        r = await service.tg_upload("setChatPhoto", {"chat_id": c}, "photo", "avatar.png", photo)
        lines.append(f"{c}: " + ("готово" if r and r.get("ok") else f"ошибка — {(r or {}).get('description', 'нет ответа')}"))
    lines.append("\nАватарку самого бота Telegram меняет только через @BotFather → /setuserpic (файл — /static/avatar.png на сайте).")
    await service.tg_send(chat, "🎨 <b>Аватарки BlackDemon</b>\n" + "\n".join(html.escape(x) for x in lines))
    return True


ADMIN_CMDS = {"/stats", "/broadcast", "/notice", "/notic", "/news", "/proxy", "/brand", "/setnews", "/links",
              "/setlink", "/give", "/addbal", "/admin", "/movenews", "/store", "/panel", "/nodes"}


async def admin(chat: int, text: str) -> bool:
    cmd, *args = text.split(maxsplit=1)
    rest = args[0] if args else ""
    if cmd == "/panel":
        from .panel import config as pc
        await service.tg_send(chat, f"🛡 <b>BlackDemon Control</b>\n{config.SITE_URL}{pc.PANEL_PATH}/\n"
                                    "Клиенты, ноды, протоколы, оплаты, релизы приложения и прошивки — всё там.")
        return True
    if cmd == "/nodes":
        lines = []
        for n in await remna.nodes():
            st = "⚪️" if n["isDisabled"] else "🟢" if n["isConnected"] else "🔴"
            ping = f"{n['pingMs']} мс" if n.get("pingMs") is not None else "—"
            lines.append(f"{st} {html.escape(n['name'])} · {ping} · 👤 {n['usersOnline']}")
        await service.tg_send(chat, "<b>Ноды</b>\n" + ("\n".join(lines) or "нет нод"))
        return True
    if cmd == "/stats":
        n = db.one("SELECT COUNT(*) c FROM accounts")["c"]
        pays = db.one("SELECT COUNT(*) c, COALESCE(SUM(CASE WHEN currency='RUB' THEN amount END),0) r, "
                      "COALESCE(SUM(CASE WHEN currency='XTR' THEN amount END),0) s FROM payments WHERE kind='plan'")
        await service.tg_send(chat, f"📊 Аккаунтов: {n}\nОплат: {pays['c']} · {pays['r']} ₽ · {pays['s']} ⭐")
        return True
    if cmd in ("/broadcast", "/notice", "/notic") and rest:
        title, _, body = rest.partition("\n")
        db.ex("INSERT INTO notices(title,body,level,created_at) VALUES(?,?,?,?)", title.strip(), body.strip() or title.strip(), "info", db.now())
        ids = [r["tg_id"] for r in db.q("SELECT DISTINCT tg_id FROM accounts WHERE tg_id IS NOT NULL")]
        sent = 0
        for i in ids:
            r = await service.tg_send(i, f"🌑 <b>{html.escape(title.strip())}</b>\n{html.escape(body.strip())}")
            sent += bool(r and r.get("ok"))
            await asyncio.sleep(0.05)
        ch = await _post_news(title, body)
        await service.tg_send(chat, f"Отправлено: {sent} из {len(ids)}. В приложении появится в уведомлениях.\n{ch}")
        return True
    if cmd == "/news" and rest:
        # только в канал новостей (без рассылки в личку и уведомления в приложении)
        title, _, body = rest.partition("\n")
        await service.tg_send(chat, await _post_news(title, body))
        return True
    if cmd == "/proxy":
        return await admin_proxy(chat, rest)
    if cmd == "/brand":
        return await admin_brand(chat, rest)
    if cmd == "/servicebot":
        tok = rest.strip()
        if tok in ("", "?"):
            cur = service.service_token()
            await service.tg_send(chat, ("Служебный бот подключён: @" + (hub_bot.username() or "…")) if cur else
                                  "Служебный бот не подключён. Создайте бота в @BotFather и пришлите: /servicebot <токен>")
            return True
        if tok == "off":
            db.kv_set("service_bot_token", "")
            service.sync_service_token_file()
            await service.tg_send(chat, "Служебный бот отключён — сообществом снова занимается этот бот (после перезапуска).")
            return True
        async with service.as_bot(tok):
            me = await tg_call("getMe", {})
        if not (me and me.get("ok")):
            await service.tg_send(chat, "⚠️ Токен не подошёл. Скопируйте его из @BotFather целиком.")
            return True
        db.kv_set("service_bot_token", tok)
        service.sync_service_token_file()
        u = me["result"].get("username", "")
        await service.tg_send(chat, f"✅ Служебный бот @{html.escape(u)} подключён (запустится в течение 20 секунд).\n\n"
                                    "Дальше:\n1. Добавьте его в @blackdemon_hub админом (Telegram сам предложит нужные права).\n"
                                    "2. Если новости идут в канал — добавьте его и туда админом с правом публикации.\n"
                                    f"3. Напишите в сообществе /setup — он оформит всё от своего имени.\n"
                                    f"4. @{config.BOT_USERNAME} из сообщества можно убрать: в группах он теперь молчит.")
        return True
    if cmd == "/store":
        sc = db.kv_get("store_chat", "")
        if sc:
            from .service import as_main
            async with as_main():
                ok = await storefront.post_store(int(sc))
            await service.tg_send(chat, "🛒 Витрина в сообществе " + ("обновлена ✅" if ok else "не обновилась — у клиентского бота нет права писать/закреплять"))
        else:
            await service.tg_send(chat, "🛒 Клиентский бот ещё не в сообществе. Добавьте его одним касанием — "
                                        f"выберите @blackdemon_hub:\n{storefront.add_link()}\n\n"
                                        "Он сам опубликует и закрепит витрину в разделе «Тарифы и оплата».")
        return True
    if cmd == "/movenews":
        await service.tg_send(chat, "📰 Переношу новости… это займёт до пары минут.")
        text = await newsmove.move(rest.strip() or newsmove.OLD)
        await service.tg_send(chat, "📰 <b>Переезд новостей</b>\n" + html.escape(text))
        return True
    if cmd == "/setnews":
        if not rest.strip().startswith(("https://t.me/", "@")):
            await service.tg_send(chat, f"Сейчас новости идут сюда: {html.escape(links.news_link())}\n"
                                        "Сменить: /setnews https://t.me/c/<id>/<тема> или /setnews @канал")
            return True
        db.kv_set("news_target", rest.strip())
        r = await links.send_news("✅ Сюда теперь приходят новости BlackDemon.")
        await service.tg_send(chat, "✅ Новости идут в " + html.escape(rest.strip()) +
                              ("" if r and r.get("ok") else "\n⚠️ Пробное сообщение не дошло — проверьте, что бот в этом чате и может писать."))
        return True
    if cmd == "/links":
        rows = [f"<b>{html.escape(t)}</b> ({k})\n{html.escape(links.get(k))}\nпостоянная: {links.short(k)}" for k, t in links.KEYS.items()]
        await service.tg_send(chat, "🔗 <b>Ссылки BlackDemon</b>\n\n" + "\n\n".join(rows) +
                              "\n\nСменить: /setlink chat|news|support|bot|all https://t.me/…")
        return True
    if cmd == "/setlink":
        key, _, url = rest.partition(" ")
        url = url.strip()
        if key not in links.KEYS or not url.startswith("https://"):
            await service.tg_send(chat, "Формат: /setlink chat|news|support|bot|all https://t.me/…")
            return True
        links.set_link(key, url)
        await forum.bot_profile()
        await service.tg_send(chat, f"✅ {links.KEYS[key]}: {html.escape(url)}\nВсе ссылки {links.short(key)} уже ведут сюда; "
                                    "в боте и Mini App — сразу. Пост-навигацию канала обновит /setup.")
        return True
    if cmd == "/give" and rest:
        tg, days = rest.split()[:2]
        u = await service.user_for_tg(int(tg))
        await remna.extend(u, int(days))
        await service.tg_send(chat, f"✅ +{days} дн. пользователю {tg}")
        await service.tg_send(int(tg), f"🎁 Тебе добавлено <b>{days}</b> дн. тени.")
        return True
    if cmd == "/addbal" and rest:
        tg, rub = rest.split()[:2]
        u = await service.user_for_tg(int(tg))
        service.account(u, int(tg))
        await service.topup(remna.uid(u), int(rub), "admin", f"admin:{tg}:{secrets.token_hex(4)}")
        await service.tg_send(chat, f"✅ +{rub} ₽ на баланс {tg}")
        return True
    return False


async def admin_proxy(chat: int, rest: str) -> bool:
    """/proxy — статус; /proxy on|off; /proxy reset <tg_id>|all; /proxy ad <тег>|off"""
    a = rest.split()
    if a[:1] == ["on"] or a[:1] == ["off"]:
        tgproxy.set_enabled(a[0] == "on")
    elif a[:1] == ["reset"] and len(a) > 1:
        if a[1] == "all":
            n = tgproxy.reissue_all()
            await service.tg_send(chat, f"🔄 Перевыпущено ключей: {n}. Старые ссылки больше не работают.")
        else:
            accs = db.q("SELECT panel_id FROM accounts WHERE tg_id=?", int(a[1]))
            ok = any(tgproxy.reissue(r["panel_id"]) for r in accs)
            await service.tg_send(chat, "🔄 Ключ перевыпущен" if ok else "У пользователя нет ключа прокси")
            if ok:
                await service.tg_send(int(a[1]), "✈️ Ссылка на прокси для Telegram обновлена — получи новую: /proxy")
        return True
    elif a[:1] == ["ad"] and len(a) > 1:
        tgproxy.set_ad_tag("" if a[1] == "off" else a[1])
    elif a[:1] == ["check"]:
        await service.tg_send(chat, "🔎 <b>Проверка прокси</b>\n" + await tgproxy.diagnose())
        return True
    st = tgproxy.stats()
    await service.tg_send(chat,
        "✈️ <b>Прокси для Telegram</b> (MTProto · Fake TLS)\n"
        f"Состояние: {'🟢 включён' if st['enabled'] else '⚪️ выключен'}\n"
        f"Адрес: <code>{st['host']}:{st['port']}</code> · маска {st['tls_domain']}\n"
        f"Ключей: {st['users']}, активных: {st['active']}\n"
        f"Промо-тег: {st['ad_tag'] or '—'}\n\n"
        "<code>/proxy check</code> — проверить, почему не подключается\n"
        "<code>/proxy on</code> · <code>/proxy off</code>\n"
        "<code>/proxy reset &lt;tg_id&gt;</code> — новый ключ пользователю\n"
        "<code>/proxy reset all</code> — перевыпустить всем\n"
        "<code>/proxy ad &lt;тег&gt;</code> — тег канала от @MTProxybot (<code>off</code> — убрать)")
    return True


async def handle(upd: dict):
    try:
        if "message" in upd:
            await on_message(upd["message"])
        elif "callback_query" in upd:
            await on_callback(upd["callback_query"])
        elif "pre_checkout_query" in upd:
            await on_pre_checkout(upd["pre_checkout_query"])
    except Exception:  # noqa: BLE001
        log.exception("update %s", upd.get("update_id"))
        chat = (upd.get("message") or {}).get("chat", {}).get("id") or (upd.get("callback_query") or {}).get("from", {}).get("id")
        if chat:
            cleaner.mark_sent(await service.tg_send(chat, "⚠️ Тень дрогнула — попробуй ещё раз через минуту."))


async def main():
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    db.conn()
    # если раньше бот работал через вебхук — снимаем его, иначе getUpdates не получит сообщений
    await tg_call("deleteWebhook", {"drop_pending_updates": False})
    # кнопка меню чата открывает Mini App
    await tg_call("setChatMenuButton", {"menu_button": {"type": "web_app", "text": "🌑 Открыть", "web_app": {"url": MINIAPP_URL}}})
    await tg_call("setMyCommands", {"commands": [
        {"command": "start", "description": "Открыть BlackDemon"}, {"command": "plans", "description": "Ранги и оплата"},
        {"command": "app", "description": "Скачать приложение"}, {"command": "proxy", "description": "Прокси для Telegram"},
        {"command": "profile", "description": "Профиль"}]})
    await forum.bot_profile()
    service.sync_service_token_file()
    hub = db.kv_get("forum:hub_chat", "")
    if service.service_token():
        # сообществом занимается служебный бот: у клиентского бота в группах команд нет
        for sc in ("all_group_chats", "all_chat_administrators"):
            await tg_call("deleteMyCommands", {"scope": {"type": sc}})
        if hub:
            await tg_call("deleteMyCommands", {"scope": {"type": "chat", "chat_id": int(hub)}})
            await tg_call("deleteMyCommands", {"scope": {"type": "chat_administrators", "chat_id": int(hub)}})
    else:
        await tg_call("setMyCommands", {"scope": {"type": "all_group_chats"}, "commands": [
            {"command": "status", "description": "Статус серверов"}, {"command": "rules", "description": "Правила чата"}]})
        await tg_call("setMyCommands", {"scope": {"type": "all_chat_administrators"}, "commands": [
            {"command": "status", "description": "Статус серверов"}, {"command": "rules", "description": "Правила чата"},
            {"command": "warn", "description": "Предупреждение (ответом на сообщение)"}]})
        if hub:
            await forum.adapt_bot(int(hub))
    asyncio.create_task(hub_bot.loop())  # служебный бот сообщества (если подключён)
    asyncio.create_task(autonews.loop())
    asyncio.create_task(cleaner.loop())
    asyncio.create_task(storefront.start())  # витрина в сообществе: обновить цены, команды
    asyncio.create_task(newsmove.auto())  # один раз: архив @blackdemon_news → @blackdemon_hub, боты выходят из канала  # ночная уборка служебных сообщений (04:00 МСК)
    asyncio.create_task(tgproxy.loop())  # прокси для Telegram: конфиг и отключение истёкших подписок  # автоновости: обновления, статус серверов, объявления панели
    offset = int(db.kv_get("tg_offset", "0"))
    log.info("бот запущен")
    while True:
        r = await tg_call("getUpdates", {"offset": offset, "timeout": 30,
                                          "allowed_updates": ["message", "callback_query", "pre_checkout_query"]})
        if not r or not r.get("ok"):
            await asyncio.sleep(3)
            continue
        for upd in r["result"]:
            offset = upd["update_id"] + 1
            db.kv_set("tg_offset", str(offset))
            asyncio.create_task(handle(upd))


if __name__ == "__main__":
    asyncio.run(main())
