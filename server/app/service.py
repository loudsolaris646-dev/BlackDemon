"""Общая логика бота, API и кабинета: аккаунты, оплата, продление, уведомления."""
import hashlib
import hmac
import logging
import secrets
import string
import urllib.parse

from cryptography.fernet import Fernet, InvalidToken

from . import config, db, remna
from .http import request

log = logging.getLogger("blackdemon")

_fernet = Fernet(__import__("base64").urlsafe_b64encode(hashlib.sha256(config.SECRET_KEY.encode()).digest()))


# ── аккаунт и личный кабинет ──────────────────────────────────

def _gen_password(n: int = 10) -> str:
    alphabet = string.ascii_letters + string.digits
    return "".join(secrets.choice(alphabet) for _ in range(n))


def account(user: dict, tg_id: int | None = None) -> dict:
    """Строка аккаунта для пользователя панели; создаёт логин/пароль кабинета при первом обращении."""
    pid = remna.uid(user)
    row = db.one("SELECT * FROM accounts WHERE panel_id=?", pid)
    tg = tg_id or user.get("telegramId")
    if row is None:
        login = f"bd{pid}"
        db.ex("INSERT INTO accounts(panel_id,tg_id,short_uuid,login,pass_enc,created_at) VALUES(?,?,?,?,?,?)",
              pid, tg, user.get("shortUuid"), login, encrypt(_gen_password()), db.now())
        row = db.one("SELECT * FROM accounts WHERE panel_id=?", pid)
    elif (tg and row["tg_id"] != tg) or row["short_uuid"] != user.get("shortUuid"):
        db.ex("UPDATE accounts SET tg_id=COALESCE(?,tg_id), short_uuid=? WHERE panel_id=?", tg, user.get("shortUuid"), pid)
        row = db.one("SELECT * FROM accounts WHERE panel_id=?", pid)
    return dict(row)


def encrypt(s: str) -> str:
    return _fernet.encrypt(s.encode()).decode()


def decrypt(s: str) -> str:
    try:
        return _fernet.decrypt(s.encode()).decode()
    except (InvalidToken, ValueError):
        return ""


def password(acc: dict) -> str:
    return decrypt(acc["pass_enc"] or "")


def set_password(panel_id: int, new: str):
    db.ex("UPDATE accounts SET pass_enc=? WHERE panel_id=?", encrypt(new), panel_id)


def check_login(login: str, pwd: str) -> dict | None:
    row = db.one("SELECT * FROM accounts WHERE login=?", login.strip().lower())
    if not row:
        return None
    ok = hmac.compare_digest(password(dict(row)), pwd)
    return dict(row) if ok else None


async def user_for_tg(tg_id: int, username: str | None = None) -> dict:
    """Пользователь панели по Telegram: найти или создать с пробным периодом."""
    row = db.one("SELECT panel_id FROM accounts WHERE tg_id=? ORDER BY created_at LIMIT 1", tg_id)
    if row:
        u = await remna.user_by_id(row["panel_id"])
        if u:
            return u
    found = await remna.users_by_tg(tg_id)
    if found:
        u = found[0]
    else:
        name = f"tg{tg_id}"
        u = await remna.create_user(name, config.TRIAL_DAYS, tg_id, description=f"@{username}" if username else "")
    account(u, tg_id)
    return u


def tariff_title(acc: dict, user: dict) -> str:
    if acc.get("tariff"):
        return acc["tariff"]
    return "Пробный период" if remna.status(user) == "ACTIVE" else "Нет активного ранга"


# ── оплата ────────────────────────────────────────────────────

def ym_link(label: str, rub: int, title: str, success: str | None = None) -> str | None:
    """Форма ЮMoney quickpay: оплата картой на кошелёк. label возвращается в HTTP-уведомлении."""
    if not config.YOOMONEY_WALLET or rub <= 0:
        return None
    q = urllib.parse.urlencode({
        "receiver": config.YOOMONEY_WALLET, "quickpay-form": "button", "targets": title, "sum": rub,
        "paymentType": "AC", "label": label, "successURL": success or config.BOT_URL,
    })
    return f"https://yoomoney.ru/quickpay/confirm?{q}"


def ym_check(f: dict) -> bool:
    """Подпись HTTP-уведомления ЮMoney: sha1 от полей через «&» вместе с секретом."""
    if not config.YOOMONEY_SECRET:
        return False
    s = "&".join([f.get("notification_type", ""), f.get("operation_id", ""), f.get("amount", ""), f.get("currency", ""),
                  f.get("datetime", ""), f.get("sender", ""), f.get("codepro", ""), config.YOOMONEY_SECRET, f.get("label", "")])
    return hmac.compare_digest(hashlib.sha1(s.encode()).hexdigest(), f.get("sha1_hash", ""))


