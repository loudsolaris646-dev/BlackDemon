"""Подписки BlackDemon: https://sub.layersync.online/<shortUuid>

  /<short>          — base64 со ссылками vless:// (все приложения: BlackDemon, v2rayNG, Happ, Hiddify…);
                      из браузера — фирменная страница клиента
  /<short>/json     — готовый Xray JSON (балансировка по пингу, РФ напрямую); /<short>/v2ray-json — то же
  /<short>/router   — Xray JSON для роутера (tproxy)
  /<short>/links    — ссылки списком (plain text)
Путь /sub/ добавляет Caddy: на домене подписок ссылка выглядит как раньше (как у Remnawave), старые ссылки работают.
Устройства учитываются по x-hwid (лимит — hwidDeviceLimit клиента)."""
import base64
import html
import time
from urllib.parse import quote

from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import HTMLResponse, JSONResponse, PlainTextResponse

from . import config, core, db, security
from . import templates_lib as tl

router = APIRouter(prefix="/sub")


def _ip(request: Request) -> str:
    fwd = request.headers.get("x-forwarded-for", "").split(",")[0].strip()
    return request.headers.get("x-real-ip") or fwd or (request.client.host if request.client else "")


def _user(short: str, request: Request) -> dict:
    ip = _ip(request)
    if security.public_limiter.blocked(ip):
        raise HTTPException(429)
    security.public_limiter.hit(ip)
    if not short or len(short) > 64:
        raise HTTPException(404)
    u = db.one("SELECT * FROM users WHERE short_uuid=?", (short,))
    if not u:
        raise HTTPException(404)
    db.ex("UPDATE users SET sub_updated_at=?, sub_ua=? WHERE id=?",
          (int(time.time()), request.headers.get("user-agent", "")[:200], u["id"]))
    return u


def _b64(text: str) -> str:
    return "base64:" + base64.b64encode(text.encode()).decode()


def _headers(u: dict, note: str = "") -> dict:
    title = base64.b64encode(config.BRAND_TITLE.encode()).decode()
    ann = note or core.announce()
    h = {
        "profile-title": f"base64:{title}",
        "subscription-userinfo": core.sub_userinfo(u),
        "profile-update-interval": str(db.get_setting("sub_update_hours", config.SUB_UPDATE_HOURS)),
        "support-url": config.SUPPORT_URL,
        "profile-web-page-url": config.WEBSITE_URL,
        "content-disposition": f'attachment; filename="{config.BRAND_TITLE}"',
        "cache-control": "no-store",
    }
    if ann:
        h["announce"] = _b64(ann)
    return h


NOTES = {"EXPIRED": "⛔ Подписка истекла — продлите ранг в боте @BlackDemonkvn_bot",
         "LIMITED": "⛔ Трафик закончился — продлите ранг в боте @BlackDemonkvn_bot",
         "DISABLED": "⛔ Подписка отключена — напишите в поддержку",
         "DEVICES": "⛔ Превышен лимит устройств — отвяжите старое устройство в боте или личном кабинете"}


def _check(u: dict, request: Request) -> str:
    """'' — можно отдавать серверы, иначе код причины (EXPIRED / LIMITED / DISABLED / DEVICES)."""
    st = core.effective_status(u)
    if st != "ACTIVE":
        return st
    return "" if core.register_device(u, request.headers, _ip(request)) else "DEVICES"


def _is_browser(request: Request) -> bool:
    ua = request.headers.get("user-agent", "").lower()
    return "text/html" in request.headers.get("accept", "") and not any(
        x in ua for x in ("v2ray", "happ", "hiddify", "streisand", "xray", "nekobox", "singbox", "sing-box",
                          "clash", "blackdemon", "shadowrocket", "karing", "v2box"))


@router.get("/{short}")
async def sub(short: str, request: Request):
    u = _user(short, request)
    if _is_browser(request):
        return HTMLResponse(page(u, core.effective_status(u)), headers={"cache-control": "no-store", "x-robots-tag": "noindex"})
    why = _check(u, request)
    # неактивной подписке — пустой список и понятная надпись (заголовок announce видят приложение и роутер)
    body = base64.b64encode("\n".join(core.sub_links(u)).encode()).decode() if not why else ""
    return PlainTextResponse(body, headers=_headers(u, NOTES.get(why, "")))


@router.get("/{short}/links")
async def sub_plain(short: str, request: Request):
    u = _user(short, request)
    why = _check(u, request)
    return PlainTextResponse("" if why else "\n".join(core.sub_links(u)), headers=_headers(u, NOTES.get(why, "")))


