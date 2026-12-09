"""BlackDemon Control — панель управления всем сервисом: клиенты, устройства, ноды, протоколы, подписки,
оплаты, релизы приложения и прошивки, уведомления. Работает в процессе сайта (app/asgi.py)."""
import asyncio
import ipaddress
import json
import logging
import secrets
import tempfile
import time
import uuid as uuidlib
import zipfile
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import APIRouter, Depends, FastAPI, File, Form, HTTPException, Request, Response, UploadFile
from fastapi.responses import FileResponse, PlainTextResponse, RedirectResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, Field

from .. import config as sc, db as sdb, releases
from . import backups, camo, config, core, db, importer, installer, pki, security, sub, telegram
from . import templates_lib as tl

log = logging.getLogger("bd.panel")
ROLES = {"support": 1, "admin": 2, "owner": 3}
COOKIE = "bd_panel"
GB = 1024 ** 3


def bootstrap_owner():
    if db.one("SELECT id FROM admins LIMIT 1"):
        return
    pw = config.ADMIN_PASSWORD or secrets.token_urlsafe(14)
    db.ex("INSERT INTO admins(username,pw,role,created_at) VALUES(?,?,?,?)",
          (config.ADMIN_USERNAME, security.hash_password(pw), "owner", int(time.time())))
    if not config.ADMIN_PASSWORD:
        (config.DATA_DIR / "FIRST_LOGIN.txt").write_text(
            f"Панель: {config.PANEL_URL}/\nЛогин: {config.ADMIN_USERNAME}\nПароль: {pw}\n")
        log.warning("Панель: создан владелец %s, пароль в data/panel/FIRST_LOGIN.txt (удали файл после входа)",
                    config.ADMIN_USERNAME)


@asynccontextmanager
async def lifespan(_app):
    bootstrap_owner()
    pki.ensure_ca()
    installer.panel_key()
    db.ex("UPDATE jobs SET status='error' WHERE status='running'")
    task = asyncio.create_task(core.loop())
    btask = asyncio.create_task(backups.loop())
    log.info("Панель: %s/ · подписки: %s/<id>", config.PANEL_URL, config.SUB_BASE_URL)
    yield
    task.cancel()
    btask.cancel()


app = FastAPI(lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)


@app.middleware("http")
async def harden(request: Request, call_next):
    resp = await call_next(request)
    h = resp.headers
    h["X-Content-Type-Options"] = "nosniff"
    h["Referrer-Policy"] = "no-referrer"
    if _is_panel(request.scope):
        h["X-Frame-Options"] = "DENY"
        h["Cache-Control"] = "no-store"
        h["X-Robots-Tag"] = "noindex, nofollow"
        h["Content-Security-Policy"] = (
            "default-src 'self'; script-src 'self' https://cdnjs.cloudflare.com; "
            "style-src 'self' https://fonts.googleapis.com 'unsafe-inline'; font-src 'self' https://fonts.gstatic.com; "
            "img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")
    return resp


@app.exception_handler(404)
async def not_found(_r, _e):
    return PlainTextResponse("", status_code=404)


# ======================================================================= авторизация
def client_ip(request: Request) -> str:
    fwd = request.headers.get("x-forwarded-for", "").split(",")[0].strip()
    return request.headers.get("x-real-ip") or fwd or (request.client.host if request.client else "")


def ip_allowed(ip: str) -> bool:
    if not config.ADMIN_IP_ALLOWLIST:
        return True
    try:
        a = ipaddress.ip_address(ip)
        return any(a in ipaddress.ip_network(n, strict=False) for n in config.ADMIN_IP_ALLOWLIST)
    except ValueError:
        return False


def current_admin(request: Request) -> dict:
    ip = client_ip(request)
    if not ip_allowed(ip):
        raise HTTPException(404)
    sid = security.session_from_cookie(request.cookies.get(COOKIE))
    if not sid:
        raise HTTPException(401, "Требуется вход")
    row = db.one("""SELECT a.id,a.username,a.role,a.totp_enabled,s.expires FROM sessions s
                    JOIN admins a ON a.id=s.admin_id WHERE s.id=?""", (sid,))
    if not row or row["expires"] < time.time():
        raise HTTPException(401, "Сессия истекла")
    if request.method not in ("GET", "HEAD") and request.headers.get("x-bd-csrf") != "1":
        raise HTTPException(403, "CSRF")
    row["sid"], row["ip"] = sid, ip
    return row


def need(role: str):
    def dep(a: dict = Depends(current_admin)) -> dict:
        if ROLES.get(a["role"], 0) < ROLES[role]:
            raise HTTPException(403, "Недостаточно прав")
        return a
    return dep


def act(a: dict, action: str, target="", detail: str = ""):
    db.audit(a["username"], action, str(target), detail, a["ip"])


api = APIRouter(prefix=config.PANEL_PATH + "/api")


class LoginIn(BaseModel):
    username: str = Field(max_length=64)
    password: str = Field(max_length=256)
    totp: str = Field(default="", max_length=8)


@api.post("/auth/login")
async def login(body: LoginIn, request: Request, response: Response):
    ip = client_ip(request)
    if not ip_allowed(ip):
        raise HTTPException(404)
    keys = (f"ip:{ip}", f"u:{body.username.lower()}")
    if any(security.login_limiter.blocked(k) for k in keys):
        raise HTTPException(429, "Слишком много попыток. Подожди 15 минут.")
    adm = db.one("SELECT * FROM admins WHERE username=?", (body.username,))
    good = bool(adm) and security.verify_password(body.password, adm["pw"])
    if good and adm["totp_enabled"]:
        if not body.totp:
            return {"need_totp": True}
        good = security.totp_verify(adm["totp_secret"], body.totp)
    if not good:
        for k in keys:
            security.login_limiter.hit(k)
        db.audit(body.username, "login_fail", "", "", ip)
        await asyncio.sleep(0.8)
        if adm and security.login_limiter.blocked(f"u:{body.username.lower()}"):
            await telegram.alert(f"⚠️ Перебор пароля админа <b>{body.username}</b> с IP {ip}")
        raise HTTPException(401, "Неверный логин, пароль или код 2FA")
    for k in keys:
        security.login_limiter.reset(k)
    sid = secrets.token_urlsafe(32)
    t = int(time.time())
    db.ex("INSERT INTO sessions(id,admin_id,expires,ip,ua,created_at) VALUES(?,?,?,?,?,?)",
          (sid, adm["id"], t + config.SESSION_HOURS * 3600, ip, request.headers.get("user-agent", "")[:200], t))
    db.ex("UPDATE admins SET last_login=? WHERE id=?", (t, adm["id"]))
    db.ex("DELETE FROM sessions WHERE expires<?", (t,))
    db.audit(adm["username"], "login", "", "", ip)
    response.set_cookie(COOKIE, security.cookie_for(sid), httponly=True, secure=config.COOKIE_SECURE,
                        samesite="strict", path=config.COOKIE_PATH, max_age=config.SESSION_HOURS * 3600)
    return {"ok": True}


