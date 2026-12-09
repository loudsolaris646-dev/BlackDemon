"""Настройки из переменных окружения (.env). Всё, что зависит от сервера, — здесь."""
import json
import os
import sqlite3
import time
from pathlib import Path


def env(key: str, default: str = "") -> str:
    return os.environ.get(key, default).strip()




# Telegram
BOT_TOKEN = env("BOT_TOKEN")
BOT_USERNAME = env("BOT_USERNAME", "BlackDemonkvn_bot").lstrip("@")
ADMIN_IDS = {int(x) for x in env("ADMIN_IDS").replace(" ", "").split(",") if x}
TG_API = env("TG_API", "https://api.telegram.org")

# Клиенты, ноды и подписки — своя панель BlackDemon Control (app/panel), настройки панели — в .env (PANEL_*)
# TRIAL_DAYS и DEVICE_LIMIT — значения по умолчанию; в панели («Настройки») их можно поменять без перезапуска
_TRIAL_DAYS = int(env("TRIAL_DAYS", "3"))
_DEVICE_LIMIT = int(env("DEVICE_LIMIT", "3"))
WL_NODE_TAG = env("WL_NODE_TAG", "WL")              # ноды, в имени которых есть это слово, — мост «белых списков»

# Домены
SITE_URL = env("SITE_URL", "https://blackdemon.online").rstrip("/")
API_URL = env("API_URL", "https://api.layersync.online").rstrip("/")
APP_URL = env("APP_URL", "https://app.layersync.online").rstrip("/")
ROUTER_URL = env("ROUTER_URL", "https://router.layersync.online").rstrip("/")
PANEL_URL = env("PANEL_URL", "https://srv-data-sync.pro").rstrip("/")
# прежние адреса: уже установленные приложения и роутеры обновляются с них — сервис отвечает и там
APP_HOSTS = {h for h in [APP_URL.split("//")[-1], *env("APP_HOSTS_OLD", "app.blackdemon.online").split(",")] if h}
ROUTER_HOSTS = {h for h in [ROUTER_URL.split("//")[-1], *env("ROUTER_HOSTS_OLD", "router.blackdemon.online").split(",")] if h}
SUB_URL = env("SUB_URL", "https://sub.layersync.online").rstrip("/")
SUPPORT_URL = env("SUPPORT_URL", "https://t.me/blackdemon_support2")
# Онлайн-поддержка из приложения: сообщения идут в Telegram этому аккаунту (он должен один раз нажать /start в боте)
# или в чат SUPPORT_CHAT_ID (группа поддержки, бот — участник). Ответ — «Ответить» на сообщение бота.
# канал новостей: /notice и /news публикуют туда пост (бот должен быть админом канала с правом публикации)
NEWS_CHANNEL = env("NEWS_CHANNEL", "")  # старый канал @blackdemon_news больше не используется (см. newsmove.py)
# Куда публиковать новости: ссылка на чат/тему (t.me/c/<id>/<тема>) или @канал. Меняется командой /setnews.
COMMUNITY_URL = env("COMMUNITY_URL", "https://t.me/blackdemon_hub")
NEWS_TARGET = env("NEWS_TARGET", "https://t.me/blackdemon_hub/1")
SUPPORT_USERNAME = env("SUPPORT_USERNAME", "blackdemon_support2").lstrip("@").lower()
SUPPORT_CHAT_ID = env("SUPPORT_CHAT_ID", "")
BOT_URL = f"https://t.me/{BOT_USERNAME}"


def miniapp_link(page: str = "") -> str:
    """Прямая ссылка: открывает главный Mini App бота сразу, минуя чат (нужно включить в @BotFather)."""
    return f"{BOT_URL}?startapp={page}" if page else f"{BOT_URL}?startapp"

# Оплата ЮMoney (кошелёк 4100… и секрет HTTP-уведомлений из настроек кошелька)
YOOMONEY_WALLET = env("YOOMONEY_WALLET")
YOOMONEY_SECRET = env("YOOMONEY_SECRET")

# Прочее
SECRET_KEY = env("SECRET_KEY", "change-me")
DATA_DIR = Path(env("DATA_DIR", "/data"))
# Тарифы: data/plans.json (редактируются в панели) или образец plans.json рядом с кодом.
_DEFAULT_PLANS = Path(__file__).parent.parent / "plans.json"
_plans_cache: tuple = (None, 0.0, [])


def plans_file() -> Path:
    own = DATA_DIR / "plans.json"
    return Path(env("PLANS_FILE")) if env("PLANS_FILE") else (own if own.exists() else _DEFAULT_PLANS)


def compute_plans(plans: list[dict]) -> list[dict]:
    """Скидка и «в месяц» считаются сами."""
    plans = [dict(p) for p in plans]
    base = next((p for p in plans if p["days"] <= 31), plans[0])
    month_rub = base["rub"] * 30 / base["days"] if base.get("rub") else 0
    for p in plans:
        months = max(p["days"] / 30, 1)
        p["per_month"] = round(p["stars"] / months)
        p["per_month_rub"] = round(p.get("rub", 0) / months)
        p["discount"] = round(100 - p["rub"] / (month_rub * months) * 100) if month_rub and p.get("rub") and p["days"] > 31 else 0
    return plans


def load_plans() -> list[dict]:
    """Тарифы: code, title, days, stars, rub. Перечитываются, когда файл изменился (правка в панели)."""
    global _plans_cache
    f = plans_file()
    try:
        mt = f.stat().st_mtime
    except OSError:
        mt = 0.0
    if _plans_cache[0] != f or _plans_cache[1] != mt:
        _plans_cache = (f, mt, compute_plans(json.loads(f.read_text(encoding="utf-8"))))
    return _plans_cache[2]


def plan(code: str) -> dict | None:
    return next((p for p in load_plans() if p["code"] == code), None)


_rt_cache: dict = {}


def runtime(key: str, default):
    """Настройка из панели (таблица settings общей базы), кэш 5 с. Нет — значение из .env."""
    now = time.time()
    c = _rt_cache.get(key)
    if c and now - c[0] < 5:
        return c[1]
    val = default
    try:
        con = sqlite3.connect(f"file:{DATA_DIR / 'blackdemon.db'}?mode=ro", uri=True, timeout=2)
        try:
            row = con.execute("SELECT value FROM settings WHERE key=?", (key,)).fetchone()
        finally:
            con.close()
        if row and row[0] not in (None, "null", '""'):
            val = json.loads(row[0])
    except (sqlite3.Error, ValueError):
        pass
    _rt_cache[key] = (now, val)
    return val


def __getattr__(name):
    # config.PLANS / TRIAL_DAYS / DEVICE_LIMIT — всегда актуальные (меняются в панели без перезапуска)
    if name == "PLANS":
        return load_plans()
    if name == "TRIAL_DAYS":
        return int(runtime("trial_days", _TRIAL_DAYS))
    if name == "DEVICE_LIMIT":
        return int(runtime("device_limit", _DEVICE_LIMIT))
    raise AttributeError(name)