@router.get("/{short}/{kind}")
async def sub_json(short: str, kind: str, request: Request):
    if kind not in ("json", "v2ray-json", "router"):
        raise HTTPException(404)
    u = _user(short, request)
    why = _check(u, request)
    if why:
        return JSONResponse({"error": why, "message": NOTES[why]}, status_code=403, headers=_headers(u, NOTES[why]))
    pairs = core.client_nodes_endpoints()
    if not pairs:
        raise HTTPException(503)
    cfg = tl.client_config(pairs, u["vless_uuid"], "router" if kind == "router" else "mobile",
                           db.get_setting("client_opts", {}))
    cfg["remarks"] = config.BRAND_TITLE
    return JSONResponse(cfg, headers=_headers(u))


def _fmt_bytes(b: int) -> str:
    for unit in ("Б", "КБ", "МБ", "ГБ", "ТБ"):
        if b < 1024 or unit == "ТБ":
            return f"{b:.0f} {unit}" if unit in ("Б", "КБ") else f"{b:.2f} {unit}"
        b /= 1024
    return str(b)


def page(u: dict, st: str) -> str:
    e = html.escape
    url = f"{config.SUB_BASE_URL}/{u['short_uuid']}"
    exp = time.strftime("%d.%m.%Y", time.localtime(u["expire_at"])) if u["expire_at"] else "—"
    days = max(0, (u["expire_at"] - int(time.time())) // 86400) if u["expire_at"] else 0
    limit = _fmt_bytes(u["traffic_limit"]) if u["traffic_limit"] else "∞"
    label = {"ACTIVE": "Активна", "EXPIRED": "Истекла", "LIMITED": "Трафик исчерпан",
             "DISABLED": "Отключена"}.get(st, st)
    color = "#2fd07a" if st == "ACTIVE" else "#ff3b4f"
    return f"""<!doctype html><html lang="ru"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex">
<title>{e(config.BRAND_TITLE)} — подписка</title>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Unbounded:wght@600&family=Inter:wght@400;600&display=swap">
<style>
body{{margin:0;min-height:100vh;background:radial-gradient(900px 500px at 70% -10%,rgba(255,59,31,.22),transparent 60%),#0a0a0b;
color:#ececee;font:15px/1.5 Inter,system-ui,sans-serif;display:grid;place-items:center;padding:18px;box-sizing:border-box}}
.c{{width:100%;max-width:420px;background:linear-gradient(180deg,#17171a,#111113);border:1px solid #26262a;border-radius:22px;padding:24px}}
h1{{font:600 22px Unbounded,sans-serif;letter-spacing:1px;margin:0 0 4px}} h1 b{{color:#ff3b1f}}
.st{{display:inline-block;padding:3px 12px;border-radius:99px;font-weight:600;font-size:13px;color:{color};background:{color}22}}
.g{{display:grid;grid-template-columns:1fr 1fr;gap:10px;margin:18px 0}}
.k{{background:#0e0e10;border:1px solid #26262a;border-radius:14px;padding:12px}} .k small{{color:#8b8b93;display:block;font-size:12px}}
.k b{{font:600 16px Unbounded,sans-serif}}
input{{width:100%;box-sizing:border-box;background:#0e0e10;border:1px solid #26262a;color:#ececee;border-radius:12px;padding:12px;font:12px monospace}}
a.b{{display:block;text-align:center;text-decoration:none;color:#fff;font-weight:600;padding:13px;border-radius:14px;margin-top:10px;
background:linear-gradient(135deg,#ff3b1f,#ff7a1a)}} a.s{{background:#1d1d21;border:1px solid #26262a}}
#qr{{background:#fff;border-radius:14px;padding:10px;width:fit-content;margin:14px auto 0}}
</style></head><body><div class="c">
<h1>BLACK<b>DEMON</b></h1><span class="st">{e(label)}</span>
<div class="g"><div class="k"><small>Действует до</small><b>{exp}</b></div><div class="k"><small>Осталось дней</small><b>{days}</b></div>
<div class="k"><small>Использовано</small><b>{_fmt_bytes(u['used_bytes'])}</b></div><div class="k"><small>Лимит</small><b>{limit}</b></div></div>
<input readonly value="{e(url)}" onclick="this.select()">
<div id="qr" data-url="{e(url)}"></div>
<a class="b" href="{e(config.APP_URL)}">Скачать приложение BlackDemon</a>
<a class="b s" href="{e(config.SUPPORT_URL)}">Поддержка</a>
</div>
<script src="https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js"></script>
<script src="_assets/sub.js"></script></body></html>"""
