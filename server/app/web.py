"""
Веб-сервис для трёх доменов (по заголовку Host):
  • api.layersync.online  — API приложения (/v1/...), приём оплаты ЮMoney, ссылки оплаты;
  • blackdemon.online     — сайт и личный кабинет (/cabinet);
  • app.blackdemon.online — скачать приложение, манифест обновлений, зеркало APK, /import/<id>.
"""
import asyncio
import hashlib
import json
import logging
import secrets
import zlib
from pathlib import Path

from itsdangerous import BadSignature, URLSafeTimedSerializer
from jinja2 import Environment, FileSystemLoader, select_autoescape
from starlette.applications import Starlette
from starlette.requests import Request
from starlette.responses import FileResponse, HTMLResponse, JSONResponse, PlainTextResponse, RedirectResponse, Response
from starlette.routing import Mount, Route
from starlette.staticfiles import StaticFiles

from . import support, config, db, links, miniapp, remna, routerfw, service
from .http import request as http_request

log = logging.getLogger("blackdemon.web")
HERE = Path(__file__).parent
jinja = Environment(loader=FileSystemLoader(HERE / "templates"), autoescape=select_autoescape(["html"]))
signer = URLSafeTimedSerializer(config.SECRET_KEY, salt="cabinet")
APK_DIR = config.DATA_DIR / "apk"


def render(name: str, http_status: int = 200, **ctx) -> HTMLResponse:
    base = {"site": config.SITE_URL, "api": config.API_URL, "app": config.APP_URL, "bot": config.miniapp_link(),
            "bot_ranks": config.miniapp_link("ranks"),
            "support": config.SUPPORT_URL, "latest": latest_manifest(),
            "community": links.short("chat"), "news": links.short("news"), "folder": links.short("all"),
            "topics": {k: links.short(k) for k in links.TOPICS}}
    return HTMLResponse(jinja.get_template(name).render(**base, **ctx), status_code=http_status)


def host(req: Request) -> str:
    return (req.headers.get("host") or "").split(":")[0].lower()


def is_api(req: Request) -> bool:
    return host(req).startswith("api.")


def is_app(req: Request) -> bool:
    return host(req).startswith("app.")


# ══════════════════════ API приложения ══════════════════════

def crc(s: str) -> int:
    return zlib.crc32(s.encode()) & 0x7FFFFFFF


async def sub_user(req: Request) -> dict | None:
    short = (req.headers.get("x-sub-id") or "").strip()
    if not short or len(short) > 64:
        return None
    return await remna.user_by_short(short)


def gone() -> JSONResponse:
    return JSONResponse({"error": "key revoked"}, status_code=410)


async def global_version() -> int:
    try:
        ns = await remna.nodes()
    except Exception:  # noqa: BLE001
        return int(db.kv_get("gv", "1"))
    v = crc(json.dumps(sorted((n.get("uuid", ""), n.get("countryCode", ""), bool(n.get("isDisabled"))) for n in ns)))
    db.kv_set("gv", str(v))
    return v


def plans_json(user: dict | None) -> list[dict]:
    out = []
    for p in config.PLANS:
        item = {"code": p["code"], "title": p["title"], "days": p["days"], "price": p["stars"], "stars": p["stars"],
                "buy_url": config.miniapp_link("ranks"), "url": config.miniapp_link("ranks"),
                "per_month": p["per_month"], "discount": p["discount"], "price_rub": p.get("rub", 0)}
        if user and config.YOOMONEY_WALLET and p.get("rub"):
            item["yoomoney_url"] = f"{config.API_URL}/pay/ym/{user['shortUuid']}/{p['code']}"
        out.append(item)
    return out


async def v1_sync(req: Request):
    u = await sub_user(req)
    if u is None:
        return gone()
    uv = crc(f"{u.get('expireAt')}|{remna.status(u)}|{remna.limit_bytes(u)}|{u.get('hwidDeviceLimit')}|{u.get('shortUuid')}")
    last = db.one("SELECT MAX(id) AS m FROM notices")["m"] or 0
    return JSONResponse({"status": remna.status(u), "user_version": uv, "global_version": await global_version(),
                         "refresh_subscription": False, "last_notice_id": last})