@api.post("/auth/logout")
async def logout(response: Response, a: dict = Depends(current_admin)):
    db.ex("DELETE FROM sessions WHERE id=?", (a["sid"],))
    response.delete_cookie(COOKIE, path=config.COOKIE_PATH)
    return {"ok": True}


@api.get("/auth/me")
async def me(a: dict = Depends(current_admin)):
    return {"username": a["username"], "role": a["role"], "totp": bool(a["totp_enabled"])}


class PwIn(BaseModel):
    old: str
    new: str


@api.post("/me/password")
async def change_pw(body: PwIn, a: dict = Depends(current_admin)):
    adm = db.one("SELECT * FROM admins WHERE id=?", (a["id"],))
    if not security.verify_password(body.old, adm["pw"]):
        raise HTTPException(400, "Старый пароль неверный")
    if err := security.password_ok(body.new):
        raise HTTPException(400, err)
    db.ex("UPDATE admins SET pw=? WHERE id=?", (security.hash_password(body.new), a["id"]))
    db.ex("DELETE FROM sessions WHERE admin_id=? AND id!=?", (a["id"], a["sid"]))
    (config.DATA_DIR / "FIRST_LOGIN.txt").unlink(missing_ok=True)
    act(a, "password_change")
    return {"ok": True}


@api.get("/me/2fa/setup")
async def totp_setup(a: dict = Depends(current_admin)):
    s = security.totp_new_secret()
    return {"secret": s, "uri": security.totp_uri(s, a["username"])}


class TotpIn(BaseModel):
    secret: str = ""
    code: str


@api.post("/me/2fa/enable")
async def totp_enable(body: TotpIn, a: dict = Depends(current_admin)):
    if not security.totp_verify(body.secret, body.code):
        raise HTTPException(400, "Код не подошёл — проверь время на телефоне")
    db.ex("UPDATE admins SET totp_secret=?, totp_enabled=1 WHERE id=?", (body.secret, a["id"]))
    act(a, "2fa_enable")
    return {"ok": True}


@api.post("/me/2fa/disable")
async def totp_disable(body: TotpIn, a: dict = Depends(current_admin)):
    adm = db.one("SELECT * FROM admins WHERE id=?", (a["id"],))
    if not adm["totp_enabled"] or not security.totp_verify(adm["totp_secret"], body.code):
        raise HTTPException(400, "Неверный код")
    db.ex("UPDATE admins SET totp_enabled=0, totp_secret=NULL WHERE id=?", (a["id"],))
    act(a, "2fa_disable")
    return {"ok": True}


# ======================================================================= обзор
def node_view(n: dict) -> dict:
    n = dict(n)
    n["inbound_tags"] = core.jload(n["inbound_tags"], [])
    n["sys"] = core.jload(n["sys"], {})
    n["alive"] = bool(n["online"]) and (n["last_seen"] or 0) > time.time() - 3 * core.sync_interval() - 10
    n["wl"] = bool(config.WL_NODE_TAG) and config.WL_NODE_TAG.lower() in (n["name"] or "").lower()
    n.pop("host_key", None)
    n["camo_custom"] = bool(n.pop("camo_html", None))
    return n


def _money(since: int) -> dict:
    rows = sdb.q("SELECT method, kind, currency, COUNT(*) c, SUM(amount) s FROM payments WHERE created_at>? "
                 "GROUP BY method, kind, currency", since)
    out = {"rub": 0, "stars": 0, "count": 0, "by": []}
    for r in rows:
        r = dict(r)
        out["count"] += r["c"]
        if r["method"] in ("balance", "admin"):
            pass                               # покупки с баланса и подарки — не новые деньги
        elif r["currency"] == "XTR":
            out["stars"] += r["s"] or 0
        elif r["currency"] == "RUB":
            out["rub"] += r["s"] or 0
        out["by"].append(r)
    return out


@api.get("/dashboard")
async def dashboard(_a=Depends(need("support"))):
    users = db.q("SELECT status,expire_at,traffic_limit,used_bytes,online_at,created_at FROM users")
    counts = {"ACTIVE": 0, "EXPIRED": 0, "LIMITED": 0, "DISABLED": 0}
    t = int(time.time())
    for u in users:
        counts[core.effective_status(u, t)] += 1
    days = db.q("SELECT day, SUM(bytes) b FROM traffic_daily GROUP BY day ORDER BY day DESC LIMIT 14")
    nodes = [node_view(n) for n in db.q("SELECT * FROM nodes ORDER BY sort, id")]
    kinds = {"app": 0, "router": 0, "other": 0}
    for d in db.q("SELECT platform,user_agent FROM devices WHERE last_seen>?", (t - 7 * 86400,)):
        kinds[core.device_kind(d)] += 1
    am, rm = releases.app_manifest("stable") or {}, releases.router_manifest("stable") or {}
    return {
        "users": {"total": len(users), **counts,
                  "online": sum(1 for u in users if (u["online_at"] or 0) > t - 2 * core.sync_interval() - 10),
                  "new24": sum(1 for u in users if (u["created_at"] or 0) > t - 86400)},
        "money": {"d1": _money(t - 86400), "d30": _money(t - 30 * 86400)},
        "balances": (sdb.one("SELECT COALESCE(SUM(balance),0) s FROM accounts") or {"s": 0})["s"],
        "devices": kinds,
        "nodes": nodes, "traffic": list(reversed(days)), "lastSync": core.state["last_sync"],
        "releases": {"app": {"version": am.get("versionName"), "code": am.get("versionCode")},
                     "router": {"build": rm.get("build"), "openwrt": rm.get("openwrt")}},
        "jobs": db.q("SELECT id,kind,target,status,created_at,admin FROM jobs ORDER BY created_at DESC LIMIT 8"),
    }


@api.post("/sync")
async def sync_now(a=Depends(need("admin"))):
    db.ex("UPDATE nodes SET config_hash=NULL")
    for _ in range(150):                      # дождаться текущего цикла синхронизации
        if not core.state["running"]:
            break
        await asyncio.sleep(0.2)
    await core.sync_all()
    act(a, "sync_force")
    return {"ok": True}


# ======================================================================= ноды
@api.get("/nodes")
async def nodes(_a=Depends(need("support"))):
    out = []
    for n in db.q("SELECT * FROM nodes ORDER BY sort, id"):
        v = node_view(n)
        v["traffic14"] = [r["bytes"] for r in db.q(
            "SELECT bytes FROM traffic_daily WHERE node_id=? ORDER BY day DESC LIMIT 14", (n["id"],))][::-1]
        out.append(v)
    return out


class NodeIn(BaseModel):
    name: str = Field(min_length=1, max_length=40)
    country: str = "XX"
    address: str
    host: str = ""
    agent_port: int = config.AGENT_PORT
    ssh_port: int = 22
    ssh_user: str = "root"
    profile_id: int | None = None
    inbound_tags: list[str] = []
    traffic_limit_gb: float = 0
    reset_day: int = 0
    sort: int = 100
    enabled: bool = True


