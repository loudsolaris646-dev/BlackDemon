"""Сквозная проверка платформы BlackDemon с настоящим Xray (запускается в GitHub Actions, platform-check.yml).

Что проверяется:
  1. Панель: вход, генерация профиля (Vision + XHTTP + XHTTP packet-up на Reality), нода, клиенты.
  2. Агент ноды по mTLS: применение конфига, запуск Xray, отказ без сертификата панели.
  3. Реальные VLESS-подключения клиента Xray через КАЖДЫЙ транспорт → https://www.gstatic.com/generate_204.
  4. Горячее добавление клиента (без перезапуска Xray) и отключение клиента (его соединения перестают работать).
  5. Учёт трафика по клиенту и ноде.
  6. Подписка: base64, JSON для приложения, конфиг роутера (xray -test), лимит устройств, объявление.
  7. Сайт: API приложения (/v1/account, /v1/nodes, /v1/sync), личный кабинет, адаптер для бота.
"""
import base64
import http.client
import json
import os
import shutil
import socket
import ssl
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TMP = Path(tempfile.mkdtemp(prefix="bdtest-"))
XRAY = os.environ.get("XRAY_BIN", "/tmp/xray/xray")
ASSETS = str(Path(XRAY).parent)
os.environ.update({
    "DATA_DIR": str(TMP / "data"), "SECRET_KEY": "ci-secret-key-0123456789abcdef", "BOT_TOKEN": "1:ci",
    "ADMIN_IDS": "1", "TG_API": "http://127.0.0.1:9", "PANEL_PATH": "cp-test", "PANEL_PASSWORD": "TestPass12345",
    "SYNC_INTERVAL": "5", "DEVICE_LIMIT": "2", "YOOMONEY_WALLET": "", "AUTO_NEWS": "0",
})
sys.path.insert(0, str(ROOT))

from starlette.testclient import TestClient  # noqa: E402

from app import asgi, remna, service  # noqa: E402
from app.panel import config as pc, core, db, pki  # noqa: E402
from app.panel import templates_lib as tl  # noqa: E402

FAILS = []
procs = []


def check(name, cond, detail=""):
    print(("✅ " if cond else "❌ ") + name + (f" — {detail}" if detail else ""), flush=True)
    if not cond:
        FAILS.append(name)


def free_port():
    s = socket.socket(); s.bind(("127.0.0.1", 0)); p = s.getsockname()[1]; s.close()
    return p


def agent_call(path, method="GET"):
    ctx = pki.client_context()
    c = http.client.HTTPSConnection("127.0.0.1", AGENT_PORT, context=ctx, timeout=15)
    c.request(method, path)
    r = c.getresponse()
    return json.loads(r.read() or b"{}")


def curl_via(cfg: dict, tag: str) -> bool:
    """Поднять клиентский Xray с конфигом и пройти через него на generate_204."""
    port = free_port()
    cfg = json.loads(json.dumps(cfg))
    cfg["inbounds"] = [{"tag": "socks", "listen": "127.0.0.1", "port": port, "protocol": "socks", "settings": {"udp": False}}]
    cfg["log"] = {"loglevel": "warning"}
    f = TMP / f"client-{tag}.json"
    f.write_text(json.dumps(cfg))
    p = subprocess.Popen([XRAY, "run", "-c", str(f)], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                         env={**os.environ, "XRAY_LOCATION_ASSET": ASSETS}, text=True)
    try:
        time.sleep(1.5)
        ok = False
        for _ in range(4):
            r = subprocess.run(["curl", "-s", "-o", "/dev/null", "-w", "%{http_code}", "--max-time", "12",
                                "--socks5-hostname", f"127.0.0.1:{port}", "https://www.gstatic.com/generate_204"],
                               capture_output=True, text=True)
            if r.stdout.strip() == "204":
                ok = True
                break
            time.sleep(1.5)
        return ok
    finally:
        p.terminate()
        try:
            out = p.communicate(timeout=5)[0]
        except subprocess.TimeoutExpired:
            p.kill(); out = ""
        if out and "--verbose" in sys.argv:
            print(out[-1500:])


# ------------------------------------------------------------------ агент ноды с настоящим Xray
pki.ensure_ca()
AGENT_PORT = free_port()
NODE = TMP / "node"
(NODE / "bin").mkdir(parents=True)
for f in Path(ASSETS).iterdir():
    if f.name in ("xray", "geoip.dat", "geosite.dat"):
        shutil.copy(f, NODE / "bin" / f.name)