async def v1_account(req: Request):
    u = await sub_user(req)
    if u is None:
        return gone()
    acc = service.account(u)
    try:
        devs = await remna.devices(remna.uid(u))
    except Exception:  # noqa: BLE001
        devs = []
    exp = u.get("expireAt")
    return JSONResponse({
        "status": remna.status(u),
        "expire_at": exp,
        "days_left": remna.days_left(u),
        "used_bytes": remna.used_bytes(u),
        "limit_bytes": remna.limit_bytes(u),
        "device_limit": int(u.get("hwidDeviceLimit") or config.DEVICE_LIMIT),
        "devices": [{"hwid": d.get("hwid"), "model": d.get("deviceModel") or d.get("model") or "",
                     "platform": d.get("platform") or "", "os_version": d.get("osVersion") or "",
                     "added_at": d.get("createdAt")} for d in devs],
        "plans": plans_json(u),
        "renew_url": config.miniapp_link("ranks"),
        "balance": acc["balance"], "currency": "RUB",
        "tariff": service.tariff_title(acc, u),
        "cabinet": {"login": acc["login"], "password": service.password(acc), "url": f"{config.SITE_URL}/cabinet"},
        # всё, что есть в Mini App: пополнение, звёзды, поддержка
        "topups": [{"sum": s, "url": f"{config.API_URL}/pay/topup/{u['shortUuid']}/{s}"} for s in TOPUP_SUMS]
        if config.YOOMONEY_WALLET else [],
        "stars_url": config.miniapp_link("ranks"),
        "miniapp_url": config.miniapp_link("me"),
        "support_url": config.SUPPORT_URL,
        "site_url": config.SITE_URL,
    })


TOPUP_SUMS = (100, 300, 500, 1000)


async def v1_support(req: Request):
    """История чата поддержки (после id=after). Приложение опрашивает раз в 3 с, пока чат открыт."""
    u = await sub_user(req)
    if u is None:
        return gone()
    try:
        after = int(req.query_params.get("after", "0"))
    except ValueError:
        after = 0
    return JSONResponse({"messages": support.history(u["shortUuid"], after), "online": support.chat_id() is not None,
                         "telegram": config.SUPPORT_URL})


async def v1_support_logs(req: Request):
    u = await sub_user(req)
    if u is None:
        return gone()
    try:
        body = await req.json()
    except ValueError:
        body = {}
    ok, msg = await support.send_logs(u, str(body.get("log") or ""), str(body.get("note") or ""))
    return JSONResponse({"ok": ok, "message": msg}, status_code=200 if ok else 503)


async def v1_support_send(req: Request):
    u = await sub_user(req)
    if u is None:
        return gone()
    try:
        body = await req.json()
    except ValueError:
        body = {}
    ok, msg = await support.user_message(u, str(body.get("text") or ""))
    return JSONResponse({"ok": ok, "message": msg}, status_code=200 if ok else 503)


async def v1_buy(req: Request):
    """Покупка ранга с баланса из приложения. Нужен ключ и HWID устройства, привязанного к подписке."""
    u = await sub_user(req)
    if u is None:
        return gone()
    hwid = (req.headers.get("x-hwid") or "").strip()
    try:
        devs = await remna.devices(remna.uid(u))
    except Exception:  # noqa: BLE001
        devs = []
    if devs and hwid not in {d.get("hwid") for d in devs}:
        return JSONResponse({"ok": False, "message": "Устройство не привязано к подписке"}, status_code=403)
    try:
        body = await req.json()
    except ValueError:
        body = {}
    ok, msg = await service.buy_from_balance(u, str(body.get("plan") or ""))
    return JSONResponse({"ok": ok, "message": msg}, status_code=200 if ok else 400)


async def pay_topup(req: Request):
    """Пополнение баланса из приложения: /pay/topup/<shortUuid>/<сумма> → форма ЮMoney."""
    try:
        rub = int(req.path_params["sum"])
    except ValueError:
        rub = 0
    if rub not in TOPUP_SUMS:
        return PlainTextResponse("Неверная сумма", status_code=400)
    u = await remna.user_by_short(req.path_params["short"])
    if not u:
        return PlainTextResponse("Ключ не найден", status_code=404)
    pid = service.account(u)["panel_id"]
    link = service.ym_link(f"t:{pid}:{secrets.token_hex(3)}", rub, "BlackDemon · баланс")
    return RedirectResponse(link, status_code=302) if link else PlainTextResponse("Оплата картой временно недоступна", status_code=503)