def _node_fields(b: NodeIn) -> dict:
    return {"name": b.name, "country": (b.country or "XX").upper()[:2], "address": b.address.strip(),
            "host": (b.host or b.address).strip(), "agent_port": b.agent_port, "ssh_port": b.ssh_port,
            "ssh_user": b.ssh_user, "profile_id": b.profile_id, "inbound_tags": json.dumps(b.inbound_tags),
            "traffic_limit": int(b.traffic_limit_gb * GB), "reset_day": max(0, min(28, b.reset_day)),
            "sort": b.sort, "enabled": int(b.enabled)}


@api.post("/nodes")
async def add_node(b: NodeIn, a=Depends(need("admin"))):
    f = _node_fields(b)
    f.update(uuid=str(uuidlib.uuid4()), created_at=int(time.time()))
    db.ex(f"INSERT INTO nodes({','.join(f)}) VALUES({','.join('?' * len(f))})", tuple(f.values()))
    act(a, "node_add", b.name)
    return {"ok": True}


@api.put("/nodes/{nid}")
async def edit_node(nid: int, b: NodeIn, a=Depends(need("admin"))):
    f = _node_fields(b)
    old = db.one("SELECT address, camouflage FROM nodes WHERE id=?", (nid,))
    if old and old["camouflage"] and old["address"] != f["address"]:
        f.update(camouflage=0, camo_status="домен изменён — включите маскировку заново")  # сертификат был на старый домен
    db.ex(f"UPDATE nodes SET {','.join(k + '=?' for k in f)}, config_hash=NULL WHERE id=?", (*f.values(), nid))
    core.mark_dirty()
    act(a, "node_edit", b.name)
    return {"ok": True}


@api.delete("/nodes/{nid}")
async def del_node(nid: int, a=Depends(need("admin"))):
    db.ex("DELETE FROM nodes WHERE id=?", (nid,))
    act(a, "node_delete", nid)
    return {"ok": True}


class InstallIn(BaseModel):
    password: str = ""
    private_key: str = ""
    key_passphrase: str = ""
    new_ssh_port: int | None = None
    disable_password: bool = True
    icmp_off: bool = False
    open_ports: str = ""


@api.post("/nodes/{nid}/install")
async def install(nid: int, b: InstallIn, a=Depends(need("admin"))):
    n = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
    if not n:
        raise HTTPException(404)
    if not n["profile_id"]:
        raise HTTPException(400, "Сначала назначь ноде профиль")
    jid = installer.new_job("install", n["host"], a["username"])
    installer.spawn(installer.install_node(jid, nid, b.model_dump()))
    act(a, "node_install", n["name"])
    return {"job": jid}


class ActIn(BaseModel):
    action: str


@api.post("/nodes/{nid}/action")
async def node_action(nid: int, b: ActIn, a=Depends(need("admin"))):
    n = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
    if not n:
        raise HTTPException(404)
    if b.action == "xray-restart":
        try:
            await core.agent(n, "POST", "/restart")
        except Exception as e:  # noqa: BLE001
            raise HTTPException(502, f"Агент недоступен: {e}") from e
        act(a, "xray_restart", n["name"])
        return {"ok": True}
    if b.action == "toggle":
        db.ex("UPDATE nodes SET enabled=1-enabled WHERE id=?", (nid,))
        core.mark_dirty()
        act(a, "node_toggle", n["name"])
        return {"ok": True}
    if b.action not in installer.ACTIONS and b.action != "agent-update":
        raise HTTPException(400, "Неизвестное действие")
    jid = installer.new_job(b.action, n["host"], a["username"])
    installer.spawn(installer.node_action(jid, nid, b.action))
    act(a, f"node_{b.action}", n["name"])
    return {"job": jid}


class CamoIn(BaseModel):
    enabled: bool = True
    template: str = "cloud"
    html: str = Field("", max_length=200_000)
    email: str = ""


@api.get("/nodes/{nid}/camouflage")
async def camo_get(nid: int, _a=Depends(need("admin"))):
    n = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
    if not n:
        raise HTTPException(404)
    tpl = n["camo_template"] or "cloud"
    return {"enabled": bool(n["camouflage"]), "template": tpl, "html": n["camo_html"] or "",
            "status": n["camo_status"], "since": n["camo_since"], "domain": n["address"],
            "templates": camo.TEMPLATES, "domain_ok": camo.is_domain(n["address"]),
            "preview": camo.site_files(dict(n), tpl, n["camo_html"] or "")["index.html"].decode()}


@api.post("/nodes/{nid}/camouflage/preview")
async def camo_preview(nid: int, b: CamoIn, _a=Depends(need("admin"))):
    n = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
    if not n:
        raise HTTPException(404)
    return {"html": camo.site_files(dict(n), b.template, b.html)["index.html"].decode()}


@api.post("/nodes/{nid}/camouflage")
async def camo_set(nid: int, b: CamoIn, a=Depends(need("admin"))):
    n = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
    if not n:
        raise HTTPException(404)
    if b.template not in camo.TEMPLATES:
        raise HTTPException(400, "Неизвестный шаблон")
    if not b.enabled:
        db.ex("UPDATE nodes SET camouflage=0, camo_status='выключена', config_hash=NULL WHERE id=?", (nid,))
        core.mark_dirty()
        act(a, "node_camo_off", n["name"])
        return {"ok": True}
    if not camo.is_domain(n["address"]):
        raise HTTPException(400, "Адрес ноды — IP. Для маскировки нужен домен (A-запись на IP ноды): "
                                 "укажите его в поле «Адрес для клиентов».")
    if not n["installed"]:
        raise HTTPException(400, "Сначала установите ноду")
    db.ex("UPDATE nodes SET camo_template=?, camo_html=? WHERE id=?",
          (b.template, b.html if b.template == "custom" else None, nid))
    jid = installer.new_job("camouflage", n["address"], a["username"])
    installer.spawn(installer.camouflage(jid, nid, b.email))
    act(a, "node_camo_on", n["name"])
    return {"job": jid}


@api.get("/nodes/{nid}/xray-logs")
async def xray_logs(nid: int, _a=Depends(need("admin"))):
    n = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
    try:
        return await core.agent(n, "GET", "/logs")
    except Exception as e:  # noqa: BLE001
        raise HTTPException(502, f"Агент недоступен: {e}") from e


@api.get("/jobs/{jid}")
async def job(jid: str, _a=Depends(need("support"))):
    j = installer.job_view(jid)
    if not j:
        raise HTTPException(404)
    return j


@api.get("/sshkey")
async def sshkey(_a=Depends(need("admin"))):
    return {"pubkey": installer.panel_pubkey(), "panel_ip": config.PANEL_PUBLIC_IP}


# ======================================================================= клиенты
def _acc(uid: int) -> dict:
    r = sdb.one("SELECT login, balance, tariff, tg_id FROM accounts WHERE panel_id=?", uid)
    return dict(r) if r else {}


