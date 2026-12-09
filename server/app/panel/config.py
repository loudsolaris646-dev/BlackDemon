"""Настройки панели BlackDemon Control. Берутся из того же .env, что и бот/сайт; почти всё имеет
разумные значения по умолчанию из общих настроек сервера (app/config.py)."""
import hashlib
from pathlib import Path

from .. import config as sc

env = sc.env


def env_bool(key: str, default: bool = False) -> bool:
    v = env(key)
    return default if not v else v.lower() in ("1", "true", "yes", "on")


BASE_DIR = Path(__file__).resolve().parent
DATA_DIR = sc.DATA_DIR / "panel"
DATA_DIR.mkdir(parents=True, exist_ok=True)
DB_PATH = sc.DATA_DIR / "blackdemon.db"          # одна база на весь сервис
SSH_DIR = DATA_DIR / "ssh"
PKI_DIR = DATA_DIR / "pki"
WEB_DIR = BASE_DIR / "web"
NODE_DIR = BASE_DIR / "node"

# Секрет панели: отдельный PANEL_SECRET или производный от общего SECRET_KEY
SECRET = env("PANEL_SECRET") or hashlib.sha256(f"bd-panel:{sc.SECRET_KEY}".encode()).hexdigest()

# Скрытый путь панели. Не задан — выводится из SECRET_KEY (стабильный и неугадываемый), см. data/panel/FIRST_LOGIN.txt
PANEL_PATH = "/" + (env("PANEL_PATH") or "cp-" + hashlib.sha256(f"path:{sc.SECRET_KEY}".encode()).hexdigest()[:14]).strip("/")
ADMIN_USERNAME = env("PANEL_ADMIN", "owner")
ADMIN_PASSWORD = env("PANEL_PASSWORD")
SESSION_HOURS = int(env("PANEL_SESSION_HOURS", "12"))
COOKIE_SECURE = env_bool("PANEL_COOKIE_SECURE", True)
ADMIN_IP_ALLOWLIST = [x.strip() for x in env("PANEL_IP_ALLOWLIST").split(",") if x.strip()]

# Публичный IP этого VDS: только ему ноды откроют порт агента
PANEL_PUBLIC_IP = env("PANEL_PUBLIC_IP")
AGENT_PORT = int(env("AGENT_PORT", "2222"))
SYNC_INTERVAL = int(env("SYNC_INTERVAL", "30"))

# Подписки и бренд — общие с ботом и сайтом
SUB_BASE_URL = sc.SUB_URL
BRAND_TITLE = env("BRAND_TITLE", "BlackDemon")
SUPPORT_URL = sc.SUPPORT_URL
WEBSITE_URL = sc.SITE_URL
APP_URL = sc.APP_URL
SUB_UPDATE_HOURS = int(env("SUB_UPDATE_HOURS", "6"))
DEVICE_LIMIT = sc.DEVICE_LIMIT
WL_NODE_TAG = sc.WL_NODE_TAG

# Ключ публикации релизов скриптом (scripts/publish_*.sh, publish.ps1, сборка в CI). Пусто — только из панели.
RELEASE_TOKEN = env("RELEASE_TOKEN")

# Внешний API для сторонних сервисов (бот и сайт работают с панелью напрямую и его не используют)
INTERNAL_KEY = env("PANEL_INTERNAL_KEY")

# Алерты: служебный бот сообщества (если подключён) или клиентский бот → админам из ADMIN_IDS
# алерты получают все ADMIN_IDS от служебного бота сообщества (если подключён), иначе от клиентского бота


