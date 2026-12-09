"""Сервер обновлений прошивки BlackDemon Router: router.layersync.online (и прежний router.blackdemon.online).

Роутеры не ходят ни на GitHub, ни на sysupgrade.openwrt.org — только на наш VDS.
Сборки хранит сервис обновлений (app/releases.py): загружаются из панели («Релизы») или скриптом
scripts/publish_router.sh, сначала в канал beta, потом выпускаются всем.
  GET /latest.json                — версия для всех (stable): build, варианты (stock / ubootmod), SHA-256, адреса
  GET /beta.json                  — тестовая сборка
  GET /fw/<сборка>/<файл>         — образ прошивки (старые ссылки /fw/<файл> тоже работают)
  /openwrt/*                      — пакеты OpenWrt через наш домен (проксирует Caddy, см. Caddyfile)
"""
import logging

from starlette.requests import Request
from starlette.responses import FileResponse, HTMLResponse, JSONResponse, PlainTextResponse

from . import config, releases

log = logging.getLogger("blackdemon.routerfw")
URL = releases.ROUTER_URL


def _base(req: Request) -> str | None:
    h = (req.headers.get("host") or "").split(":")[0].lower()
    return f"https://{h}" if h in config.ROUTER_HOSTS else None


def manifest(req: Request | None = None) -> dict | None:
    return releases.router_manifest("stable", _base(req) if req else None)


async def latest(req: Request):
    m = manifest(req)
    return JSONResponse(m, headers={"Cache-Control": "no-cache"}) if m else JSONResponse({"error": "no build yet"}, status_code=404)


async def latest_beta(req: Request):
    m = releases.router_manifest("beta", _base(req))
    return JSONResponse(m, headers={"Cache-Control": "no-cache"}) if m else JSONResponse({"error": "no build yet"}, status_code=404)


async def firmware(req: Request):
    f = releases.find_router_file(req.path_params.get("build"), req.path_params["name"])
    if not f:
        return PlainTextResponse("not found", status_code=404)
    return FileResponse(f, media_type="application/octet-stream", filename=f.name)


async def page(req: Request) -> HTMLResponse:
    m = manifest(req) or {}
    rows = "".join(
        f'<div class="row"><span class="k">{k}</span><span class="v"><a href="{v.get("url") or URL + "/fw/" + v["file"]}">{v["file"]}</a>'
        f'<br><small style="color:var(--mut)">SHA-256 {v["sha256"]}</small></span></div>'
        for k, v in (m.get("variants") or {}).items())
    body = (f'<section class="hero"><div class="caps">BlackDemon Router · Cudy WBR3000UAX</div>'
            f'<h1>Обновления прошивки</h1><p class="lead">Сборка {m.get("build", "—")} · OpenWrt {m.get("openwrt", "—")}. '
            f'Роутер проверяет обновления сам: «BlackDemon VPN → Прошивка».</p></section>'
            f'<div class="glass card">{rows or "<p>Сборка ещё не загружена.</p>"}</div>'
            f'<p style="color:var(--mut);font-size:13px;margin-top:16px">ubootmod — роутеры с OpenWrt U-Boot layout, '
            f'stock — после промежуточной прошивки Cudy. Не прошивайте чужой вариант принудительно.</p>')
    html = ('<!doctype html><html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
            '<title>BlackDemon Router — обновления</title><link rel="icon" href="https://blackdemon.online/static/mask.svg">'
            '<link rel="stylesheet" href="https://blackdemon.online/static/fonts.css"><link rel="stylesheet" href="https://blackdemon.online/static/style.css">'
            f'</head><body><div class="wrap">{body}</div></body></html>')
    return HTMLResponse(html)