async def v1_plans(req: Request):
    u = await sub_user(req) if req.headers.get("x-sub-id") else None
    return JSONResponse({"plans": plans_json(u)})


async def v1_nodes(req: Request):
    try:
        ns = await remna.nodes()
    except Exception as e:  # noqa: BLE001
        log.warning("nodes: %s", e)
        return JSONResponse({"error": "panel unavailable"}, status_code=503)
    agg: dict[str, dict] = {}
    for n in ns:
        name = n.get("name") or ""
        code = "WL" if config.WL_NODE_TAG and config.WL_NODE_TAG.lower() in name.lower() else (n.get("countryCode") or "XX").upper()
        a = agg.setdefault(code, {"country": code, "online": 0, "available": False, "nodes": 0, "ping_ms": None})
        a["nodes"] += 1
        a["online"] += int(n.get("usersOnline") or n.get("onlineUsers") or 0)
        if n.get("isConnected", True) and not n.get("isDisabled"):
            a["available"] = True
            p = n.get("pingMs")   # пинг панели до ноды — подсказка; приложение всё равно меряет сам
            if p is not None and (a["ping_ms"] is None or p < a["ping_ms"]):
                a["ping_ms"] = p
    return JSONResponse({"countries": list(agg.values()), "global_version": await global_version()})


async def v1_notifications(req: Request):
    since = int(req.query_params.get("since_id") or 0)
    rows = db.q("SELECT * FROM notices WHERE id>? ORDER BY id LIMIT 50", since)
    return JSONResponse({"items": [{"id": r["id"], "title": r["title"], "body": r["body"], "level": r["level"],
                                    "created_at": r["created_at"]} for r in rows]})


async def v1_device_delete(req: Request):
    u = await sub_user(req)
    if u is None:
        return gone()
    ok = await remna.delete_device(remna.uid(u), req.path_params["hwid"])
    return JSONResponse({"ok": ok}, status_code=200 if ok else 400)


async def pay_ym(req: Request):
    """Ссылка оплаты из приложения: /pay/ym/<shortUuid>/<plan> → форма ЮMoney (кошелёк не светится в APK)."""
    p = config.plan(req.path_params["plan"])
    if not p:
        return PlainTextResponse("Нет такого тарифа", status_code=404)
    link = service.ym_link(f"{req.path_params['short']}:{p['code']}", p["rub"], f"BlackDemon · {p['title']}")
    return RedirectResponse(link, status_code=302) if link else PlainTextResponse("Оплата картой временно недоступна", status_code=503)


async def yoomoney_notify(req: Request):
    form = dict(await req.form())
    try:
        res = await service.handle_yoomoney({k: str(v) for k, v in form.items()})
    except Exception as e:  # noqa: BLE001
        log.exception("yoomoney")
        return PlainTextResponse(f"error: {e}", status_code=500)
    log.info("yoomoney %s → %s", form.get("label"), res)
    return PlainTextResponse(res, status_code=400 if res == "bad signature" else 200)


# ══════════════════════ сайт и кабинет ══════════════════════

def cab_user(req: Request) -> dict | None:
    tok = req.cookies.get("bd_session")
    if not tok:
        return None
    try:
        pid = signer.loads(tok, max_age=30 * 86400)
    except BadSignature:
        return None
    r = db.one("SELECT * FROM accounts WHERE panel_id=?", pid)
    return dict(r) if r else None


def csrf(acc: dict) -> str:
    return hashlib.sha256(f"{config.SECRET_KEY}:{acc['panel_id']}:{acc['pass_enc']}".encode()).hexdigest()[:24]


async def index(req: Request):
    if is_api(req):
        return JSONResponse({"service": "BlackDemon API", "ok": True})
    if is_app(req):
        return render("app.html")
    if host(req).startswith("router."):
        return await routerfw.page(req)
    return render("landing.html")


