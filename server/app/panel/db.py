"""Таблицы панели в общей базе сервиса (/data/blackdemon.db): клиенты, устройства, ноды, профили,
админы панели, сессии, аудит, задания, настройки. Бот и сайт читают ту же базу."""
import json
import sqlite3
import threading
import time

from .config import DB_PATH

_lock = threading.RLock()
_conn = sqlite3.connect(DB_PATH, check_same_thread=False, isolation_level=None)
_conn.row_factory = sqlite3.Row
_conn.execute("PRAGMA journal_mode=WAL")
_conn.execute("PRAGMA foreign_keys=ON")
_conn.execute("PRAGMA busy_timeout=5000")

SCHEMA = """
CREATE TABLE IF NOT EXISTS admins(
  id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, pw TEXT NOT NULL,
  role TEXT NOT NULL DEFAULT 'admin', totp_secret TEXT, totp_enabled INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL, last_login INTEGER);
CREATE TABLE IF NOT EXISTS sessions(
  id TEXT PRIMARY KEY, admin_id INTEGER NOT NULL REFERENCES admins(id) ON DELETE CASCADE,
  expires INTEGER NOT NULL, ip TEXT, ua TEXT, created_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS audit(
  id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, admin TEXT, action TEXT,
  target TEXT, detail TEXT, ip TEXT);
CREATE TABLE IF NOT EXISTS jobs(
  id TEXT PRIMARY KEY, kind TEXT, target TEXT, status TEXT, created_at INTEGER,
  finished_at INTEGER, log TEXT DEFAULT '', admin TEXT);
CREATE TABLE IF NOT EXISTS settings(key TEXT PRIMARY KEY, value TEXT);

CREATE TABLE IF NOT EXISTS profiles(
  id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT UNIQUE NOT NULL, name TEXT NOT NULL,
  config TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL);

CREATE TABLE IF NOT EXISTS nodes(
  id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT UNIQUE NOT NULL, name TEXT NOT NULL,
  country TEXT DEFAULT 'XX', address TEXT NOT NULL,          -- адрес для клиентов (домен)
  host TEXT NOT NULL,                                        -- адрес для SSH и агента
  agent_port INTEGER NOT NULL DEFAULT 2222, ssh_port INTEGER NOT NULL DEFAULT 22,
  ssh_user TEXT NOT NULL DEFAULT 'root', host_key TEXT,
  profile_id INTEGER REFERENCES profiles(id) ON DELETE SET NULL,
  inbound_tags TEXT DEFAULT '[]', enabled INTEGER NOT NULL DEFAULT 1,
  traffic_limit INTEGER NOT NULL DEFAULT 0, used_bytes INTEGER NOT NULL DEFAULT 0,
  reset_day INTEGER NOT NULL DEFAULT 0, last_reset_at INTEGER,
  config_hash TEXT, installed INTEGER NOT NULL DEFAULT 0, online INTEGER NOT NULL DEFAULT 0,
  last_seen INTEGER, xray_version TEXT, users_online INTEGER NOT NULL DEFAULT 0,
  ping_ms INTEGER, sys TEXT, last_error TEXT, sort INTEGER NOT NULL DEFAULT 100,
  created_at INTEGER NOT NULL);

CREATE TABLE IF NOT EXISTS users(
  id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT UNIQUE NOT NULL, vless_uuid TEXT UNIQUE NOT NULL,
  short_uuid TEXT UNIQUE NOT NULL, username TEXT UNIQUE NOT NULL, telegram_id INTEGER,
  email TEXT, description TEXT, status TEXT NOT NULL DEFAULT 'ACTIVE',
  expire_at INTEGER NOT NULL, traffic_limit INTEGER NOT NULL DEFAULT 0,
  used_bytes INTEGER NOT NULL DEFAULT 0, lifetime_bytes INTEGER NOT NULL DEFAULT 0,
  reset_strategy TEXT NOT NULL DEFAULT 'NO_RESET', last_reset_at INTEGER,
  online_at INTEGER, sub_updated_at INTEGER, sub_ua TEXT, notified TEXT DEFAULT '{}',
  device_limit INTEGER,
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS users_tg ON users(telegram_id);

CREATE TABLE IF NOT EXISTS devices(
  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, hwid TEXT NOT NULL,
  platform TEXT, os_version TEXT, model TEXT, user_agent TEXT, ip TEXT,
  created_at INTEGER NOT NULL, last_seen INTEGER NOT NULL, PRIMARY KEY(user_id, hwid));

CREATE TABLE IF NOT EXISTS traffic_daily(
  day TEXT NOT NULL, node_id INTEGER NOT NULL, bytes INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY(day, node_id));
"""

# новые колонки для уже работающих баз (обновление без пересоздания)
MIGRATIONS = {
    "nodes": {"camouflage": "INTEGER NOT NULL DEFAULT 0", "camo_template": "TEXT", "camo_html": "TEXT",
              "camo_since": "INTEGER", "camo_status": "TEXT"},
}

with _lock:
    _conn.executescript(SCHEMA)
    for _t, _cols in MIGRATIONS.items():
        _have = {r[1] for r in _conn.execute(f"PRAGMA table_info({_t})")}
        for _c, _decl in _cols.items():
            if _c not in _have:
                _conn.execute(f"ALTER TABLE {_t} ADD COLUMN {_c} {_decl}")


def q(sql: str, args: tuple = ()) -> list[dict]:
    with _lock:
        return [dict(r) for r in _conn.execute(sql, args).fetchall()]


def one(sql: str, args: tuple = ()) -> dict | None:
    rows = q(sql, args)
    return rows[0] if rows else None


def ex(sql: str, args: tuple = ()) -> int:
    with _lock:
        return _conn.execute(sql, args).lastrowid


def many(sql: str, rows: list[tuple]) -> None:
    with _lock:
        _conn.execute("BEGIN")
        try:
            _conn.executemany(sql, rows)
            _conn.execute("COMMIT")
        except Exception:
            _conn.execute("ROLLBACK")
            raise


def get_setting(key: str, default=None):
    row = one("SELECT value FROM settings WHERE key=?", (key,))
    if not row:
        return default
    try:
        return json.loads(row["value"])
    except Exception:
        return default


def set_setting(key: str, value) -> None:
    ex("INSERT INTO settings(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value",
       (key, json.dumps(value, ensure_ascii=False)))


def audit(admin: str, action: str, target: str = "", detail: str = "", ip: str = "") -> None:
    ex("INSERT INTO audit(ts,admin,action,target,detail,ip) VALUES(?,?,?,?,?,?)",
       (int(time.time()), admin, action, str(target), detail[:2000], ip))