@api.get("/users")
async def users(q: str = "", page: int = 0, status: str = "", _a=Depends(need("support"))):
    size = 30
    if q.strip():
        qs = q.strip().rstrip("/").split("/")[-1]           # можно вставить целую ссылку подписки
        like = f"%{qs}%"
        rows = db.q("""SELECT * FROM users WHERE username LIKE ? OR uuid=? OR short_uuid=? OR vless_uuid=?
                       OR CAST(telegram_id AS TEXT)=? OR CAST(id AS TEXT)=? OR description LIKE ?
                       ORDER BY id DESC LIMIT 100""", (like, qs, qs, qs, qs, qs, like))
        items = [core.user_view(u) for u in rows]
        total = len(items)
    else:
        items = [core.user_view(u) for u in db.q("SELECT * FROM users ORDER BY id DESC")]
        if status:
            items = [u for u in items if u["status"] == status]
        total = len(items)
        items = items[page * size:(page + 1) * size]
    for u in items:
        u["balance"] = _acc(u["id"]).get("balance", 0)
        u["devices"] = db.one("SELECT COUNT(*) c FROM devices WHERE user_id=?", (u["id"],))["c"]
    return {"users": items, "total": total, "size": size}


class UserIn(BaseModel):
    username: str = Field(min_length=2, max_length=48, pattern=r"^[A-Za-z0-9_.@-]+$")
    days: int = 30
    traffic_gb: float = 0
    telegram_id: int | None = None
    description: str | None = None
    reset_strategy: str = "NO_RESET"
    device_limit: int | None = None


@api.post("/users")
async def add_user(b: UserIn, a=Depends(need("support"))):
    if db.one("SELECT id FROM users WHERE username=?", (b.username,)):
        raise HTTPException(400, "Такой username уже есть")
    u = core.create_user(b.username, days=b.days, traffic_gb=b.traffic_gb, telegram_id=b.telegram_id,
                         description=b.description, reset_strategy=b.reset_strategy, device_limit=b.device_limit)
    from .. import service
    service.account(_rw(u), b.telegram_id)                  # логин и пароль личного кабинета
    act(a, "user_add", b.username)
    return core.user_view(u)


def _rw(u: dict) -> dict:
    from .. import remna
    return remna.to_rw(u)


@api.get("/users/{uid}")
async def user(uid: int, _a=Depends(need("support"))):
    u = db.one("SELECT * FROM users WHERE id=?", (uid,))
    if not u:
        raise HTTPException(404)
    from .. import service
    v = core.user_view(u)
    acc = service.account(_rw(u))
    v["links"] = {"json": v["subscriptionUrl"] + "/json", "router": v["subscriptionUrl"] + "/router",
                  "import": f"{sc.APP_URL}/import/{u['short_uuid']}"}
    v["account"] = {"login": acc["login"], "password": service.password(acc), "balance": acc["balance"],
                    "tariff": service.tariff_title(acc, _rw(u))}
    v["devicesList"] = [{**d, "kind": core.device_kind(d)} for d in core.devices(uid)]
    v["payments"] = [dict(r) for r in sdb.q("SELECT method,kind,plan,amount,currency,created_at FROM payments "
                                            "WHERE panel_id=? ORDER BY id DESC LIMIT 20", uid)]
    return v


class UserEdit(BaseModel):
    username: str | None = None
    telegram_id: int | None = None
    description: str | None = None
    expire_at: str | None = None
    traffic_gb: float | None = None
    reset_strategy: str | None = None
    device_limit: int | None = None


@api.patch("/users/{uid}")
async def edit_user(uid: int, b: UserEdit, a=Depends(need("admin"))):
    f = {}
    if b.username:
        f["username"] = b.username
    if b.telegram_id is not None:
        f["telegram_id"] = b.telegram_id or None
    if b.description is not None:
        f["description"] = b.description
    if b.expire_at:
        f["expire_at"] = core.parse_ts(b.expire_at if "T" in b.expire_at else b.expire_at + "T23:59:59+03:00")
        f["notified"] = "{}"
    if b.traffic_gb is not None:
        f["traffic_limit"] = int(b.traffic_gb * GB)
    if b.reset_strategy in ("NO_RESET", "MONTH"):
        f["reset_strategy"] = b.reset_strategy
    if b.device_limit is not None:
        f["device_limit"] = max(0, b.device_limit)
    core.update_user(uid, **f)
    act(a, "user_edit", uid, json.dumps(b.model_dump(exclude_none=True)))
    return {"ok": True}


class UserAct(BaseModel):
    action: str
    days: int = 0
    rub: int = 0
    hwid: str = ""


@api.post("/users/{uid}/action")
async def user_action(uid: int, b: UserAct, a=Depends(need("support"))):
    if not db.one("SELECT id FROM users WHERE id=?", (uid,)):
        raise HTTPException(404)
    from .. import service
    if b.action == "extend":
        if not 0 < b.days <= 3650:
            raise HTTPException(400, "Дни: 1–3650")
        core.extend_user(uid, b.days)
    elif b.action == "reset-traffic":
        core.reset_traffic(uid)
    elif b.action == "enable":
        core.update_user(uid, status="ACTIVE")
    elif b.action == "device-delete":
        core.delete_device(uid, b.hwid)
    elif b.action in ("disable", "revoke", "delete", "balance"):
        if ROLES[a["role"]] < 2:
            raise HTTPException(403)
        if b.action == "disable":
            core.update_user(uid, status="DISABLED")
        elif b.action == "revoke":
            core.revoke_user(uid)
        elif b.action == "balance":
            if not -100000 < b.rub < 100000 or not b.rub:
                raise HTTPException(400, "Сумма в рублях")
            service.account(_rw(db.one("SELECT * FROM users WHERE id=?", (uid,))))
            await service.topup(uid, b.rub, "admin", f"panel:{a['username']}:{secrets.token_hex(4)}")
        else:
            core.delete_user(uid)
    else:
        raise HTTPException(400, "Неизвестное действие")
    act(a, f"user_{b.action}", uid, str(b.days or b.rub or b.hwid or ""))
    return {"ok": True}


# ======================================================================= оплаты
@api.get("/payments")
async def payments(_a=Depends(need("admin"))):
    rows = [dict(r) for r in sdb.q("""SELECT p.*, a.login, a.tg_id FROM payments p
                                      LEFT JOIN accounts a ON a.panel_id=p.panel_id ORDER BY p.id DESC LIMIT 200""")]
    names = {r["id"]: r["username"] for r in db.q("SELECT id, username FROM users")}
    for r in rows:
        r["username"] = names.get(r["panel_id"])
    t = int(time.time())
    return {"items": rows, "d1": _money(t - 86400), "d7": _money(t - 7 * 86400), "d30": _money(t - 30 * 86400),
            "plans": sc.PLANS, "balances": (sdb.one("SELECT COALESCE(SUM(balance),0) s FROM accounts") or {"s": 0})["s"]}