key, crt = pki.issue("node-ci", ["127.0.0.1"])
(NODE / "node.key").write_bytes(key); (NODE / "node.crt").write_bytes(crt)
(NODE / "ca.crt").write_bytes(pki.CA_CRT.read_bytes())
(NODE / "agent.json").write_text(json.dumps({"port": AGENT_PORT, "ca": str(NODE / "ca.crt"), "cert": str(NODE / "node.crt"),
                                             "key": str(NODE / "node.key"), "work_dir": str(NODE)}))
agent = subprocess.Popen([sys.executable, str(ROOT / "app/panel/node/agent.py")],
                         env={**os.environ, "BD_AGENT_CONF": str(NODE / "agent.json")},
                         stdout=open(TMP / "agent.log", "w"), stderr=subprocess.STDOUT)
procs.append(agent)
time.sleep(1.5)
h = agent_call("/health")
check("агент запущен, Xray найден", bool(h.get("xray_version")), h.get("xray_version"))
try:
    bad = ssl.create_default_context(cafile=str(pki.CA_CRT))
    c = http.client.HTTPSConnection("127.0.0.1", AGENT_PORT, context=bad, timeout=5)
    c.request("GET", "/health"); c.getresponse().read()
    check("агент отклоняет запрос без сертификата панели", False)
except (ssl.SSLError, ConnectionError, OSError):
    check("агент отклоняет запрос без сертификата панели", True)

P_VISION, P_XHTTP, P_GRPC = free_port(), free_port(), free_port()
P = pc.PANEL_PATH + "/api/"
H = {"X-BD-CSRF": "1"}

