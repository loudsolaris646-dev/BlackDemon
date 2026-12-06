"""
Запуск MTProto-прокси с конфигом, который ведёт бот (/data/mtproxy/config.py).
Бот добавляет/убирает пользователей — здесь это подхватывается без перезапуска (SIGUSR2),
подключённые клиенты не обрываются.
"""
import hashlib
import os
import signal
import subprocess
import sys
import time

CONF = os.environ.get("MTPROXY_CONF", "/data/mtproxy/config.py")
LOG = os.path.join(os.path.dirname(CONF), "proxy.log")   # бот показывает хвост админу: /proxy check


def start():
    # лог в файл (бот читает его для диагностики); больше 1 МБ — начинаем заново
    try:
        if os.path.getsize(LOG) > 1_000_000:
            os.replace(LOG, LOG + ".1")
    except OSError:
        pass
    log = open(LOG, "a", buffering=1)
    log.write(time.strftime("\n=== запуск %Y-%m-%d %H:%M:%S ===\n"))
    return subprocess.Popen([sys.executable, "-u", "/mtp/mtprotoproxy.py", CONF], stdout=log, stderr=subprocess.STDOUT)


def digest() -> str:
    try:
        with open(CONF, "rb") as f:
            return hashlib.sha256(f.read()).hexdigest()
    except OSError:
        return ""


def main():
    print("ждём конфиг от бота:", CONF, flush=True)
    while not digest():
        time.sleep(3)
    cur = digest()
    p = start()
    signal.signal(signal.SIGTERM, lambda *_: (p.terminate(), sys.exit(0)))
    while True:
        time.sleep(5)
        if p.poll() is not None:
            print("прокси остановился (код %s) — перезапуск" % p.returncode, flush=True)
            time.sleep(2)
            p = start()
            cur = digest()
            continue
        d = digest()
        if d and d != cur:
            cur = d
            p.send_signal(signal.SIGUSR2)
            print("конфиг обновлён — перечитан без обрыва соединений", flush=True)


if __name__ == "__main__":
    main()