# ======================================================================= сервис обновлений (без GitHub)
def _device_stats() -> dict:
    t = int(time.time())
    routers, apps = {}, {}
    for d in db.q("SELECT platform, os_version, model, user_agent FROM devices WHERE last_seen>?", (t - 30 * 86400,)):
        k = core.device_kind(d)
        if k == "router":
            build = (d["os_version"] or "?").rsplit(".", 1)[-1]
            routers[build] = routers.get(build, 0) + 1
        elif k == "app":
            apps[d["os_version"] or "?"] = apps.get(d["os_version"] or "?", 0) + 1
    return {"routerBuilds": sorted(routers.items(), key=lambda x: x[0], reverse=True),
            "androidVersions": sorted(apps.items(), key=lambda x: -x[1])}


@api.get("/updates")
async def updates(_a=Depends(need("support"))):
    st = releases.state()
    return {"app": {**st["app"], "versions": releases.app_versions()},
            "router": {**st["router"], "builds": releases.router_builds()},
            "xray": {"current": st["xray"], "versions": [
                {"version": v, "arches": [a for a in releases.XRAY_ARCHES if releases.xray_zip(a, v)]}
                for v in releases.xray_versions()]},
            "server": releases.server_status(),
            "publish": {"token": bool(config.RELEASE_TOKEN), "url": f"{sc.API_URL}/v1/releases"},
            "urls": {"app": sc.APP_URL, "router": sc.ROUTER_URL},
            **_device_stats()}


async def _save_upload(up: UploadFile, folder: Path) -> Path:
    name = Path(up.filename or "file").name
    if not releases.SAFE.match(name):
        raise HTTPException(400, f"Недопустимое имя файла: {name}")
    dst = folder / name
    with open(dst, "wb") as f:
        while chunk := await up.read(1 << 20):
            f.write(chunk)
    return dst


async def _publish_app(file: UploadFile, version_name: str, version_code: int, changelog: str, channel: str,
                       mandatory: bool, who: str) -> dict:
    with tempfile.TemporaryDirectory() as tmp:
        src = await _save_upload(file, Path(tmp))
        try:
            m = await asyncio.to_thread(releases.publish_app, src, version_name, version_code, changelog, channel, mandatory)
        except releases.ReleaseError as e:
            raise HTTPException(400, str(e)) from e
    db.audit(who, "release_app", m["versionName"], channel)
    return m


async def _publish_router(manifest: UploadFile, files: list[UploadFile], channel: str, who: str) -> dict:
    with tempfile.TemporaryDirectory() as tmp:
        try:
            man = json.loads(await manifest.read())
        except ValueError as e:
            raise HTTPException(400, "router.json — не JSON") from e
        saved = {}
        for f in files:
            p = await _save_upload(f, Path(tmp))
            saved[p.name] = p
        try:
            m = await asyncio.to_thread(releases.publish_router, man, saved, channel)
        except releases.ReleaseError as e:
            raise HTTPException(400, str(e)) from e
    db.audit(who, "release_router", str(m["build"]), channel)
    return m


@api.post("/updates/app")
async def up_app(file: UploadFile = File(...), version_name: str = Form(...), version_code: int = Form(...),
                 changelog: str = Form(""), channel: str = Form("beta"), mandatory: bool = Form(False),
                 a=Depends(need("admin"))):
    return await _publish_app(file, version_name, version_code, changelog, channel, mandatory, a["username"])


@api.post("/updates/router")
async def up_router(manifest: UploadFile = File(...), files: list[UploadFile] = File(...), channel: str = Form("beta"),
                    a=Depends(need("admin"))):
    return await _publish_router(manifest, files, channel, a["username"])


class PromoteIn(BaseModel):
    kind: str
    version: int


@api.post("/updates/promote")
async def up_promote(b: PromoteIn, a=Depends(need("admin"))):
    try:
        releases.promote(b.kind, b.version)
    except releases.ReleaseError as e:
        raise HTTPException(400, str(e)) from e
    act(a, "release_promote", f"{b.kind} {b.version}")
    return {"ok": True}


class XrayIn(BaseModel):
    version: str = "latest"


@api.post("/updates/xray/fetch")
async def up_xray_fetch(b: XrayIn, a=Depends(need("admin"))):
    jid = installer.new_job("xray-fetch", b.version, a["username"])

    async def run():
        ok = False
        try:
            installer.jlog(jid, f"Скачиваю Xray {b.version} на VDS (64 и arm64)…")
            res = await asyncio.to_thread(releases.fetch_xray, b.version)
            installer.jlog(jid, f"✔ Готово: {res[0]['version']}. Ноды получат его от панели («Обновить Xray»).")
            ok = True
        except Exception as e:  # noqa: BLE001
            installer.jlog(jid, f"✖ {e}")
        finally:
            installer.finish(jid, ok)

    installer.spawn(run())
    act(a, "xray_fetch", b.version)
    return {"job": jid}


@api.post("/updates/xray/upload")
async def up_xray_upload(file: UploadFile = File(...), version: str = Form(...), arch: str = Form("64"),
                         a=Depends(need("admin"))):
    with tempfile.TemporaryDirectory() as tmp:
        src = await _save_upload(file, Path(tmp))
        try:
            r = await asyncio.to_thread(releases.xray_store, version, arch, src)
        except (releases.ReleaseError, zipfile.BadZipFile) as e:
            raise HTTPException(400, str(e)) from e
    act(a, "xray_upload", f"{version} {arch}")
    return r


@api.post("/updates/xray/current")
async def up_xray_current(b: XrayIn, a=Depends(need("admin"))):
    try:
        releases.xray_set_current(b.version)
    except releases.ReleaseError as e:
        raise HTTPException(400, str(e)) from e
    act(a, "xray_current", b.version)
    return {"ok": True}


class ServerUpd(BaseModel):
    action: str
    commit: str = ""


@api.post("/updates/server")
async def up_server(b: ServerUpd, a=Depends(need("owner"))):
    try:
        releases.request_server_update(b.action, b.commit)
    except releases.ReleaseError as e:
        raise HTTPException(400, str(e)) from e
    act(a, f"server_{b.action}", b.commit)
    return {"ok": True}


# --- публикация скриптом по ключу RELEASE_TOKEN: https://api.layersync.online/v1/releases/…
#     (scripts/publish_app.sh / publish_router.sh / publish.ps1, сборка APK на VDS, CI)
def release_token(request: Request):
    tok = request.headers.get("authorization", "").removeprefix("Bearer ").strip()
    if not config.RELEASE_TOKEN or not secrets.compare_digest(tok, config.RELEASE_TOKEN):
        raise HTTPException(404)


@app.post("/v1/releases/app", dependencies=[Depends(release_token)])
async def rapi_app(file: UploadFile = File(...), version_name: str = Form(...), version_code: int = Form(...),
                   changelog: str = Form(""), channel: str = Form("beta"), mandatory: bool = Form(False)):
    return await _publish_app(file, version_name, version_code, changelog, channel, mandatory, "release-api")


