"""Сервисные команды:
  python -m app.cli reset-password <логин> <новый_пароль>
  python -m app.cli disable-2fa <логин>
  python -m app.cli create-admin <логин> <пароль> [owner|admin|support]
"""
import sys
import time

from . import db, security


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 1
    cmd = argv[0]
    if cmd == "reset-password" and len(argv) == 3:
        db.ex("UPDATE admins SET pw=? WHERE username=?", (security.hash_password(argv[2]), argv[1]))
        db.ex("DELETE FROM sessions WHERE admin_id=(SELECT id FROM admins WHERE username=?)", (argv[1],))
    elif cmd == "disable-2fa":
        db.ex("UPDATE admins SET totp_enabled=0, totp_secret=NULL WHERE username=?", (argv[1],))
    elif cmd == "create-admin" and len(argv) >= 3:
        role = argv[3] if len(argv) > 3 else "admin"
        db.ex("INSERT INTO admins(username,pw,role,created_at) VALUES(?,?,?,?)",
              (argv[1], security.hash_password(argv[2]), role, int(time.time())))
    else:
        print(__doc__)
        return 1
    print("OK")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
