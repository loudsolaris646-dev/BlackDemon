"""Резервные копии сервиса: база (клиенты, ноды, оплаты, аккаунты), ключи панели (CA, SSH), тарифы, прокси.
Файлы релизов (APK, прошивки, Xray) не входят — они есть у тебя в сборках. Каждый день в 04:00 — автоматически
(хранятся 14 последних), вручную — в панели «Сервер VDS». Восстановление — docs: INSTALL.md, «Восстановление»."""
import asyncio
import logging
import re
import sqlite3
import tarfile
import tempfile
import time
from pathlib import Path

from .. import config as sc
from . import db

log = logging.getLogger("bd.backup")
DIR = sc.DATA_DIR / "backups"
KEEP = 14
INCLUDE = ["panel", "plans.json", "mtproxy", "service_bot.token", "releases/channels.json"]


def list_backups() -> list[dict]:
    if not DIR.exists():
        return []
    return [{"name": f.name, "size": f.stat().st_size, "at": int(f.stat().st_mtime)}
            for f in sorted(DIR.glob("blackdemon-*.tar.gz"), reverse=True)]


def path(name: str) -> Path | None:
    if not re.fullmatch(r"blackdemon-[0-9-]+-(auto|manual)\.tar\.gz", name or ""):
        return None
    f = DIR / name
    return f if f.is_file() else None


def create(kind: str = "manual") -> str:
    DIR.mkdir(parents=True, exist_ok=True)
    name = f"blackdemon-{time.strftime('%Y-%m-%d-%H%M%S')}-{kind}.tar.gz"
    with tempfile.TemporaryDirectory() as tmp:
        snap = Path(tmp) / "blackdemon.db"
        src = sqlite3.connect(sc.DATA_DIR / "blackdemon.db")
        dst = sqlite3.connect(snap)
        with dst:
            src.backup(dst)                          # согласованная копия, без остановки сервиса
        src.close(); dst.close()
        with tarfile.open(DIR / name, "w:gz") as tar:
            tar.add(snap, arcname="blackdemon.db")
            for rel in INCLUDE:
                p = sc.DATA_DIR / rel
                if p.exists():
                    tar.add(p, arcname=rel, filter=lambda ti: None if "/backups" in ti.name else ti)
    for old in sorted(DIR.glob("blackdemon-*-auto.tar.gz"), reverse=True)[KEEP:]:
        old.unlink(missing_ok=True)
    log.info("резервная копия %s", name)
    return name


async def loop():
    while True:
        t = time.localtime()
        wait = ((4 - t.tm_hour) % 24) * 3600 - t.tm_min * 60 - t.tm_sec
        await asyncio.sleep(wait if wait > 60 else wait + 86400)
        if db.get_setting("auto_backup", True):
            try:
                await asyncio.to_thread(create, "auto")
            except Exception as e:  # noqa: BLE001
                log.warning("backup: %s", e)