@app.post("/v1/releases/github")
async def github_hook(request: Request):
    """Вебхук GitHub: push в ветку автообновления → сервер обновляется сразу, не дожидаясь проверки."""
    import hashlib
    import hmac
    import os
    secret = os.environ.get("GITHUB_WEBHOOK_SECRET", "")
    body = await request.body()
    sig = request.headers.get("x-hub-signature-256", "")
    if not secret or not hmac.compare_digest(sig, "sha256=" + hmac.new(secret.encode(), body, hashlib.sha256).hexdigest()):
        raise HTTPException(404)
    event = request.headers.get("x-github-event", "")
    if event == "ping":
        return {"ok": True, "pong": True}
    branch = os.environ.get("UPDATE_BRANCH", "platform")
    try:
        ref = json.loads(body or b"{}").get("ref", "")
    except ValueError:
        ref = ""
    if event == "push" and ref == f"refs/heads/{branch}":
        releases.request_server_update("now")
        return {"ok": True, "update": "started"}
    return {"ok": True, "update": "skipped", "ref": ref}


@app.get("/v1/releases/xray/{arch}", dependencies=[Depends(release_token)])
async def rapi_xray(arch: str):
    """Ядро Xray с VDS для сборки прошивки (openwrt/wbr3000uax/build.sh) — то же, что получают ноды."""
    z = releases.xray_zip(arch)
    if not z:
        raise HTTPException(404, "на VDS нет Xray для этой архитектуры («Релизы» → «Ядро Xray»)")
    return FileResponse(z, filename=z.name, headers={"X-Xray-Version": releases.state()["xray"] or ""})


@app.post("/v1/releases/router", dependencies=[Depends(release_token)])
async def rapi_router(manifest: UploadFile = File(...), files: list[UploadFile] = File(...), channel: str = Form("beta")):
    return await _publish_router(manifest, files, channel, "release-api")


# ======================================================================= уведомления и объявление
@api.get("/notices")
async def notices(_a=Depends(need("admin"))):
    return {"items": [dict(r) for r in sdb.q("SELECT * FROM notices ORDER BY id DESC LIMIT 50")],
            "announce": core.announce()}


class NoticeIn(BaseModel):
    title: str = Field(min_length=1, max_length=120)
    body: str = Field(default="", max_length=2000)
    level: str = "info"


@api.post("/notices")
async def add_notice(b: NoticeIn, a=Depends(need("admin"))):
    sdb.ex("INSERT INTO notices(title,body,level,created_at) VALUES(?,?,?,?)",
           b.title, b.body, b.level if b.level in ("info", "warn", "ok", "update") else "info", sdb.now())
    act(a, "notice_add", b.title)
    return {"ok": True}


class AnnounceIn(BaseModel):
    text: str = Field(default="", max_length=500)


@api.post("/announce")
async def set_announce(b: AnnounceIn, a=Depends(need("admin"))):
    db.set_setting("announce", b.text.strip())
    act(a, "announce", b.text[:80])
    return {"ok": True}


# ======================================================================= профили
@api.get("/profiles")
async def profiles(_a=Depends(need("support"))):
    out = []
    for p in db.q("SELECT * FROM profiles ORDER BY id"):
        cfg = core.jload(p["config"], {})
        out.append({"id": p["id"], "name": p["name"], "updated_at": p["updated_at"],
                    "nodes": db.one("SELECT COUNT(*) c FROM nodes WHERE profile_id=?", (p["id"],))["c"],
                    "inbounds": [{"tag": i.get("tag"), "port": i.get("port"), "protocol": i.get("protocol"),
                                  "network": (i.get("streamSettings") or {}).get("network", "tcp"),
                                  "security": (i.get("streamSettings") or {}).get("security", "none")}
                                 for i in cfg.get("inbounds", [])]})
    return out


@api.get("/profiles/{pid}")
async def profile(pid: int, _a=Depends(need("admin"))):
    p = db.one("SELECT * FROM profiles WHERE id=?", (pid,))
    if not p:
        raise HTTPException(404)
    return {"id": p["id"], "name": p["name"], "config": core.jload(p["config"], {})}


@api.get("/templates")
async def templates(_a=Depends(need("support"))):
    return {"templates": tl.TEMPLATES, "defaults": tl.TEMPLATE_PARAMS, "sni": tl.SNI_SUGGESTIONS,
            "clientDefaults": {**tl.CLIENT_DEFAULTS, **(db.get_setting("client_opts", {}) or {})}}


class BuildIn(BaseModel):
    template: str
    params: dict = {}


@api.post("/templates/build")
async def build(b: BuildIn, _a=Depends(need("admin"))):
    try:
        cfg = tl.node_profile(b.template, b.params)
    except ValueError as e:
        raise HTTPException(400, str(e)) from e
    return {"config": cfg,
            "publicKey": tl.reality_public(cfg["inbounds"][0]["streamSettings"]["realitySettings"]["privateKey"])}


class ProfileIn(BaseModel):
    name: str = Field(min_length=1, max_length=60)
    config: dict


def _check_profile(cfg: dict):
    if not isinstance(cfg.get("inbounds"), list) or not cfg["inbounds"]:
        raise HTTPException(400, "В профиле нет inbounds")
    tags = [i.get("tag") for i in cfg["inbounds"]]
    if None in tags or len(set(tags)) != len(tags):
        raise HTTPException(400, "У каждого inbound должен быть уникальный tag")


@api.post("/profiles")
async def add_profile(b: ProfileIn, a=Depends(need("admin"))):
    _check_profile(b.config)
    t = int(time.time())
    pid = db.ex("INSERT INTO profiles(uuid,name,config,created_at,updated_at) VALUES(?,?,?,?,?)",
                (str(uuidlib.uuid4()), b.name, json.dumps(b.config), t, t))
    act(a, "profile_add", b.name)
    return {"id": pid}


@api.put("/profiles/{pid}")
async def edit_profile(pid: int, b: ProfileIn, a=Depends(need("admin"))):
    _check_profile(b.config)
    db.ex("UPDATE profiles SET name=?, config=?, updated_at=? WHERE id=?",
          (b.name, json.dumps(b.config), int(time.time()), pid))
    core.mark_dirty()
    act(a, "profile_edit", b.name)
    return {"ok": True}


@api.delete("/profiles/{pid}")
async def del_profile(pid: int, a=Depends(need("admin"))):
    if db.one("SELECT id FROM nodes WHERE profile_id=?", (pid,)):
        raise HTTPException(400, "Профиль используется нодами")
    db.ex("DELETE FROM profiles WHERE id=?", (pid,))
    act(a, "profile_delete", pid)
    return {"ok": True}


# ======================================================================= конфиги роутера и мобильной сети
class ClientIn(BaseModel):
    user: str
    mode: str = "router"
    opts: dict = {}


@api.post("/clients/build")
async def client_build(b: ClientIn, a=Depends(need("support"))):
    u = core.get_user(b.user.strip().rstrip("/").split("/")[-1])
    if not u:
        raise HTTPException(404, "Клиент не найден")
    pairs = core.client_nodes_endpoints()
    if not pairs:
        raise HTTPException(400, "Нет включённых нод с Reality-профилем")
    cfg = tl.client_config(pairs, u["vless_uuid"], "router" if b.mode == "router" else "mobile", b.opts)
    v = core.user_view(u)
    act(a, "client_build", u["username"], b.mode)
    return {"user": v, "config": cfg, "links": core.sub_links(u), "subUrl": v["subscriptionUrl"],
            "autoLink": v["subscriptionUrl"] + ("/router" if b.mode == "router" else "/json")}


