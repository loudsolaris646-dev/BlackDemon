"""
Прокси для Telegram (MTProto, Fake TLS) на этом же VDS.

• Каждый пользователь получает свой секрет — ссылку нельзя «раздать всем»: отключается одним действием.
• Доступ — пока подписка активна (включая пробный период). Истекла — секрет убирается из прокси,
  продлил — возвращается тот же (ссылку переустанавливать не нужно).
• Fake TLS: для провайдера соединение выглядит как HTTPS к нашему домену; любой «не-Telegram»
  запрос (сканер ТСПУ, браузер) прокси пересылает на настоящий сайт этого домена через Caddy.
• Бот пишет конфиг в data/mtproxy/config.py, контейнер mtproxy перечитывает его без обрыва соединений.

Админ: /proxy — статус и управление (вкл/выкл, перевыпуск ключа, промо-тег @MTProxybot).
"""
import asyncio
import logging
import secrets
from urllib.parse import quote

from . import config, db, remna

log = logging.getLogger("blackdemon.tgproxy")

HOST = config.env("PROXY_HOST", config.SITE_URL.split("://")[-1])        # куда подключается Telegram
PORT = int(config.env("PROXY_PORT", "8443"))
TLS_DOMAIN = config.env("PROXY_TLS_DOMAIN", HOST)                         # под какой сайт маскируемся
MASK_HOST = config.env("PROXY_MASK_HOST", "caddy")                        # где этот сайт (Caddy в docker-сети)
MASK_PORT = int(config.env("PROXY_MASK_PORT", "443"))
MAX_CONNS = int(config.env("PROXY_MAX_CONNS", "100"))                     # соединений на пользователя (0 — без лимита)
CONF_DIR = config.DATA_DIR / "mtproxy"
CONF = CONF_DIR / "config.py"

SCHEMA = """
CREATE TABLE IF NOT EXISTS tg_proxy (
    panel_id   INTEGER PRIMARY KEY,
    tg_id      INTEGER,
    secret     TEXT NOT NULL,
    active     INTEGER NOT NULL DEFAULT 1,     -- 0 — подписка истекла, секрет убран из прокси
    created_at INTEGER
);
"""


def _init():
    db.conn().executescript(SCHEMA)


def enabled() -> bool:
    return db.kv_get("proxy_enabled", "1" if config.env("PROXY_ENABLED", "1") == "1" else "0") == "1"


def set_enabled(on: bool):
    db.kv_set("proxy_enabled", "1" if on else "0")
    write_config()


def ad_tag() -> str:
    return db.kv_get("proxy_ad_tag", config.env("PROXY_AD_TAG"))


def set_ad_tag(tag: str):
    db.kv_set("proxy_ad_tag", tag)
    write_config()


def _full_secret(secret: str) -> str:
    """ee + секрет + домен в hex — формат Fake TLS для клиентов Telegram."""
    return "ee" + secret + TLS_DOMAIN.encode().hex()


def links(secret: str) -> dict:
    q = f"server={quote(HOST)}&port={PORT}&secret={_full_secret(secret)}"
    return {"tg": f"tg://proxy?{q}", "https": f"https://t.me/proxy?{q}", "server": HOST, "port": PORT,
            "secret": _full_secret(secret)}


def write_config():
    """Конфиг mtprotoproxy: только активные пользователи. Пустой список — служебный пользователь (прокси не падает)."""
    _init()
    users = {}
    if enabled():
        for r in db.q("SELECT panel_id, secret FROM tg_proxy WHERE active=1"):
            users[f"u{r['panel_id']}"] = r["secret"]
    if not users:
        svc = db.kv_get("proxy_service_secret") or secrets.token_hex(16)
        db.kv_set("proxy_service_secret", svc)
        users["_service"] = svc
    lines = [
        "# Создаётся ботом BlackDemon автоматически — не редактируй вручную.",
        f"PORT = {PORT}",
        f"USERS = {users!r}",
        'MODES = {"classic": False, "secure": False, "tls": True}',
        f"TLS_DOMAIN = {TLS_DOMAIN!r}",
        "MASK = True",
        f"MASK_HOST = {MASK_HOST!r}",
        f"MASK_PORT = {MASK_PORT}",
        f"AD_TAG = {ad_tag()!r}",
        "PREFER_IPV6 = False",
        "LISTEN_ADDR_IPV6 = \"\"  # в docker-сети только IPv4",
        "STATS_PRINT_PERIOD = 3600",
    ]
    if MAX_CONNS > 0:
        lines.append(f"USER_MAX_TCP_CONNS = {{k: {MAX_CONNS} for k in USERS}}")
    CONF_DIR.mkdir(parents=True, exist_ok=True)
    tmp = CONF.with_suffix(".tmp")
    tmp.write_text("\n".join(lines) + "\n", encoding="utf-8")
    tmp.replace(CONF)


def _active(u: dict) -> bool:
    return remna.status(u) == "ACTIVE"


