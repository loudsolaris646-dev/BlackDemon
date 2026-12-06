"""
Telegram Mini App BlackDemon — вместо кнопочного меню бота.

Страница: {SITE_URL}/miniapp. Все запросы к /miniapp/api/* несут initData от Telegram
(заголовок X-Init-Data), подпись проверяется ключом бота — подделать пользователя нельзя.
"""
import hashlib
import hmac
import json
import secrets
import time
import urllib.parse

from starlette.requests import Request
from starlette.responses import JSONResponse
from starlette.routing import Route

from . import links, config, db, remna, service


def verify_init_data(raw: str, max_age: int = 86400) -> dict | None:
    """Проверка initData: HMAC-SHA256(secret=HMAC_SHA256("WebAppData", bot_token), data_check_string)."""
    if not raw or not config.BOT_TOKEN:
        return None
    pairs = dict(urllib.parse.parse_qsl(raw, keep_blank_values=True))
    got = pairs.pop("hash", "")
    check = "\n".join(f"{k}={v}" for k, v in sorted(pairs.items()))
    secret = hmac.new(b"WebAppData", config.BOT_TOKEN.encode(), hashlib.sha256).digest()
    calc = hmac.new(secret, check.encode(), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(calc, got):
        return None
    if int(pairs.get("auth_date", "0")) < time.time() - max_age:
        return None
    try:
        return json.loads(pairs.get("user", "{}"))
    except ValueError:
        return None


async def _ctx(req: Request) -> tuple[dict, dict] | JSONResponse:
    tg = verify_init_data(req.headers.get("x-init-data", ""))
    if not tg or not tg.get("id"):
        return JSONResponse({"error": "unauthorized"}, status_code=401)
    u = await service.user_for_tg(int(tg["id"]), tg.get("username"))
    return tg, u


def _latest() -> dict:
    try:
        return json.loads((config.DATA_DIR / "apk" / "latest.json").read_text())
    except (OSError, ValueError):
        return {}


async def me(req: Request):
    c = await _ctx(req)
    if isinstance(c, JSONResponse):
        return c
    tg, u = c
    acc = service.account(u, int(tg["id"]))
    try:
        devs = await remna.devices(remna.uid(u))
    except Exception:  # noqa: BLE001
        devs = []
    pid = acc["panel_id"]
    plans = []
    for p in config.PLANS:
        plans.append({
            "code": p["code"], "title": p["title"], "days": p["days"], "stars": p["stars"], "rub": p["rub"],
            "discount": p["discount"], "per_month_rub": p["per_month_rub"],
            "ym": service.ym_link(f"p:{pid}:{p['code']}:{secrets.token_hex(3)}", p["rub"], f"BlackDemon · {p['title']}"),
            "can_balance": acc["balance"] >= p["rub"],
        })
    latest = _latest()
    return JSONResponse({
        "name": tg.get("first_name") or tg.get("username") or "",
        "active": remna.status(u) == "ACTIVE",
        "days": remna.days_left(u),
        "expire_at": u.get("expireAt"),
        "tariff": service.tariff_title(acc, u),
        "balance": acc["balance"],
        "used": remna.used_bytes(u), "limit": remna.limit_bytes(u),
        "device_limit": int(u.get("hwidDeviceLimit") or config.DEVICE_LIMIT),
        "devices": [{"hwid": d.get("hwid"), "model": d.get("deviceModel") or d.get("platform") or "Устройство",
                     "os": d.get("osVersion") or ""} for d in devs],
        "login": acc["login"], "password": service.password(acc),
        "cabinet": f"{config.SITE_URL}/cabinet",
        "sub": remna.sub_url(u),
        "import": f"{config.APP_URL}/import/{u.get('shortUuid')}",
        "apk": f"{config.APP_URL}/downloads/blackdemon-latest.apk",
        "version": f"{latest.get('versionName', '—')} · сборка {latest.get('versionCode', '—')}" if latest else "—",
        "plans": plans,
        "topups": [{"sum": s, "ym": service.ym_link(f"t:{pid}:{secrets.token_hex(3)}", s, "BlackDemon · баланс")} for s in (100, 300, 500, 1000)],
        "support": links.get("support"),
        "community": links.get("chat"), "news": links.get("news"),
        "topics": {k: links.get(k) for k in links.TOPICS},
    })


async def invoice(req: Request):
    """Счёт в звёздах Telegram — Mini App открывает его через Telegram.WebApp.openInvoice."""
    c = await _ctx(req)
    if isinstance(c, JSONResponse):
        return c
    _, u = c
    body = await req.json()
    p = config.plan(str(body.get("plan")))
    if not p:
        return JSONResponse({"error": "no plan"}, status_code=400)
    r = await service.tg_call("createInvoiceLink", {
        "title": f"BlackDemon · {p['title']}", "description": f"{p['days']} дней тени. Срок добавится к текущему.",
        "payload": f"plan:{remna.uid(u)}:{p['code']}", "currency": "XTR", "provider_token": "",
        "prices": [{"label": p["title"], "amount": p["stars"]}],
    })
    if not r or not r.get("ok"):
        return JSONResponse({"error": "telegram"}, status_code=502)
    return JSONResponse({"link": r["result"]})


async def buy_balance(req: Request):
    c = await _ctx(req)
    if isinstance(c, JSONResponse):
        return c
    _, u = c
    body = await req.json()
    ok, msg = await service.buy_from_balance(u, str(body.get("plan")))
    return JSONResponse({"ok": ok, "message": msg})


async def device_delete(req: Request):
    c = await _ctx(req)
    if isinstance(c, JSONResponse):
        return c
    _, u = c
    body = await req.json()
    ok = await remna.delete_device(remna.uid(u), str(body.get("hwid")))
    return JSONResponse({"ok": ok})


async def tg_proxy(req: Request):
    """Личная ссылка на прокси для Telegram (MTProto) на нашем сервере."""
    c = await _ctx(req)
    if isinstance(c, JSONResponse):
        return c
    tg, u = c
    from . import tgproxy
    l, why = await tgproxy.get_link(u, int(tg["id"]))
    return JSONResponse({"ok": bool(l), "message": why, **(l or {})})


routes = [
    Route("/miniapp/api/me", me, methods=["POST"]),
    Route("/miniapp/api/invoice", invoice, methods=["POST"]),
    Route("/miniapp/api/buy", buy_balance, methods=["POST"]),
    Route("/miniapp/api/device", device_delete, methods=["POST"]),
    Route("/miniapp/api/tgproxy", tg_proxy, methods=["POST"]),
]

__all__ = ["routes", "verify_init_data", "db"]