with TestClient(asgi.app, base_url="https://testserver") as cl:
    # ------------------------------------------------------------- панель
    check("страница панели", cl.get(pc.PANEL_PATH + "/").status_code == 200)
    check("чужой путь — пустой 404", cl.get("/control/").status_code in (404, 200) and cl.get("/wp-admin").status_code == 404)
    r = cl.post(P + "auth/login", json={"username": "owner", "password": "TestPass12345"})
    check("вход владельца", r.status_code == 200, r.text[:100])
    check("неверный пароль отклонён", cl.post(P + "auth/login", json={"username": "owner", "password": "x"}).status_code == 401)
    import asyncio
    try:
        asyncio.run(remna.create_user("early", 3, 999))
        check("до переезда бот не заводит клиентов", False)
    except remna.RemnaError:
        check("до переезда бот не заводит клиентов", True)
    check("состояние переезда", cl.get(P + "import/state").json()["ready"] is False)
    r = cl.post(P + "templates/build", headers=H, json={"template": "mobile-max", "params": {
        "sni": "dl.google.com", "port_tcp": P_VISION, "port_xhttp": P_XHTTP, "port_up": P_GRPC}})
    check("генерация профиля MAX", r.status_code == 200)
    prof_cfg = r.json()["config"]
    pid = cl.post(P + "profiles", headers=H, json={"name": "CI MAX", "config": prof_cfg}).json()["id"]
    r = cl.post(P + "nodes", headers=H, json={"name": "Германия", "country": "DE", "address": "127.0.0.1",
                                             "host": "127.0.0.1", "agent_port": AGENT_PORT, "profile_id": pid})
    check("нода добавлена", r.status_code == 200, r.text[:100])
    db.ex("UPDATE nodes SET installed=1")       # установка по SSH в CI не нужна — агент уже запущен
    alice = cl.post(P + "users", headers=H, json={"username": "alice", "days": 30, "telegram_id": 777}).json()
    check("клиент создан", alice.get("status") == "ACTIVE")

    r = cl.post(P + "sync", headers=H)
    check("синхронизация", r.status_code == 200, r.text[:200])
    nodes = cl.get(P + "nodes").json()
    check("нода онлайн, Xray запущен", nodes[0]["online"] == 1 and nodes[0]["xray_version"],
          f"ping {nodes[0]['ping_ms']} мс, ошибка {nodes[0]['last_error']}")
    st = agent_call("/stats")
    check("Xray на ноде работает", st.get("xray_running") is True)

    # ------------------------------------------------------------- реальные подключения по каждому транспорту
    u = db.one("SELECT * FROM users WHERE username='alice'")
    eps = tl.profile_endpoints({"inbounds": core.node_inbounds(db.one("SELECT * FROM nodes"))})
    node = {"name": "DE", "address": "127.0.0.1"}
    for ep in eps:
        cfg = tl.client_config([(node, [ep])], u["vless_uuid"], "mobile", {"block_ads": False})
        check(f"VLESS Reality {ep['label']} — реальное подключение", curl_via(cfg, ep["label"]))
    full = tl.client_config([(node, eps)], u["vless_uuid"], "mobile")
    check("мобильный конфиг (балансировка leastPing) — подключение", curl_via(full, "balanced"))

    # ------------------------------------------------------------- подписка
    sub_h = {"user-agent": "BlackDemon/1.0 (Android)", "x-hwid": "dev-1", "x-device-os": "Android",
             "x-ver-os": "14", "x-device-model": "Pixel 8"}
    r = cl.get(f"/sub/{u['short_uuid']}", headers=sub_h)
    links = base64.b64decode(r.text).decode().splitlines() if r.status_code == 200 else []
    check("подписка base64: 3 ссылки", len(links) == 3, f"{r.status_code} {len(links)}")
    check("заголовок subscription-userinfo", "expire=" in r.headers.get("subscription-userinfo", ""))
    check("ссылки с флагом страны", all("%F0%9F%87%A9%F0%9F%87%AA" in l for l in links))
    r = cl.get(f"/sub/{u['short_uuid']}", headers={**sub_h, "accept": "text/html", "user-agent": "Mozilla/5.0"})
    check("страница подписки в браузере", r.status_code == 200 and "BLACK" in r.text)
    r = cl.get(f"/sub/{u['short_uuid']}/json", headers=sub_h)
    check("JSON-конфиг для приложения", r.status_code == 200 and r.json().get("routing", {}).get("balancers"))
    r = cl.get(f"/sub/{u['short_uuid']}/router", headers=sub_h)
    rf = TMP / "router.json"; rf.write_text(r.text)
    t = subprocess.run([XRAY, "run", "-test", "-c", str(rf)], capture_output=True, text=True,
                       env={**os.environ, "XRAY_LOCATION_ASSET": ASSETS})
    check("конфиг роутера принят Xray (-test)", r.status_code == 200 and t.returncode == 0, (t.stdout + t.stderr)[-300:])
    # ни один конфиг платформы не должен использовать устаревших полей Xray
    node_cfg = core.build_node_config(db.one("SELECT * FROM nodes"), core.active_users())
    for name, c in (("сервер ноды", node_cfg), ("роутер", json.loads(rf.read_text())),
                    ("приложение", cl.get(f"/sub/{u['short_uuid']}/json", headers=sub_h).json())):
        f = TMP / f"dep-{len(name)}.json"; f.write_text(json.dumps(c))
        t = subprocess.run([XRAY, "run", "-test", "-c", str(f)], capture_output=True, text=True,
                           env={**os.environ, "XRAY_LOCATION_ASSET": ASSETS})
        out = t.stdout + t.stderr
        check(f"конфиг «{name}» без устаревших полей Xray", t.returncode == 0 and "deprecated" not in out.lower(),
              " | ".join(l[l.find("]") + 1:][:160] for l in out.splitlines() if "deprecat" in l.lower()) or "ok")
    # лимит устройств (DEVICE_LIMIT=2)
    cl.get(f"/sub/{u['short_uuid']}", headers={**sub_h, "x-hwid": "dev-2", "x-device-os": "BlackDemon Router",
                                                "x-ver-os": "24.10.1.57", "user-agent": "v2rayN/7.10 BlackDemonRouter"})
    r = cl.get(f"/sub/{u['short_uuid']}", headers={**sub_h, "x-hwid": "dev-3"})
    check("третье устройство сверх лимита — без серверов", r.status_code == 200 and r.text == "")
    ann = base64.b64decode(r.headers.get("announce", "base64:").split(":", 1)[1] or b"").decode()
    check("объяснение в заголовке announce", "лимит устройств" in ann, ann)
    check("устройства видны боту", len(__import__("asyncio").run(remna.devices(u["id"]))) == 2)

    # ------------------------------------------------------------- API приложения и кабинет (сайт)
    r = cl.get("/v1/account", headers={"x-sub-id": u["short_uuid"], "host": "api.layersync.online"})
    acc = r.json() if r.status_code == 200 else {}
    check("API приложения /v1/account", acc.get("status") == "ACTIVE" and acc.get("cabinet", {}).get("login"),
          f"{r.status_code}")
    check("в /v1/account два устройства", len(acc.get("devices", [])) == 2)
    r = cl.get("/v1/nodes", headers={"host": "api.layersync.online"})
    check("API приложения /v1/nodes: Германия доступна",
          any(c["country"] == "DE" and c["available"] for c in r.json().get("countries", [])), r.text[:200])
    check("API приложения /v1/sync", cl.get("/v1/sync", headers={"x-sub-id": u["short_uuid"]}).json().get("status") == "ACTIVE")
    login, pw = acc["cabinet"]["login"], acc["cabinet"]["password"]
    r = cl.post("/cabinet/login", data={"login": login, "password": pw}, follow_redirects=False)
    check("вход в личный кабинет", r.status_code == 303 and "bd_session" in r.headers.get("set-cookie", ""))
    r = cl.get("/cabinet")
    check("личный кабинет открывается", r.status_code == 200 and u["short_uuid"] in r.text)

    # ------------------------------------------------------------- горячие изменения клиентов
    restarts = agent_call("/stats").get("restarts")
    bob = cl.post(P + "users", headers=H, json={"username": "bob", "days": 7}).json()
    cl.post(P + "sync", headers=H)
    ub = db.one("SELECT * FROM users WHERE username='bob'")
    ok_bob = curl_via(tl.client_config([(node, eps)], ub["vless_uuid"], "mobile"), "bob")
    check("новый клиент подключается сразу", ok_bob)
    check("…без перезапуска Xray (горячее добавление)", agent_call("/stats").get("restarts") == restarts)
    cl.post(P + f"users/{u['id']}/action", headers=H, json={"action": "disable"})
    cl.post(P + "sync", headers=H)
    check("отключённый клиент больше не подключается",
          not curl_via(tl.client_config([(node, eps)], u["vless_uuid"], "mobile"), "alice-off"))
    r = cl.get(f"/sub/{u['short_uuid']}", headers=sub_h)
    check("подписка отключённого клиента пустая с объяснением", r.text == "" and r.headers.get("announce"))
    cl.post(P + f"users/{u['id']}/action", headers=H, json={"action": "enable"})

    # ------------------------------------------------------------- трафик
    time.sleep(11)
    cl.post(P + "sync", headers=H)
    used_b = db.one("SELECT used_bytes FROM users WHERE username='bob'")["used_bytes"]
    used_a = db.one("SELECT lifetime_bytes FROM users WHERE username='alice'")["lifetime_bytes"]
    check("трафик клиентов учтён", used_a > 0 and used_b > 0, f"alice {used_a} Б, bob {used_b} Б")
    d = cl.get(P + "dashboard").json()
    check("трафик ноды и дневная статистика", d["nodes"][0]["used_bytes"] > 0 and d["traffic"], str(d["traffic"]))

    # ------------------------------------------------------------- бот (адаптер) и прочие разделы
    new = asyncio.run(remna.create_user("tg888", 3, 888))
    check("после запуска бот заводит клиентов (пробный период)", new and new["status"] == "ACTIVE" and remna.days_left(new) >= 2)
    ru = asyncio.run(remna.users_by_tg(777))
    check("бот находит клиента по Telegram ID", ru and ru[0]["shortUuid"] == u["short_uuid"])
    ru2 = asyncio.run(remna.extend(ru[0], 30))
    check("продление из бота", remna.days_left(ru2) >= 59)
    for page in ("payments", "releases", "notices", "settings", "profiles", "audit", "admins"):
        check(f"раздел панели «{page}»", cl.get(P + page).status_code == 200)
    r = cl.post(P + "notices", headers=H, json={"title": "Тест", "body": "Привет", "level": "info"})
    check("уведомление в приложение", r.status_code == 200 and
          cl.get("/v1/notifications?since_id=0").json()["items"][-1]["title"] == "Тест")
    cl.post(P + "announce", headers=H, json={"text": "Плановые работы в 03:00"})
    r = cl.get(f"/sub/{u['short_uuid']}", headers=sub_h)
    check("объявление в подписке", "Плановые" in base64.b64decode(r.headers["announce"][7:]).decode())

for p in procs:
    p.terminate()
subprocess.run(["pkill", "-f", str(NODE / "bin" / "xray")], check=False)
print("\nЛог агента:\n" + (TMP / "agent.log").read_text()[-1500:])
print(f"\nИтог: {'всё прошло' if not FAILS else 'ошибок: ' + str(len(FAILS))}")
sys.exit(1 if FAILS else 0)
