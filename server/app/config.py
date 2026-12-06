"""Настройки из переменных окружения (.env). Всё, что зависит от сервера, — здесь."""
import json
import os
from pathlib import Path


def env(key: str, default: str = "") -> str:
    return os.environ.get(key, default).strip()


def _headers(raw: str) -> dict:
    """REMNA_EXTRA_HEADERS="X-Api-Key: abc; Cookie: k=v" → dict."""
    out = {}
    for part in raw.split(";"):
        if ":" in part:
            k, v = part.split(":", 1)
            out[k.strip()] = v.strip()
    return out


# Telegram
BOT_TOKEN = env("BOT_TOKEN")
BOT_USERNAME = env("BOT_USERNAME", "BlackDemonkvn_bot").lstrip("@")
ADMIN_IDS = {int(x) for x in env("ADMIN_IDS").replace(" ", "").split(",") if x}
TG_API = env("TG_API", "https://api.telegram.org")

# Remnawave 3.x
REMNA_URL = env("REMNA_URL").rstrip("/")            # https://srv-data-sync.pro
REMNA_TOKEN = env("REMNA_TOKEN")                    # API-токен из панели (Settings → API Tokens)
REMNA_SQUADS = [x.strip() for x in env("REMNA_SQUADS").split(",") if x.strip()]  # uuid внутренних сквадов для новых пользователей
REMNA_EXTRA_HEADERS = _headers(env("REMNA_EXTRA_HEADERS"))
TRIAL_DAYS = int(env("TRIAL_DAYS", "3"))
DEVICE_LIMIT = int(env("DEVICE_LIMIT", "3"))
WL_NODE_TAG = env("WL_NODE_TAG", "WL")              # ноды, в имени которых есть это слово, — мост «белых списков»

# Домены
SITE_URL = env("SITE_URL", "https://blackdemon.online").rstrip("/")
API_URL = env("API_URL", "https://api.layersync.online").rstrip("/")
APP_URL = env("APP_URL", "https://app.blackdemon.online").rstrip("/")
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
GITHUB_REPO = env("GITHUB_REPO", "loudsolaris646-dev/BlackDemon")
# Свои тарифы кладём в data/plans.json — автообновление из GitHub их не трогает.
_own_plans = DATA_DIR / "plans.json"
PLANS_FILE = Path(env("PLANS_FILE", str(_own_plans if _own_plans.exists() else Path(__file__).parent.parent / "plans.json")))


def load_plans() -> list[dict]:
    """Тарифы: code, title, days, stars, rub. Скидка и «в месяц» считаются сами."""
    plans = json.loads(PLANS_FILE.read_text(encoding="utf-8"))
    base = next((p for p in plans if p["days"] <= 31), plans[0])
    month_rub = base["rub"] * 30 / base["days"] if base.get("rub") else 0
    for p in plans:
        months = max(p["days"] / 30, 1)
        p["per_month"] = round(p["stars"] / months)
        p["per_month_rub"] = round(p.get("rub", 0) / months)
        p["discount"] = round(100 - p["rub"] / (month_rub * months) * 100) if month_rub and p.get("rub") and p["days"] > 31 else 0
    return plans


PLANS = load_plans()


def plan(code: str) -> dict | None:
    return next((p for p in PLANS if p["code"] == code), None)
