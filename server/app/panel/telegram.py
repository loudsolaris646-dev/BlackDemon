"""Алерты админам: от служебного бота сообщества (если подключён) или от клиентского бота."""
import logging

from . import db

log = logging.getLogger("bd.panel.alert")


async def alert(text: str) -> bool:
    if not db.get_setting("alerts_enabled", True):
        return False
    from .. import config as sc, service  # отложенный импорт: service → remna → panel
    if not sc.ADMIN_IDS:
        return False
    ok = False
    try:
        async with service.as_bot(service.service_token() or None):
            for admin in sc.ADMIN_IDS:
                r = await service.tg_send(admin, f"🛡 <b>BlackDemon Control</b>\n{text}")
                ok = ok or bool(r and r.get("ok"))
    except Exception as e:  # noqa: BLE001
        log.warning("alert: %s", e)
    return ok