# ======================================================================= переезд с Remnawave
class ImportIn(BaseModel):
    url: str
    token: str
    extra: str = ""
    users: bool = True
    nodes: bool = True
    devices: bool = True


@api.get("/import/state")
async def import_state(_a=Depends(need("owner"))):
    return {"ready": core.service_ready(), "users": db.one("SELECT COUNT(*) c FROM users")["c"]}


@api.post("/import/start-fresh")
async def start_fresh(a=Depends(need("owner"))):
    """Запуск без переезда (новая установка): бот начинает принимать клиентов."""
    db.set_setting("service_ready", True)
    act(a, "service_ready")
    return {"ok": True}


@api.post("/import/remnawave")
async def import_rw(b: ImportIn, a=Depends(need("owner"))):
    jid = installer.new_job("import", b.url, a["username"])
    installer.spawn(importer.run_import(jid, b.url, b.token, b.extra, b.users, b.nodes, b.devices))
    act(a, "import_remnawave", b.url)
    return {"job": jid}


# ======================================================================= настройки (меняются без перезапуска)
NODE_DEFAULTS = {"agent_port": config.AGENT_PORT, "ssh_port": 22, "ssh_user": "root", "open_ports": "",
                 "disable_password": True, "icmp_off": False}


@api.get("/settings")
async def get_settings(_a=Depends(need("admin"))):
    return {
        "service": {"trial_days": sc.TRIAL_DAYS, "device_limit": sc.DEVICE_LIMIT, "sync_interval": core.sync_interval(),
                    "sub_update_hours": int(db.get_setting("sub_update_hours", config.SUB_UPDATE_HOURS))},
        "client_opts": {**tl.CLIENT_DEFAULTS, **(db.get_setting("client_opts", {}) or {})},
        "node_defaults": {**NODE_DEFAULTS, **(db.get_setting("node_defaults", {}) or {})},
        "alerts_enabled": db.get_setting("alerts_enabled", True),
        "reminders_enabled": db.get_setting("reminders_enabled", True),
        "plans": json.loads(sc.plans_file().read_text(encoding="utf-8")),
        "plansFile": str(sc.plans_file()),
        "domains": {"panel": config.PANEL_URL, "site": sc.SITE_URL, "api": sc.API_URL, "sub": config.SUB_BASE_URL,
                    "app": sc.APP_URL, "router": sc.ROUTER_URL},
        "env": {"panel_ip": config.PANEL_PUBLIC_IP, "admins_tg": ", ".join(map(str, sc.ADMIN_IDS)),
                "ip_allowlist": config.ADMIN_IP_ALLOWLIST, "yoomoney": bool(sc.YOOMONEY_WALLET),
                "release_token": bool(config.RELEASE_TOKEN)},
    }


class ServiceIn(BaseModel):
    trial_days: int = Field(ge=0, le=60)
    device_limit: int = Field(ge=0, le=50)
    sync_interval: int = Field(ge=5, le=600)
    sub_update_hours: int = Field(ge=1, le=24)


class SettingsIn(BaseModel):
    service: ServiceIn | None = None
    client_opts: dict | None = None
    node_defaults: dict | None = None
    alerts_enabled: bool | None = None
    reminders_enabled: bool | None = None


@api.post("/settings")
async def save_settings(b: SettingsIn, a=Depends(need("admin"))):
    if b.service:
        for k, v in b.service.model_dump().items():
            db.set_setting(k, v)
    if b.client_opts is not None:
        db.set_setting("client_opts", {k: bool(b.client_opts.get(k)) for k in tl.CLIENT_DEFAULTS if k in b.client_opts})
    if b.node_defaults is not None:
        nd = {k: b.node_defaults[k] for k in NODE_DEFAULTS if k in b.node_defaults}
        db.set_setting("node_defaults", nd)
    for k in ("alerts_enabled", "reminders_enabled"):
        if getattr(b, k) is not None:
            db.set_setting(k, getattr(b, k))
    core.mark_dirty()
    act(a, "settings_save", "", json.dumps(b.model_dump(exclude_none=True))[:500])
    return {"ok": True}


class PlansIn(BaseModel):
    plans: list[dict]


@api.post("/settings/plans")
async def save_plans(b: PlansIn, a=Depends(need("owner"))):
    """Тарифы (ранги): code, title, days, stars, rub — бот, Mini App, кабинет и приложение подхватят сразу."""
    seen = set()
    clean = []
    for p in b.plans:
        try:
            item = {"code": str(p["code"]).strip(), "title": str(p["title"]).strip(), "days": int(p["days"]),
                    "stars": int(p["stars"]), "rub": int(p.get("rub") or 0)}
        except (KeyError, TypeError, ValueError) as e:
            raise HTTPException(400, "У каждого тарифа: code, title, days, stars, rub") from e
        if not item["code"] or item["code"] in seen or item["days"] < 1 or item["stars"] < 1:
            raise HTTPException(400, f"Тариф «{item['code']}»: уникальный code, дней ≥ 1, звёзд ≥ 1")
        seen.add(item["code"])
        clean.append(item)
    if not clean:
        raise HTTPException(400, "Нужен хотя бы один тариф")
    sc.compute_plans(clean)                       # проверка, что считается
    f = sc.DATA_DIR / "plans.json"
    tmp = f.with_suffix(".tmp")
    tmp.write_text(json.dumps(clean, ensure_ascii=False, indent=1), encoding="utf-8")
    tmp.replace(f)
    act(a, "plans_save", "", ", ".join(p["code"] for p in clean))
    return {"ok": True}


@api.post("/settings/test-alert")
async def test_alert(a=Depends(need("admin"))):
    return {"ok": await telegram.alert(f"Тестовое уведомление от {a['username']}")}


# ======================================================================= массовые действия с нодами
class BulkIn(BaseModel):
    action: str


@api.post("/nodes/bulk")
async def nodes_bulk(b: BulkIn, a=Depends(need("admin"))):
    """Одно действие на всех установленных нодах: обновить Xray, обновить агент, перезапустить Xray, состояние."""
    if b.action not in ("xray-update", "agent-update", "restart", "status"):
        raise HTTPException(400, "Действие: xray-update / agent-update / restart / status")
    jobs = []
    for n in db.q("SELECT id, name, host FROM nodes WHERE installed=1"):
        jid = installer.new_job(b.action, n["host"], a["username"])
        installer.spawn(installer.node_action(jid, n["id"], b.action))
        jobs.append({"job": jid, "node": n["name"]})
    act(a, f"nodes_bulk_{b.action}", "", str(len(jobs)))
    return {"jobs": jobs}


