#!/usr/bin/env python3
"""BlackDemon Node Agent — управляет Xray на ноде по командам панели.

* Только стандартная библиотека Python 3.8+, без Docker.
* Канал с панелью — взаимный TLS 1.3: принимаются только запросы с сертификатом CA панели.
* Клиенты добавляются/удаляются «на горячую» через API Xray (без обрыва соединений);
  если меняются сами инбаунды — проверка `xray run -test` и перезапуск.
* Учёт трафика по пользователям (StatsService), сведения о системе, логи Xray.
"""
import copy
import hashlib
import json
import os
import signal
import ssl
import subprocess
import sys
import tempfile
import threading
import time
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

CONF_PATH = os.environ.get("BD_AGENT_CONF", "/opt/bd-node/agent.json")
CONF = json.load(open(CONF_PATH))
WORK = CONF.get("work_dir", "/opt/bd-node")
XRAY = CONF.get("xray_bin", WORK + "/bin/xray")
XRAY_CFG = WORK + "/xray.json"
API = "127.0.0.1:10085"
ENV = dict(os.environ, XRAY_LOCATION_ASSET=CONF.get("asset_dir", WORK + "/bin"))
STARTED = time.time()


def log(msg):
    sys.stdout.write(time.strftime("%Y-%m-%d %H:%M:%S ") + msg + "\n")
    sys.stdout.flush()


def run(args, timeout=20):
    p = subprocess.run(args, capture_output=True, text=True, timeout=timeout, env=ENV)
    return p.returncode, (p.stdout or "") + (p.stderr or "")


# ======================================================================== Xray
class Xray:
    def __init__(self):
        self.proc = None
        self.lock = threading.RLock()
        self.logs = deque(maxlen=600)
        self.want = os.path.exists(XRAY_CFG)
        self.skeleton = None
        self.clients = {}
        self.restarts = 0
        self.version = self._version()
        if self.want:
            try:
                cfg = json.load(open(XRAY_CFG))
                self.skeleton, self.clients = split(cfg)
            except Exception:
                pass
        threading.Thread(target=self._watchdog, daemon=True).start()

    def _version(self):
        try:
            _, out = run([XRAY, "version"], 10)
            return out.split()[1] if out.startswith("Xray") else out.strip()[:40]
        except Exception:
            return None

    def running(self):
        return self.proc is not None and self.proc.poll() is None

    def start(self):
        with self.lock:
            if self.running() or not os.path.exists(XRAY_CFG):
                return
            self.proc = subprocess.Popen([XRAY, "run", "-c", XRAY_CFG], stdout=subprocess.PIPE,
                                         stderr=subprocess.STDOUT, text=True, env=ENV)
            threading.Thread(target=self._reader, args=(self.proc,), daemon=True).start()
            log("xray started pid=%s" % self.proc.pid)

    def stop(self):
        with self.lock:
            if self.running():
                self.proc.terminate()
                try:
                    self.proc.wait(8)
                except subprocess.TimeoutExpired:
                    self.proc.kill()
            self.proc = None

    def restart(self):
        with self.lock:
            self.stop()
            time.sleep(0.3)
            self.start()
            self.restarts += 1

    def _reader(self, proc):
        for line in proc.stdout:
            self.logs.append(line.rstrip())

    def _watchdog(self):
        delay = 2
        while True:
            time.sleep(delay)
            if self.want and not self.running():
                log("xray не работает — перезапуск")
                self.start()
                delay = min(delay * 2, 60)
            else:
                delay = 2

    # ------------------------------------------------------------ применение конфига
    def apply(self, cfg):
        skel, clients = split(cfg)
        with self.lock:
            if self.running() and skel == self.skeleton:
                ok, detail = self._hot_update(cfg, clients)
                if ok:
                    atomic_write(XRAY_CFG, cfg)
                    self.clients = clients
                    return "hot", detail
                log("горячее обновление не удалось (%s) — перезапуск" % detail)
            fd, tmp = tempfile.mkstemp(suffix=".json", dir=WORK)
            with os.fdopen(fd, "w") as f:
                json.dump(cfg, f)
            rc, out = run([XRAY, "run", "-test", "-c", tmp], 30)
            if rc != 0:
                os.unlink(tmp)
                raise ValueError("xray -test: " + out[-800:])
            os.replace(tmp, XRAY_CFG)
            os.chmod(XRAY_CFG, 0o600)
            self.skeleton, self.clients, self.want = skel, clients, True
            self.restart()
            return "restart", "ok"

    def _hot_update(self, cfg, new_clients):
        changed = 0
        for tag, new in new_clients.items():
            old = self.clients.get(tag, {})
            removed = [e for e in old if e not in new or old[e] != new[e]]
            added = [new[e] for e in new if e not in old or old[e] != new[e]]
            if removed:
                for i in range(0, len(removed), 200):
                    rc, out = run([XRAY, "api", "rmu", "--server=" + API, "-tag=" + tag] + removed[i:i + 200])
                    if rc != 0:
                        return False, "rmu: " + out[-200:]
            if added:
                ib = next(copy.deepcopy(x) for x in cfg["inbounds"] if x.get("tag") == tag)
                ib["settings"]["clients"] = added
                fd, tmp = tempfile.mkstemp(suffix=".json", dir=WORK)
                with os.fdopen(fd, "w") as f:
                    json.dump({"inbounds": [ib]}, f)
                rc, out = run([XRAY, "api", "adu", "--server=" + API, tmp])
                os.unlink(tmp)
                if rc != 0:
                    return False, "adu: " + out[-200:]
            changed += len(removed) + len(added)
        return True, "%d изменений" % changed