async def cabinet(req: Request):
    acc = cab_user(req)
    if not acc:
        return render("login.html", error=req.query_params.get("e"))
    u = await remna.user_by_id(acc["panel_id"])
    if not u:
        r = RedirectResponse("/cabinet", 303)
        r.delete_cookie("bd_session")
        return r
    try:
        devs = await remna.devices(acc["panel_id"])
    except Exception:  # noqa: BLE001
        devs = []
    plans = []
    for p in config.PLANS:
        plans.append({**p, "ym": service.ym_link(f"p:{acc['panel_id']}:{p['code']}:{secrets.token_hex(3)}", p["rub"],
                                                  f"BlackDemon · {p['title']}", success=f"{config.SITE_URL}/cabinet?paid=1")})
    topups = [(s, service.ym_link(f"t:{acc['panel_id']}:{secrets.token_hex(3)}", s, "BlackDemon · баланс",
                                  success=f"{config.SITE_URL}/cabinet?paid=1")) for s in (100, 300, 500, 1000)]
    used, limit = remna.used_bytes(u), remna.limit_bytes(u)
    return render("cabinet.html", acc=acc, user=u, password=service.password(acc), days=remna.days_left(u),
                  status=remna.status(u), tariff=service.tariff_title(acc, u), sub=remna.sub_url(u),
                  used=used, limit=limit, devices=devs, plans=plans, topups=topups, csrf=csrf(acc),
                  msg=req.query_params.get("m"), paid=req.query_params.get("paid"),
                  import_url=f"{config.APP_URL}/import/{u.get('shortUuid')}")


async def cabinet_login(req: Request):
    f = await req.form()
    acc = service.check_login(str(f.get("login", "")), str(f.get("password", "")))
    if not acc:
        await asyncio.sleep(1)  # притормаживаем перебор
        return RedirectResponse("/cabinet?e=1", 303)
    r = RedirectResponse("/cabinet", 303)
    r.set_cookie("bd_session", signer.dumps(acc["panel_id"]), max_age=30 * 86400, httponly=True, secure=True, samesite="lax")
    return r


async def cabinet_logout(req: Request):
    r = RedirectResponse("/cabinet", 303)
    r.delete_cookie("bd_session")
    return r


async def cabinet_action(req: Request):
    acc = cab_user(req)
    if not acc:
        return RedirectResponse("/cabinet", 303)
    f = await req.form()
    if f.get("csrf") != csrf(acc):
        return RedirectResponse("/cabinet?m=Сессия+устарела", 303)
    act = req.path_params["act"]
    msg = ""
    if act == "buy":
        u = await remna.user_by_id(acc["panel_id"])
        ok, msg = await service.buy_from_balance(u, str(f.get("plan")))
    elif act == "password":
        new = str(f.get("new", ""))
        if len(new) < 6:
            msg = "Пароль — минимум 6 символов"
        else:
            service.set_password(acc["panel_id"], new)
            msg = "Пароль изменён"
    elif act == "device":
        msg = "Устройство отвязано" if await remna.delete_device(acc["panel_id"], str(f.get("hwid"))) else "Не удалось отвязать"
    return RedirectResponse(f"/cabinet?m={msg.replace(' ', '+')}", 303)


# ══════════════════════ обновления приложения ══════════════════════

def latest_manifest() -> dict | None:
    p = APK_DIR / "latest.json"
    try:
        return json.loads(p.read_text())
    except (OSError, ValueError):
        return None


async def update_json(req: Request):
    m = latest_manifest()
    return JSONResponse(m) if m else JSONResponse({"error": "no build yet"}, status_code=404)


async def download(req: Request):
    m = latest_manifest()
    f = APK_DIR / "BlackDemon.apk"
    if not m or not f.exists():
        return RedirectResponse(f"https://github.com/{config.GITHUB_REPO}/releases/download/app-latest/BlackDemon.apk", 302)
    return FileResponse(f, media_type="application/vnd.android.package-archive",
                        filename=f"BlackDemon-{m.get('versionName')}-{m.get('versionCode')}.apk")


async def import_page(req: Request):
    sid = req.path_params["sid"]
    if not sid.replace("-", "").replace("_", "").isalnum():
        return PlainTextResponse("bad id", status_code=400)
    return render("import.html", sid=sid)


