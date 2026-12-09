"""Автоновости: бот сам публикует в канал новостей и в уведомления приложения.

Что публикуется автоматически:
  • новая версия приложения и прошивки роутера (сервис обновлений на этом VDS) — один раз на выпуск;
  • сервер страны упал (две проверки подряд) и восстановился — без спама: не чаще раза в 30 минут на страну;
  • объявление из панели BlackDemon Control (раздел «Уведомления»), если оно изменилось.

Публикация = запись в notices (приложение покажет в колокольчике и шторке) + пост в сообщество новостей
(links.news_target, по умолчанию https://t.me/blackdemon_hub/1). Включение: AUTO_NEWS=1 (по умолчанию включено).
"""
import asyncio
import html
import json
import logging
import time

from . import config, db, forum, links, remna
from .service import tg_send

log = logging.getLogger("autonews")

FLAGS = {"DE": "🇩🇪 Германия", "PL": "🇵🇱 Польша", "CA": "🇨🇦 Канада", "NL": "🇳🇱 Нидерланды", "FI": "🇫🇮 Финляндия",
         "US": "🇺🇸 США", "GB": "🇬🇧 Великобритания", "FR": "🇫🇷 Франция", "SE": "🇸🇪 Швеция", "TR": "🇹🇷 Турция",
         "KZ": "🇰🇿 Казахстан", "WL": "🛡 Белые списки"}


async def publish(title: str, body: str, level: str = "info", channel: bool = True, app: bool = True) -> None:
    """Уведомление в приложение (app) + пост в сообщество новостей (channel)."""
    if app:
        db.ex("INSERT INTO notices(title,body,level,created_at) VALUES(?,?,?,?)", title, body or title, level, db.now())
    if channel:
        icon = {"warn": "⚠️", "ok": "✅", "update": "🔥"}.get(level, "🌑")
        r = await links.send_news(f"{icon} <b>{html.escape(title)}</b>\n\n{html.escape(body)}" if body else f"{icon} <b>{html.escape(title)}</b>")
        if not (r and r.get("ok")):
            log.warning("новости %s: не опубликовано (бот — участник с правом писать?)", links.news_link())
    log.info("опубликовано: %s", title)


# ── новая версия приложения (канал stable сервиса обновлений)
async def check_release():
    from . import releases
    m = releases.app_manifest("stable")
    if not m:
        return
    vc = int(m["versionCode"])
    last = int(db.kv_get("news_app_code", "0"))
    db.kv_set("news_app_code", str(vc))
    if last == 0 or vc <= last:  # первый запуск — только запоминаем
        return
    change = (m.get("changelog") or "").strip()
    body = (f"Что нового: {change}\n\n" if change else "") + \
        f"Приложение обновится само. Если нет — скачайте: {config.APP_URL}/downloads/blackdemon-latest.apk"
    await publish(f"Обновление BlackDemon {m.get('versionName', '')}", body, "update")


# ── новая прошивка роутера (канал stable сервиса обновлений)
async def check_router():
    from . import releases
    m = releases.router_manifest("stable")
    if not m:
        return
    build = int(m["build"])
    last = int(db.kv_get("news_router_build", "0"))
    db.kv_set("news_router_build", str(build))
    if last == 0 or build <= last:
        return
    change = (m.get("changelog") or "").strip()
    await publish(f"Обновление прошивки BlackDemon Router · Cudy WBR3000UAX (сборка {build})",
                  (f"Что нового: {change}\n\n" if change else "") +
                  f"Роутер обновится сам: «BlackDemon VPN → Прошивка». Подробнее: {releases.ROUTER_URL}", "update", app=False)


# ── статус серверов
_down_streak: dict[str, int] = {}


async def check_nodes():
    ns = await remna.nodes()
    agg: dict[str, dict] = {}
    for n in ns:
        name = n.get("name") or ""
        code = "WL" if config.WL_NODE_TAG and config.WL_NODE_TAG.lower() in name.lower() else (n.get("countryCode") or "XX").upper()
        a = agg.setdefault(code, {"on": 0, "all": 0})
        a["all"] += 1
        if n.get("isConnected", True) and not n.get("isDisabled"):
            a["on"] += 1
    state = json.loads(db.kv_get("news_nodes", "{}") or "{}")
    for code, a in agg.items():
        up = a["on"] > 0
        _down_streak[code] = 0 if up else _down_streak.get(code, 0) + 1
        was = state.get(code, "up")
        name = FLAGS.get(code, code)
        last_post = float(db.kv_get(f"news_node_at:{code}", "0"))
        quiet = time.time() - last_post < 30 * 60
        if was == "up" and _down_streak[code] >= 2:
            state[code] = "down"
            if not quiet:
                db.kv_set(f"news_node_at:{code}", str(time.time()))
                await publish(f"{name}: сервер недоступен",
                              "Уже чиним. Приложение само подключает к другим странам — ничего делать не нужно.", "warn")
                await forum.post_status(f"🔴 <b>{html.escape(name)}: сервер недоступен</b>\nУже чиним. Приложение само подключает к другим странам.")
        elif was == "down" and up:
            state[code] = "up"
            db.kv_set(f"news_node_at:{code}", str(time.time()))
            await publish(f"{name}: сервер снова работает", "Подключение восстановлено. Спасибо за терпение 🖤", "ok")
            await forum.post_status(f"🟢 <b>{html.escape(name)}: сервер снова работает</b>\nПодключение восстановлено.")
    db.kv_set("news_nodes", json.dumps(state))


# ── объявление из панели BlackDemon Control (заголовок announce подписки)
async def check_announce():
    try:
        text = (await remna.announce() or "").strip()
    except Exception:  # noqa: BLE001 — не во всех версиях панели
        return
    if not text or text == db.kv_get("news_announce", ""):
        return
    db.kv_set("news_announce", text)
    title, _, body = text.partition("\n")
    await publish(title.strip()[:120], body.strip())


async def loop():
    if config.env("AUTO_NEWS", "1") in ("0", "false", "no"):
        log.info("автоновости выключены")
        return
    tick = 0
    while True:
        for job, every in ((check_nodes, 1), (check_release, 5), (check_announce, 5), (check_router, 5)):
            if tick % every == 0:
                try:
                    await job()
                except Exception as e:  # noqa: BLE001
                    log.warning("%s: %s", job.__name__, e)
        tick += 1
        await asyncio.sleep(120)