def split(cfg):
    """Конфиг без клиентов (скелет) + клиенты по тегам инбаундов."""
    skel = copy.deepcopy(cfg)
    clients = {}
    for ib in skel.get("inbounds", []):
        cl = (ib.get("settings") or {}).pop("clients", None)
        if cl is not None:
            clients[ib.get("tag")] = {c.get("email"): c for c in cl}
    return hashlib.sha256(json.dumps(skel, sort_keys=True).encode()).hexdigest(), clients


def atomic_write(path, obj):
    fd, tmp = tempfile.mkstemp(suffix=".json", dir=os.path.dirname(path))
    with os.fdopen(fd, "w") as f:
        json.dump(obj, f)
    os.chmod(tmp, 0o600)
    os.replace(tmp, path)


# ======================================================================== статистика
class Stats:
    def __init__(self, xray):
        self.xray = xray
        self.acc = {}
        self.lock = threading.Lock()
        threading.Thread(target=self._loop, daemon=True).start()

    def _loop(self):
        while True:
            time.sleep(10)
            if self.xray.running():
                try:
                    self.collect()
                except Exception as e:  # noqa: BLE001
                    log("stats: %s" % e)

    def collect(self):
        rc, out = run([XRAY, "api", "statsquery", "--server=" + API, "-pattern", "user>>>", "-reset"])
        if rc != 0:
            return
        data = json.loads(out or "{}")
        with self.lock:
            for s in data.get("stat") or []:
                parts = s.get("name", "").split(">>>")
                if len(parts) != 4:
                    continue
                v = int(s.get("value") or 0)
                if not v:
                    continue
                d = self.acc.setdefault(parts[1], {"up": 0, "down": 0})
                d["up" if parts[3] == "uplink" else "down"] += v

    def take(self, reset):
        if self.xray.running():
            try:
                self.collect()
            except Exception:  # noqa: BLE001
                pass
        with self.lock:
            out = self.acc
            if reset:
                self.acc = {}
            return out


def system_info():
    info = {"uptime": int(float(open("/proc/uptime").read().split()[0])), "agentUptime": int(time.time() - STARTED),
            "load": os.getloadavg(), "cpus": os.cpu_count()}
    mem = {}
    for line in open("/proc/meminfo"):
        k, v = line.split(":", 1)
        mem[k] = int(v.split()[0]) * 1024
    info["memTotal"], info["memAvailable"] = mem.get("MemTotal", 0), mem.get("MemAvailable", 0)
    rx = tx = 0
    for line in open("/proc/net/dev").readlines()[2:]:
        name, data = line.split(":", 1)
        if name.strip() in ("lo",) or name.strip().startswith(("docker", "veth", "br-")):
            continue
        f = data.split()
        rx, tx = rx + int(f[0]), tx + int(f[8])
    info["netRx"], info["netTx"] = rx, tx
    st = os.statvfs("/")
    info["diskFree"], info["diskTotal"] = st.f_bavail * st.f_frsize, st.f_blocks * st.f_frsize
    return info


# ======================================================================== HTTP
XR = None
ST = None


class Handler(BaseHTTPRequestHandler):
    server_version = "nginx"
    sys_version = ""
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    def _send(self, code, obj):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _body(self):
        n = int(self.headers.get("Content-Length") or 0)
        if n > 30 * 1024 * 1024:
            raise ValueError("слишком большой запрос")
        return json.loads(self.rfile.read(n) or b"{}")

    def do_GET(self):
        u = urlparse(self.path)
        if u.path == "/health":
            return self._send(200, {"ok": True, "xray_running": XR.running(), "xray_version": XR.version})
        if u.path == "/stats":
            reset = parse_qs(u.query).get("reset", ["0"])[0] == "1"
            return self._send(200, {"traffic": ST.take(reset), "system": system_info(),
                                    "xray_running": XR.running(), "xray_version": XR.version,
                                    "restarts": XR.restarts})
        if u.path == "/logs":
            return self._send(200, {"lines": list(XR.logs)[-300:]})
        self._send(404, {"error": "not found"})

    def do_POST(self):
        try:
            if self.path == "/config":
                b = self._body()
                mode, detail = XR.apply(b["config"])
                return self._send(200, {"ok": True, "mode": mode, "detail": detail})
            if self.path == "/restart":
                XR.restart()
                return self._send(200, {"ok": True})
            self._send(404, {"error": "not found"})
        except ValueError as e:
            self._send(400, {"error": str(e)})
        except Exception as e:  # noqa: BLE001
            self._send(500, {"error": str(e)})


def main():
    global XR, ST
    XR = Xray()
    ST = Stats(XR)
    XR.start()
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_3
    ctx.load_cert_chain(CONF["cert"], CONF["key"])
    ctx.load_verify_locations(CONF["ca"])
    ctx.verify_mode = ssl.CERT_REQUIRED
    srv = ThreadingHTTPServer(("0.0.0.0", int(CONF.get("port", 2222))), Handler)
    srv.socket = ctx.wrap_socket(srv.socket, server_side=True)

    def bye(*_):
        XR.want = False
        XR.stop()
        os._exit(0)

    signal.signal(signal.SIGTERM, bye)
    signal.signal(signal.SIGINT, bye)
    log("BlackDemon agent слушает :%s" % CONF.get("port", 2222))
    srv.serve_forever()


if __name__ == "__main__":
    main()
