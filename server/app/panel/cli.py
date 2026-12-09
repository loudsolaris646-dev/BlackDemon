"""Сервисные команды панели (на VDS: docker compose exec web python -m app.panel.cli …)

  reset-password <логин> <новый_пароль>     сбросить пароль админа (и его сессии)
  disable-2fa <логин>                         отключить 2FA админу
  create-admin <логин> <пароль> [owner|admin|support]
  import-remnawave <url> <api-токен> ["X-Api-Key: …; Cookie: k=v"]
                                              перенести клиентов, ноды и профили из Remnawave.
                                              Запускай ДО переключения DNS srv-data-sync.pro на этот VDS —
                                              пока домен ещё ведёт на сервер Remnawave.
  backup                                      сделать резервную копию сейчас (data/backups)
  restore <файл.tar.gz>                       восстановить из копии. Сначала: docker compose stop web bot,
                                              затем: docker compose run --rm web python -m app.panel.cli restore /data/backups/…
"""
import asyncio
import shutil
import sys
import tarfile
import time
from pathlib import Path

from .. import config as sc
from . import db, security


def _import(url: str, token: str, extra: str = "") -> int:
    from . import importer, installer
    jid = installer.new_job("import", url, "cli")
    asyncio.run(importer.run_import(jid, url, token, extra, True, True, True))
    j = installer.job_view(jid)
    print(j["log"])
    return 0 if j["status"] == "ok" else 1


def _restore(file: str) -> int:
    src = Path(file)
    if not src.is_file():
        print(f"нет файла {src}")
        return 1
    stamp = time.strftime("%Y%m%d-%H%M%S")
    dbf = sc.DATA_DIR / "blackdemon.db"
    if dbf.exists():
        shutil.copy2(dbf, sc.DATA_DIR / f"blackdemon.db.before-restore-{stamp}")
    with tarfile.open(src, "r:gz") as tar:
        for m in tar.getmembers():
            if m.name.startswith("/") or ".." in Path(m.name).parts:
                print(f"пропущен подозрительный путь {m.name}")
                continue
            tar.extract(m, sc.DATA_DIR, filter="data")
    for suffix in ("-wal", "-shm"):
        (sc.DATA_DIR / f"blackdemon.db{suffix}").unlink(missing_ok=True)
    print(f"✔ Восстановлено из {src.name}. Прежняя база сохранена как blackdemon.db.before-restore-{stamp}.\n"
          "Запусти сервис: docker compose up -d")
    return 0


def main(argv):
    if not argv:
        print(__doc__)
        return 1
    cmd, args = argv[0], argv[1:]
    if cmd == "reset-password" and len(args) == 2:
        db.ex("UPDATE admins SET pw=? WHERE username=?", (security.hash_password(args[1]), args[0]))
        db.ex("DELETE FROM sessions WHERE admin_id=(SELECT id FROM admins WHERE username=?)", (args[0],))
    elif cmd == "disable-2fa" and len(args) == 1:
        db.ex("UPDATE admins SET totp_enabled=0, totp_secret=NULL WHERE username=?", (args[0],))
    elif cmd == "create-admin" and len(args) >= 2:
        db.ex("INSERT INTO admins(username,pw,role,created_at) VALUES(?,?,?,?)",
              (args[0], security.hash_password(args[1]), args[2] if len(args) > 2 else "admin", int(time.time())))
    elif cmd == "import-remnawave" and len(args) >= 2:
        return _import(args[0], args[1], args[2] if len(args) > 2 else "")
    elif cmd == "backup":
        from . import backups
        print(backups.create("manual"))
    elif cmd == "restore" and len(args) == 1:
        return _restore(args[0])
    else:
        print(__doc__)
        return 1
    print("OK")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