# ======================================================================= сервер VDS
def _vds_info() -> dict:
    import os as _os
    info = {}
    try:
        info["uptime"] = int(float(open("/proc/uptime").read().split()[0]))
        info["load"] = list(_os.getloadavg())
        info["cpus"] = _os.cpu_count()
        mem = {}
        for line in open("/proc/meminfo"):
            k, v = line.split(":", 1)
            mem[k] = int(v.split()[0]) * 1024
        info["memTotal"], info["memAvailable"] = mem.get("MemTotal", 0), mem.get("MemAvailable", 0)
        st = _os.statvfs(str(sc.DATA_DIR))
        info["diskTotal"], info["diskFree"] = st.f_blocks * st.f_frsize, st.f_bavail * st.f_frsize
    except OSError:
        pass
    total = 0
    for p in sc.DATA_DIR.rglob("*"):
        try:
            total += p.stat().st_size if p.is_file() else 0
        except OSError:
            pass
    info["dataBytes"] = total
    info["dbBytes"] = (sc.DATA_DIR / "blackdemon.db").stat().st_size if (sc.DATA_DIR / "blackdemon.db").exists() else 0
    return info


@api.get("/vds")
async def vds(_a=Depends(need("admin"))):
    return {"system": await asyncio.to_thread(_vds_info), "server": releases.server_status(),
            "backups": backups.list_backups(), "auto_backup": db.get_setting("auto_backup", True)}


class VdsAct(BaseModel):
    action: str
    target: str = ""


@api.post("/vds/action")
async def vds_action(b: VdsAct, a=Depends(need("owner"))):
    """Команды автообновлению (контейнер updater): обновить, откатить, перезапустить службу, очистить Docker."""
    try:
        if b.action in ("now", "rollback"):
            releases.request_server_update(b.action, b.target)
        elif b.action == "restart" and b.target in ("web", "bot", "mtproxy", "caddy"):
            releases.request_server_update("restart", b.target)
        elif b.action == "prune":
            releases.request_server_update("prune")
        else:
            raise HTTPException(400, "Неизвестное действие")
    except releases.ReleaseError as e:
        raise HTTPException(400, str(e)) from e
    act(a, f"vds_{b.action}", b.target)
    return {"ok": True}


@api.post("/vds/backup")
async def vds_backup(a=Depends(need("owner"))):
    name = await asyncio.to_thread(backups.create, "manual")
    act(a, "backup_create", name)
    return {"name": name}


@api.get("/vds/backup/{name}")
async def vds_backup_get(name: str, _a=Depends(need("owner"))):
    f = backups.path(name)
    if not f:
        raise HTTPException(404)
    return FileResponse(f, filename=f.name, media_type="application/gzip")


@api.delete("/vds/backup/{name}")
async def vds_backup_del(name: str, a=Depends(need("owner"))):
    f = backups.path(name)
    if f:
        f.unlink()
    act(a, "backup_delete", name)
    return {"ok": True}


class AutoBackupIn(BaseModel):
    enabled: bool


@api.post("/vds/auto-backup")
async def vds_auto_backup(b: AutoBackupIn, a=Depends(need("owner"))):
    db.set_setting("auto_backup", b.enabled)
    act(a, "backup_auto", str(b.enabled))
    return {"ok": True}


# ======================================================================= админы и журнал
@api.get("/admins")
async def admins(_a=Depends(need("owner"))):
    return db.q("SELECT id,username,role,totp_enabled,created_at,last_login FROM admins ORDER BY id")


class AdminIn(BaseModel):
    username: str = Field(min_length=3, max_length=32, pattern=r"^[A-Za-z0-9_.-]+$")
    password: str
    role: str = "admin"


@api.post("/admins")
async def add_admin(b: AdminIn, a=Depends(need("owner"))):
    if b.role not in ROLES:
        raise HTTPException(400, "Роль: support / admin / owner")
    if err := security.password_ok(b.password):
        raise HTTPException(400, err)
    if db.one("SELECT id FROM admins WHERE username=?", (b.username,)):
        raise HTTPException(400, "Такой логин уже есть")
    db.ex("INSERT INTO admins(username,pw,role,created_at) VALUES(?,?,?,?)",
          (b.username, security.hash_password(b.password), b.role, int(time.time())))
    act(a, "admin_add", b.username, b.role)
    return {"ok": True}


@api.delete("/admins/{aid}")
async def del_admin(aid: int, a=Depends(need("owner"))):
    if aid == a["id"]:
        raise HTTPException(400, "Нельзя удалить себя")
    db.ex("DELETE FROM admins WHERE id=?", (aid,))
    act(a, "admin_delete", aid)
    return {"ok": True}


@api.post("/admins/{aid}/kick")
async def kick_admin(aid: int, a=Depends(need("owner"))):
    db.ex("DELETE FROM sessions WHERE admin_id=?", (aid,))
    act(a, "admin_kick", aid)
    return {"ok": True}


@api.get("/audit")
async def audit(_a=Depends(need("admin"))):
    return db.q("SELECT * FROM audit ORDER BY id DESC LIMIT 300")


@api.get("/sessions")
async def sessions(a=Depends(need("support"))):
    return db.q("SELECT id,ip,ua,created_at,expires FROM sessions WHERE admin_id=? ORDER BY created_at DESC", (a["id"],))


app.include_router(api)


if config.PANEL_PATH:
    @app.get(config.PANEL_PATH)
    async def panel_redirect(request: Request):
        if not ip_allowed(client_ip(request)):
            raise HTTPException(404)
        return RedirectResponse(config.PANEL_PATH + "/", status_code=302)


@app.get(config.PANEL_PATH + "/")
async def panel_index(request: Request):
    if not ip_allowed(client_ip(request)) or not _is_panel(request.scope):
        raise HTTPException(404)
    return FileResponse(config.WEB_DIR / "index.html")


app.mount(config.PANEL_PATH + "/static", StaticFiles(directory=config.WEB_DIR), name="pstatic")
app.mount("/sub/_assets", StaticFiles(directory=config.WEB_DIR / "sub"), name="subassets")
app.include_router(sub.router)


def _host(scope) -> str:
    for k, v in scope.get("headers") or []:
        if k == b"host":
            return v.decode("latin-1").split(":")[0].lower()
    return ""


def _is_panel(scope) -> bool:
    """Запрос к самой панели: её домен (srv-data-sync.pro) или — без своего домена — секретный путь на сайте."""
    path = scope.get("path", "")
    if config.PANEL_HOST:
        return _host(scope) == config.PANEL_HOST and (
            not config.PANEL_PATH or path == config.PANEL_PATH or path.startswith(config.PANEL_PATH + "/"))
    return path == config.PANEL_PATH or path.startswith(config.PANEL_PATH + "/")


def handles(scope) -> bool:
    """Что обслуживает этот модуль: панель на её домене, подписки /sub/…, публикация релизов на api.layersync.online."""
    path = scope.get("path", "")
    if path.startswith("/sub/"):
        return True
    if path.startswith("/v1/releases/"):
        return _host(scope) in (sc.API_URL.split("//")[-1], config.PANEL_HOST)
    if config.PANEL_HOST and _host(scope) == config.PANEL_HOST:
        return True                      # весь домен панели — только панель (остальное — пустой 404)
    return _is_panel(scope)
