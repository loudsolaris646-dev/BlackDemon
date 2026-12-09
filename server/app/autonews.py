"""Автоновости: бот сам публикует в канал новостей и в уведомления приложения.

Что публикуется автоматически:
  • новая версия приложения (канал автообновления на GitHub, latest.json) — один раз на сборку;
  • сервер страны упал (две проверки подряд) и восстановился — без спама: не чаще раза в 30 минут на страну;
  • объявление из панели BlackDemon Control (раздел «Уведомления»), если оно изменилось.

  • новая прошивка роутера (Xiaomi AX3600 — релиз router-ax3600; Cudy — при обновлении зеркала).
Публикация = запись в notices (приложение покажет в колокольчике и шторке) + пост в сообщество новостей
(links.news_target, по умолчанию https://t.me/blackdemon_hub/1). Включение: AUTO_NEWS=1 (по умолчанию включено).
"""
import asyncio
import html
import json
import logging
import time

from . import config, db, forum, links, remna
from .http import request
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


# ── новая версия приложения
async def check_release():
    url = f"https://github.com/{config.GITHUB_REPO}/releases/download/app-latest/latest.json"
    code, raw, _ = await request("GET", url, timeout=30)
    if code != 200:
        return
    m = json.loads(raw)
    vc = int(m.get("versionCode") or 0)
    last = int(db.kv_get("news_app_code", "0"))
    if last == 0:  # первый запуск — запоминаем текущую, ничего не публикуем
        db.kv_set("news_app_code", str(vc))
        return
    if vc <= last:
        return
    db.kv_set("news_app_code", str(vc))
    change = (m.get("changelog") or "").strip()
    body = (f"Что нового: {change}\n\n" if change else "") + \
        "Приложение обновится само. Если нет — скачайте: " + \
        f"https://github.com/{config.GITHUB_REPO}/releases/download/app-latest/BlackDemon.apk"
    await publish(f"Обновление BlackDemon {m.get('versionName', '')} (сборка {vc})", body, "update")


# ── новая прошивка роутера (AX3600 — релиз router-ax3600; Cudy — после зеркалирования, см. routerfw)
ROUTER_RELEASES = {"router-ax3600": "Xiaomi AX3600"}


async def check_router():
    for tag, model in ROUTER_RELEASES.items():
        code, raw, _ = await request("GET", f"https://api.github.com/repos/{config.GITHUB_REPO}/releases/tags/{tag}", timeout=30,
                                     headers={"Accept": "application/vnd.github+json"})
        if code != 200:
            continue
        rel = json.loads(raw)
        stamp = rel.get("published_at") or ""
        key = f"news_router:{tag}"
        last = db.kv_get(key, "")
        db.kv_set(key, stamp)
        if not last or stamp == last:  # первый запуск — только запоминаем
            continue
        fw = next((a["browser_download_url"] for a in rel.get("assets") or [] if "sysupgrade" in a.get("name", "")), "")
        await publish(f"Обновление прошивки BlackDemon Router · {model}",
                      "Новая сборка прошивки для роутера. Обновление: веб-интерфейс роутера → Система → "
                      "Резервная копия/прошивка → прошить файл sysupgrade." + (f"\n\nСкачать: {fw}" if fw else ""), "update", app=False)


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
