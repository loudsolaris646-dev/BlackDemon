"""Сервер обновлений прошивки BlackDemon Router: router.blackdemon.online.

Роутеры не ходят ни на GitHub, ни на sysupgrade.openwrt.org: они спрашивают только наш VDS.
  GET /latest.json                — версия, варианты (stock / ubootmod), SHA-256, адреса образов
  GET /fw/<файл>                  — образ прошивки (проверен по SHA-256 при зеркалировании)
  /openwrt/*                      — пакеты OpenWrt через наш домен (проксирует Caddy, см. Caddyfile)
Зеркало каждые 10 минут забирает router.json из сборки (релиз router-wbr3000uax) и скачивает новые образы.
"""
import asyncio
import hashlib
import json
import logging

from starlette.requests import Request
from starlette.responses import FileResponse, HTMLResponse, JSONResponse, PlainTextResponse

from . import config
from .http import request as http_request

log = logging.getLogger("blackdemon.routerfw")

DIR = config.DATA_DIR / "router"
TAG = config.env("ROUTER_RELEASE_TAG", "router-wbr3000uax")
URL = config.env("ROUTER_URL", "https://router.blackdemon.online").rstrip("/")


def manifest() -> dict | None:
    try:
        return json.loads((DIR / "latest.json").read_text())
    except (OSError, ValueError):
        return None


async def latest(req: Request):
    m = manifest()
    return JSONResponse(m) if m else JSONResponse({"error": "no build yet"}, status_code=404)


async def firmware(req: Request):
    name = req.path_params["name"]
    m = manifest() or {}
    files = {v.get("file") for v in (m.get("variants") or {}).values()}
    f = DIR / name
    if name not in files or not f.exists():
        return PlainTextResponse("not found", status_code=404)
    return FileResponse(f, media_type="application/octet-stream", filename=name)


async def page(req: Request) -> HTMLResponse:
    m = manifest() or {}
    rows = "".join(
        f'<div class="row"><span class="k">{k}</span><span class="v"><a href="{URL}/fw/{v["file"]}">{v["file"]}</a>'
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


async def mirror_loop():
    DIR.mkdir(parents=True, exist_ok=True)
    gh = f"https://github.com/{config.GITHUB_REPO}/releases/download/{TAG}"
    while True:
        try:
            code, raw, _ = await http_request("GET", f"{gh}/router.json", timeout=30)
            if code == 200:
                m = json.loads(raw)
                cur = manifest() or {}
                if int(m.get("build", 0)) > int(cur.get("build", 0)):
                    ok = True
                    for var, v in (m.get("variants") or {}).items():
                        c2, img, _ = await http_request("GET", f"{gh}/{v['file']}", timeout=900)
                        if c2 != 200 or hashlib.sha256(img).hexdigest() != v.get("sha256"):
                            log.warning("прошивка %s: загрузка %s или SHA-256 не совпал", var, c2)
                            ok = False
                            break
                        tmp = DIR / (v["file"] + ".tmp")
                        tmp.write_bytes(img)
                        tmp.replace(DIR / v["file"])
                        v["url"] = f"{URL}/fw/{v['file']}"
                    if ok:
                        (DIR / "latest.json").write_text(json.dumps(m, ensure_ascii=False, indent=2))
                        keep = {v["file"] for v in m["variants"].values()}
                        for f in DIR.iterdir():  # старые образы убираем, место на VDS не бесконечное
                            if f.name not in keep and f.name != "latest.json":
                                f.unlink(missing_ok=True)
                        log.info("прошивка роутера: зеркало обновлено до сборки %s", m.get("build"))
                        if cur.get("build"):  # не первая загрузка — сообщаем в сообщество
                            from . import autonews
                            await autonews.publish(f"Обновление прошивки BlackDemon Router · Cudy WBR3000UAX (сборка {m.get('build')})",
                                                   "Роутер обновится сам: «BlackDemon VPN → Прошивка». "
                                                   f"Подробнее: {URL}", "update", app=False)
        except Exception as e:  # noqa: BLE001
            log.warning("router mirror: %s", e)
        await asyncio.sleep(600)