async def apply_plan(user: dict, code: str, method: str, amount: int, currency: str, ext_id: str) -> bool:
    """Продлить подписку на тариф. Повторный ext_id игнорируется (False)."""
    p = config.plan(code)
    if not p:
        raise ValueError(f"нет тарифа {code}")
    if ext_id and db.one("SELECT 1 FROM payments WHERE ext_id=?", ext_id):
        return False
    acc = account(user)
    await remna.extend(user, p["days"])
    db.ex("INSERT INTO payments(panel_id,method,kind,plan,amount,currency,ext_id,created_at) VALUES(?,?,?,?,?,?,?,?)",
          acc["panel_id"], method, "plan", code, amount, currency, ext_id or None, db.now())
    db.ex("UPDATE accounts SET tariff=? WHERE panel_id=?", p["title"], acc["panel_id"])
    log.info("plan %s → user %s via %s", code, acc["panel_id"], method)
    if acc.get("tg_id"):
        await tg_send(acc["tg_id"], f"🌑 <b>Ты в тени.</b>\nРанг «{p['title']}» активирован: +{p['days']} дн.\nПриложение обновится само.")
    return True


async def topup(panel_id: int, rub: int, method: str, ext_id: str) -> bool:
    if ext_id and db.one("SELECT 1 FROM payments WHERE ext_id=?", ext_id):
        return False
    db.ex("UPDATE accounts SET balance=balance+? WHERE panel_id=?", rub, panel_id)
    db.ex("INSERT INTO payments(panel_id,method,kind,amount,currency,ext_id,created_at) VALUES(?,?,?,?,?,?,?)",
          panel_id, method, "topup", rub, "RUB", ext_id or None, db.now())
    acc = db.one("SELECT tg_id, balance FROM accounts WHERE panel_id=?", panel_id)
    if acc and acc["tg_id"]:
        await tg_send(acc["tg_id"], f"💳 Баланс пополнен на <b>{rub} ₽</b>. Сейчас: {acc['balance']} ₽.")
    return True


async def buy_from_balance(user: dict, code: str) -> tuple[bool, str]:
    p = config.plan(code)
    if not p:
        return False, "Такого ранга нет"
    acc = account(user)
    if acc["balance"] < p["rub"]:
        return False, f"Не хватает {p['rub'] - acc['balance']} ₽ на балансе"
    if not db.ex_count("UPDATE accounts SET balance=balance-? WHERE panel_id=? AND balance>=?", p["rub"], acc["panel_id"], p["rub"]):
        return False, "Не хватает средств на балансе"
    await apply_plan(user, code, "balance", p["rub"], "RUB", f"bal:{acc['panel_id']}:{secrets.token_hex(6)}")
    return True, f"Ранг «{p['title']}» активирован"


async def handle_yoomoney(f: dict) -> str:
    """label: <shortUuid>:<plan> (приложение), p:<panelId>:<plan>:<nonce> (бот/кабинет), t:<panelId>:<nonce> (пополнение)."""
    if not ym_check(f):
        return "bad signature"
    if f.get("unaccepted") == "true" or f.get("codepro") == "true":
        return "not accepted"
    label = f.get("label", "")
    paid = float(f.get("withdraw_amount") or f.get("amount") or 0)
    op = "ym:" + f.get("operation_id", "")
    parts = label.split(":")
    if parts[0] == "t" and len(parts) >= 2:
        await topup(int(parts[1]), int(round(float(f.get("amount") or paid))), "yoomoney", op)
        return "topup"
    if parts[0] == "p" and len(parts) >= 3:
        user, code = await remna.user_by_id(int(parts[1])), parts[2]
    elif len(parts) == 2:
        user, code = await remna.user_by_short(parts[0]), parts[1]
    else:
        return "unknown label"
    p = config.plan(code)
    if not user or not p:
        return "unknown user/plan"
    if paid + 0.5 < p["rub"]:
        # заплатили меньше цены — зачисляем на баланс, чтобы деньги не потерялись
        account(user)
        await topup(remna.uid(user), int(paid), "yoomoney", op)
        return "partial→balance"
    await apply_plan(user, code, "yoomoney", int(paid), "RUB", op)
    return "ok"


# ── уведомления в Telegram ───────────────────────────────────
import contextvars  # noqa: E402

