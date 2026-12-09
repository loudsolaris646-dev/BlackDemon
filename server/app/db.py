"""SQLite: аккаунты (баланс, логин кабинета), платежи, уведомления. Одна база на /data/blackdemon.db."""
import sqlite3
import threading
import time

from . import config

_lock = threading.Lock()
_conn: sqlite3.Connection | None = None

SCHEMA = """
CREATE TABLE IF NOT EXISTS accounts (
    panel_id    INTEGER PRIMARY KEY,          -- id клиента в панели BlackDemon Control (users.id)
    tg_id       INTEGER,
    short_uuid  TEXT,
    login       TEXT UNIQUE,
    pass_enc    TEXT,
    balance     INTEGER NOT NULL DEFAULT 0,   -- рубли
    tariff      TEXT,
    created_at  INTEGER
);
CREATE INDEX IF NOT EXISTS accounts_tg ON accounts(tg_id);
CREATE INDEX IF NOT EXISTS accounts_short ON accounts(short_uuid);
CREATE TABLE IF NOT EXISTS payments (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    panel_id    INTEGER,
    method      TEXT,                          -- stars | yoomoney | balance | admin
    kind        TEXT,                          -- plan | topup
    plan        TEXT,
    amount      INTEGER,
    currency    TEXT,
    ext_id      TEXT UNIQUE,                   -- защита от повторного зачисления
    created_at  INTEGER
);
CREATE TABLE IF NOT EXISTS notices (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    title       TEXT, body TEXT, level TEXT DEFAULT 'info',
    created_at  INTEGER
);
CREATE TABLE IF NOT EXISTS kv (k TEXT PRIMARY KEY, v TEXT);
CREATE TABLE IF NOT EXISTS junk (                -- служебные сообщения для ночной уборки
    chat_id INTEGER, msg_id INTEGER, ts INTEGER, bot TEXT, PRIMARY KEY (chat_id, msg_id)
);
CREATE TABLE IF NOT EXISTS support_msgs (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    short       TEXT,                          -- shortUuid подписки = диалог
    dir         TEXT,                          -- in (от пользователя) | out (ответ поддержки)
    text        TEXT,
    tg_msg_id   INTEGER,                       -- сообщение бота в чате поддержки (для «Ответить»)
    created_at  INTEGER
);
CREATE INDEX IF NOT EXISTS support_short ON support_msgs(short, id);
CREATE INDEX IF NOT EXISTS support_tg ON support_msgs(tg_msg_id);
"""


def conn() -> sqlite3.Connection:
    global _conn
    if _conn is None:
        config.DATA_DIR.mkdir(parents=True, exist_ok=True)
        _conn = sqlite3.connect(config.DATA_DIR / "blackdemon.db", check_same_thread=False, isolation_level=None)
        _conn.row_factory = sqlite3.Row
        _conn.execute("PRAGMA journal_mode=WAL")
        _conn.execute("PRAGMA busy_timeout=5000")   # база общая с панелью и ботом
        _conn.executescript(SCHEMA)
    return _conn


def q(sql: str, *args) -> list[sqlite3.Row]:
    with _lock:
        return conn().execute(sql, args).fetchall()


def one(sql: str, *args) -> sqlite3.Row | None:
    rows = q(sql, *args)
    return rows[0] if rows else None


def ex(sql: str, *args) -> int:
    with _lock:
        cur = conn().execute(sql, args)
        return cur.lastrowid


def ex_count(sql: str, *args) -> int:
    """Как ex, но возвращает число изменённых строк (для «списать, если хватает»)."""
    with _lock:
        cur = conn().execute(sql, args)
        return cur.rowcount


def now() -> int:
    return int(time.time())


# ── kv ────────────────────────────────────────────────────────
def kv_get(k: str, default: str = "") -> str:
    r = one("SELECT v FROM kv WHERE k=?", k)
    return r["v"] if r else default


def kv_set(k: str, v: str):
    ex("INSERT INTO kv(k,v) VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v", k, v)