async def mirror_loop():
    """Каждые 10 минут: забрать latest.json из GitHub, при новой версии скачать APK и проверить SHA-256."""
    APK_DIR.mkdir(parents=True, exist_ok=True)
    gh = f"https://github.com/{config.GITHUB_REPO}/releases/download/app-latest"
    while True:
        try:
            code, raw, _ = await http_request("GET", f"{gh}/latest.json", timeout=30)
            if code == 200:
                m = json.loads(raw)
                cur = latest_manifest() or {}
                if m.get("versionCode", 0) > cur.get("versionCode", 0) or not (APK_DIR / "BlackDemon.apk").exists():
                    c2, apk, _ = await http_request("GET", f"{gh}/BlackDemon.apk", timeout=600)
                    if c2 == 200 and hashlib.sha256(apk).hexdigest() == m.get("sha256"):
                        tmp = APK_DIR / "BlackDemon.apk.tmp"
                        tmp.write_bytes(apk)
                        tmp.replace(APK_DIR / "BlackDemon.apk")
                        m["urls"] = [f"{config.APP_URL}/downloads/blackdemon-latest.apk", f"{gh}/BlackDemon.apk"]
                        (APK_DIR / "latest.json").write_text(json.dumps(m, ensure_ascii=False, indent=2))
                        log.info("APK зеркало обновлено до %s (%s)", m.get("versionName"), m.get("versionCode"))
                    else:
                        log.warning("APK: загрузка %s или SHA-256 не совпал", c2)
        except Exception as e:  # noqa: BLE001
            log.warning("mirror: %s", e)
        await asyncio.sleep(600)


async def miniapp_page(req: Request):
    return render("miniapp.html")


async def tg_link(req: Request):
    """Постоянные ссылки бренда: /tg/chat, /tg/news, /tg/support, /tg/bot, /tg/all."""
    key = req.path_params["key"]
    if key not in links.KEYS and key not in links.TOPICS:
        return RedirectResponse(config.SITE_URL, 302)
    return RedirectResponse(links.get(key), 302)


async def health(req: Request):
    return PlainTextResponse("ok")


async def lifespan(app):
    db.conn()
    task = asyncio.create_task(mirror_loop())
    rtask = asyncio.create_task(routerfw.mirror_loop())
    yield
    task.cancel()
    rtask.cancel()


routes = [
    Route("/", index),
    Route("/health", health),
    Route("/tg/{key}", tg_link),
    # обновления прошивки роутера (router.blackdemon.online)
    Route("/latest.json", routerfw.latest),
    Route("/fw/{name}", routerfw.firmware),
    # API
    Route("/v1/sync", v1_sync),
    Route("/v1/account", v1_account),
    Route("/v1/plans", v1_plans),
    Route("/v1/nodes", v1_nodes),
    Route("/v1/notifications", v1_notifications),
    Route("/v1/devices/{hwid:path}", v1_device_delete, methods=["DELETE"]),
    Route("/pay/ym/{short}/{plan}", pay_ym),
    Route("/pay/topup/{short}/{sum}", pay_topup),
    Route("/v1/buy", v1_buy, methods=["POST"]),
    Route("/v1/support", v1_support),
    Route("/v1/support/send", v1_support_send, methods=["POST"]),
    Route("/v1/support/logs", v1_support_logs, methods=["POST"]),
    Route("/yoomoney/notify", yoomoney_notify, methods=["POST"]),
    # кабинет
    Route("/cabinet", cabinet),
    Route("/cabinet/login", cabinet_login, methods=["POST"]),
    Route("/cabinet/logout", cabinet_logout),
    Route("/cabinet/{act}", cabinet_action, methods=["POST"]),
    # обновления
    Route("/update/latest.json", update_json),
    Route("/downloads/{name}", download),
    Route("/import/{sid}", import_page),
    # Telegram Mini App
    Route("/miniapp", miniapp_page),
    *miniapp.routes,
    Mount("/static", StaticFiles(directory=HERE / "static"), name="static"),
]

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
app = Starlette(routes=routes, lifespan=lifespan)
