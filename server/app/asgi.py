"""Единая точка входа сервиса BlackDemon на одном VDS.

  • панель BlackDemon Control (srv-data-sync.pro), подписки /sub/… (sub.layersync.online),
    публикация релизов /v1/releases/… (api.layersync.online) — app/panel (FastAPI);
  • сайт, личный кабинет, API приложения, оплата, Mini App, сайт обновлений и прошивок — app/web (Starlette).
Обе части работают в одном процессе с общей базой; бот — отдельный процесс с той же базой.
"""
from contextlib import AsyncExitStack

from .panel import main as panel
from .web import app as site


async def _lifespan(scope, receive, send):
    await receive()                                         # lifespan.startup
    async with AsyncExitStack() as stack:
        try:
            await stack.enter_async_context(site.router.lifespan_context(site))
            await stack.enter_async_context(panel.app.router.lifespan_context(panel.app))
        except Exception as e:  # noqa: BLE001
            await send({"type": "lifespan.startup.failed", "message": repr(e)})
            return
        await send({"type": "lifespan.startup.complete"})
        await receive()                                     # lifespan.shutdown
    await send({"type": "lifespan.shutdown.complete"})


async def app(scope, receive, send):
    if scope["type"] == "lifespan":
        return await _lifespan(scope, receive, send)
    if scope["type"] in ("http", "websocket") and panel.handles(scope):
        return await panel.app(scope, receive, send)
    return await site(scope, receive, send)