async def get_link(u: dict, tg_id: int | None) -> tuple[dict | None, str]:
    """Ссылка на прокси для пользователя. (links, "") или (None, причина)."""
    _init()
    if not enabled():
        return None, "Прокси для Telegram временно выключен."
    if not _active(u):
        return None, "Прокси доступен с активной подпиской. Продли ранг — и ссылка заработает."
    pid = remna.uid(u)
    r = db.one("SELECT secret, active FROM tg_proxy WHERE panel_id=?", pid)
    if not r:
        sec = secrets.token_hex(16)
        db.ex("INSERT INTO tg_proxy(panel_id,tg_id,secret,active,created_at) VALUES(?,?,?,1,?)", pid, tg_id, sec, db.now())
        write_config()
    else:
        sec = r["secret"]
        if not r["active"]:
            db.ex("UPDATE tg_proxy SET active=1 WHERE panel_id=?", pid)
            write_config()
    return links(sec), ""


def reissue(panel_id: int) -> bool:
    """Новый секрет (старая ссылка перестаёт работать)."""
    _init()
    n = db.ex("UPDATE tg_proxy SET secret=? WHERE panel_id=?", secrets.token_hex(16), panel_id)
    write_config()
    return n > 0


def reissue_all() -> int:
    _init()
    rows = db.q("SELECT panel_id FROM tg_proxy")
    for r in rows:
        db.ex("UPDATE tg_proxy SET secret=? WHERE panel_id=?", secrets.token_hex(16), r["panel_id"])
    write_config()
    return len(rows)


def stats() -> dict:
    _init()
    r = db.one("SELECT COUNT(*) n, COALESCE(SUM(active),0) a FROM tg_proxy")
    return {"users": r["n"], "active": r["a"], "enabled": enabled(), "host": HOST, "port": PORT,
            "tls_domain": TLS_DOMAIN, "ad_tag": ad_tag()}


async def _tcp(host: str, port: int, tls_sni: str | None = None, timeout: float = 4) -> str:
    """'' — доступно, иначе текст ошибки."""
    import ssl
    try:
        ctx = None
        if tls_sni:
            ctx = ssl.create_default_context()
        r, w = await asyncio.wait_for(asyncio.open_connection(host, port, ssl=ctx, server_hostname=tls_sni), timeout)
        w.close()
        return ""
    except Exception as e:  # noqa: BLE001
        import html as _h
        return _h.escape(f"{type(e).__name__}: {e}"[:120])


async def diagnose() -> str:
    """Проверка для админа: контейнер, порт снаружи, маскировка, лог прокси."""
    out = []
    conf_ok = CONF.exists()
    out.append(("✅" if conf_ok else "❌") + " конфиг прокси" + ("" if conf_ok else " не создан"))
    e = await _tcp("mtproxy", PORT)
    out.append("✅ контейнер mtproxy принимает соединения" if not e else
               f"❌ контейнер mtproxy не отвечает ({e}).\n   На VDS: <code>cd /opt/BlackDemon/server && docker compose up -d --build mtproxy</code>")
    e = await _tcp(HOST, PORT)
    out.append(f"✅ {HOST}:{PORT} доступен снаружи" if not e else
               f"❌ {HOST}:{PORT} недоступен ({e}).\n   Откройте порт {PORT}/tcp в панели хостера (облачный файрвол) и <code>ufw allow {PORT}/tcp</code>")
    e = await _tcp(HOST, PORT, tls_sni=TLS_DOMAIN)
    out.append(f"✅ маскировка: на {PORT} отдаётся сайт {TLS_DOMAIN} с настоящим сертификатом" if not e else
               f"⚠️ маскировка не отвечает ({e}) — Telegram может работать, но проверки ТСПУ увидят странный ответ")
    log_path = CONF_DIR / "proxy.log"
    if log_path.exists():
        tail = log_path.read_text(errors="replace").strip().splitlines()[-12:]
        import html as _h
        out.append("\n<b>Лог прокси:</b>\n<pre>" + _h.escape("\n".join(tail))[-3000:] + "</pre>")
    else:
        out.append("ℹ️ лога прокси пока нет (контейнер ещё не запускался с новой версией)")
    return "\n".join(out)


async def loop():
    """Раз в 30 минут: истёкшие подписки — секрет из прокси убираем, продлённые — возвращаем."""
    _init()
    write_config()
    while True:
        try:
            changed = False
            for r in db.q("SELECT panel_id, active FROM tg_proxy"):
                try:
                    u = await remna.user_by_id(r["panel_id"])
                except Exception:  # noqa: BLE001 — панель недоступна: ничего не меняем
                    continue
                want = 1 if (u and _active(u)) else 0
                if want != r["active"]:
                    db.ex("UPDATE tg_proxy SET active=? WHERE panel_id=?", want, r["panel_id"])
                    changed = True
                await asyncio.sleep(0.2)
            if changed:
                write_config()
        except Exception:  # noqa: BLE001
            log.exception("tgproxy loop")
        await asyncio.sleep(1800)