# Каким ботом говорить: по умолчанию клиентский (BOT_TOKEN); служебный бот сообщества ставит свой токен
# на время своих задач — все tg_call/tg_send внутри них идут от его имени.
TOKEN: contextvars.ContextVar[str | None] = contextvars.ContextVar("tg_token", default=None)


def _tok() -> str:
    return TOKEN.get() or config.BOT_TOKEN


def service_token() -> str:
    """Токен служебного бота сообщества: SERVICE_BOT_TOKEN или заданный командой /servicebot."""
    return config.env("SERVICE_BOT_TOKEN", "") or db.kv_get("service_bot_token", "")


class as_bot:
    """async with as_bot(token): … — временно говорить от имени другого бота (None — без изменений)."""
    def __init__(self, token: str | None):
        self.token, self._t = token, None

    async def __aenter__(self):
        if self.token:
            self._t = TOKEN.set(self.token)

    async def __aexit__(self, *exc):
        if self._t is not None:
            TOKEN.reset(self._t)


def as_service():
    return as_bot(service_token() or None)


def as_main():
    return as_bot(config.BOT_TOKEN)

async def tg_call(method: str, payload: dict, attempts: int = 3) -> dict | None:
    """Bot API с повторами: обрыв сети, 5xx и 429 (лимит Telegram) не роняют бота и не теряют сообщение."""
    if not _tok():
        return None
    import asyncio as _asyncio, json as _json
    data = None
    for i in range(attempts):
        try:
            code, raw, _ = await request("POST", f"{config.TG_API}/bot{_tok()}/{method}", json_body=payload,
                                         timeout=40 if method != "getUpdates" else 45)
        except Exception as e:  # обрыв соединения, таймаут, DNS
            log.warning("telegram %s: сеть (%s), попытка %d/%d", method, e, i + 1, attempts)
            await _asyncio.sleep(min(2 ** i, 10)); continue
        try:
            data = _json.loads(raw)
        except ValueError:
            data = None
        if code == 429 or code >= 500:
            wait = ((data or {}).get("parameters") or {}).get("retry_after") or min(2 ** i, 10)
            log.warning("telegram %s: HTTP %s, ждём %s с", method, code, wait)
            await _asyncio.sleep(min(float(wait), 30)); continue
        break
    if data is None:
        return None
    if not data.get("ok"):
        log.warning("telegram %s: %s", method, data.get("description"))
    return data


async def tg_upload(method: str, fields: dict, file_field: str, filename: str, content: bytes) -> dict | None:
    """Вызов Bot API с загрузкой файла (multipart/form-data) — например, setChatPhoto."""
    if not _tok():
        return None
    import json as _json, secrets as _secrets
    b = "----bd" + _secrets.token_hex(12)
    parts = []
    for k, v in fields.items():
        parts.append(f'--{b}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode())
    parts.append(f'--{b}\r\nContent-Disposition: form-data; name="{file_field}"; filename="{filename}"\r\n'
                 f'Content-Type: application/octet-stream\r\n\r\n'.encode() + content + b"\r\n")
    parts.append(f"--{b}--\r\n".encode())
    code, raw, _ = await request("POST", f"{config.TG_API}/bot{_tok()}/{method}", data=b"".join(parts),
                                 headers={"Content-Type": f"multipart/form-data; boundary={b}"}, timeout=60)
    try:
        data = _json.loads(raw)
    except ValueError:
        return None
    if not data.get("ok"):
        log.warning("telegram %s: %s", method, data.get("description"))
    return data


def sync_service_token_file():
    """Токен служебного бота — в data/, чтобы автообновление (updater.sh) слало уведомления от его имени."""
    f = config.DATA_DIR / "service_bot.token"
    tok = service_token()
    try:
        if tok:
            f.write_text(tok); f.chmod(0o600)
        elif f.exists():
            f.unlink()
    except OSError:
        pass


async def tg_send(chat_id: int, text: str, **kw) -> dict | None:
    # Служебный бот пишет только админам и в группы/каналы. Клиентам — всегда клиентский бот:
    # служебного они не запускали, и Telegram не даст ему написать им первым.
    if TOKEN.get() and TOKEN.get() == service_token() and isinstance(chat_id, int) and chat_id > 0 \
            and chat_id not in config.ADMIN_IDS:
        async with as_main():
            return await tg_send(chat_id, text, **kw)
    r = await tg_call("sendMessage", {"chat_id": chat_id, "text": text, "parse_mode": "HTML",
                                       "disable_web_page_preview": True, **kw})
    from . import cleaner  # отложенный импорт
    if cleaner.JUNK.get():
        cleaner.mark_sent(r)
    return r
