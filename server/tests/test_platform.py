"""Сквозная проверка платформы BlackDemon с настоящим Xray (запускается в GitHub Actions, platform-check.yml).

Что проверяется:
  1. Панель: вход, генерация профиля (Vision + XHTTP + XHTTP packet-up на Reality), нода, клиенты.
  2. Агент ноды по mTLS: применение конфига, запуск Xray, отказ без сертификата панели.
  3. Реальные VLESS-подключения клиента Xray через КАЖДЫЙ транспорт → https://www.gstatic.com/generate_204.
  4. Горячее добавление клиента (без перезапуска Xray) и отключение клиента (его соединения перестают работать).
  5. Учёт трафика по клиенту и ноде.
  6. Подписка: base64, JSON для приложения, конфиг роутера (xray -test), лимит устройств, объявление.
  7. Сайт: API приложения (/v1/account, /v1/nodes, /v1/sync), личный кабинет, адаптер для бота.
  8. Свой сервис обновлений (без GitHub): APK (подпись, бета → всем, чужой ключ отклоняется), прошивка роутера,
     ядро Xray для нод и сборки прошивки, перенос старой версии, запрос обновления сервера.
  9. Маскировка ноды под свой сайт: nginx + Reality → свой сайт, SNI = домен ноды, посторонние видят сайт.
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
    "ADMIN_IDS": "1", "TG_API": "http://127.0.0.1:9", "PANEL_PATH": "", "PANEL_PASSWORD": "TestPass12345",
    "SYNC_INTERVAL": "5", "DEVICE_LIMIT": "2", "YOOMONEY_WALLET": "", "AUTO_NEWS": "0",
    "RELEASE_TOKEN": "rt-test-token", "GITHUB_WEBHOOK_SECRET": "gh-hook-secret", "UPDATE_BRANCH": "platform",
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


def make_apk(path: Path, cn: str, payload: bytes = b"") -> Path:
    """APK, подписанный схемой v1 (PKCS#7), своим ключом cn — для проверки сервиса обновлений."""
    import datetime as dt
    import zipfile
    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import rsa
    from cryptography.hazmat.primitives.serialization import pkcs7
    from cryptography.x509.oid import NameOID
    k = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, cn)])
    now = dt.datetime.now(dt.timezone.utc)
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(k.public_key())
            .serial_number(1).not_valid_before(now).not_valid_after(now + dt.timedelta(days=30)).sign(k, hashes.SHA256()))
    sig = pkcs7.PKCS7SignatureBuilder().set_data(b"BlackDemon").add_signer(cert, k, hashes.SHA256()).sign(
        serialization.Encoding.DER, [pkcs7.PKCS7Options.DetachedSignature])
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("AndroidManifest.xml", b"\x03\x00" + payload)
        z.writestr("classes.dex", os.urandom(2048))
        z.writestr("META-INF/CERT.RSA", sig)
    return path


KEY_A, KEY_B = "BlackDemon", "Someone else"
# «старая» версия, которую сервер раньше зеркалировал с GitHub — должна подхватиться сама
legacy = TMP / "data" / "apk"
legacy.mkdir(parents=True, exist_ok=True)
_cert_key = {}


def apk_with_key(path, key_name):
    # один и тот же ключ для KEY_A: генерируем один раз и копируем подпись
    if key_name not in _cert_key:
        make_apk(path, key_name)
        import zipfile
        with zipfile.ZipFile(path) as z:
            _cert_key[key_name] = z.read("META-INF/CERT.RSA")
        return path
    import zipfile
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("AndroidManifest.xml", b"\x03\x00" + os.urandom(16))
        z.writestr("classes.dex", os.urandom(2048))
        z.writestr("META-INF/CERT.RSA", _cert_key[key_name])
    return path


apk_with_key(legacy / "BlackDemon.apk", KEY_A)
import hashlib as _h  # noqa: E402
(legacy / "latest.json").write_text(json.dumps({"versionCode": 99, "versionName": "0.7.99b", "mandatory": False,
    "sha256": _h.sha256((legacy / "BlackDemon.apk").read_bytes()).hexdigest(), "changelog": "старая"}))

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

SITE, API = "https://blackdemon.online", "https://api.layersync.online"
APPU, RTU = "https://app.blackdemon.online", "https://router.blackdemon.online"

with TestClient(asgi.app, base_url="https://srv-data-sync.pro") as cl:
    # ------------------------------------------------------------- панель
    check("панель на srv-data-sync.pro", cl.get("/").status_code == 200 and "BLACKDEMON" in cl.get("/").text)
    check("на домене панели всё прочее — пустой 404", cl.get("/wp-admin").status_code == 404 and cl.get("/cabinet").status_code == 404)
    check("панели нет на сайте и в API", cl.get(SITE + "/api/auth/me").status_code == 404 and cl.get(API + "/").json().get("service"))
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
    r = cl.get(API + "/v1/account", headers={"x-sub-id": u["short_uuid"]})
    acc = r.json() if r.status_code == 200 else {}
    check("API приложения /v1/account", acc.get("status") == "ACTIVE" and acc.get("cabinet", {}).get("login"),
          f"{r.status_code}")
    check("в /v1/account два устройства", len(acc.get("devices", [])) == 2)
    r = cl.get(API + "/v1/nodes")
    check("API приложения /v1/nodes: Германия доступна",
          any(c["country"] == "DE" and c["available"] for c in r.json().get("countries", [])), r.text[:200])
    check("API приложения /v1/sync", cl.get(API + "/v1/sync", headers={"x-sub-id": u["short_uuid"]}).json().get("status") == "ACTIVE")
    login, pw = acc["cabinet"]["login"], acc["cabinet"]["password"]
    r = cl.post(SITE + "/cabinet/login", data={"login": login, "password": pw}, follow_redirects=False)
    check("вход в личный кабинет", r.status_code == 303 and "bd_session" in r.headers.get("set-cookie", ""))
    r = cl.get(SITE + "/cabinet")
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
    for page in ("payments", "updates", "notices", "settings", "profiles", "audit", "admins"):
        check(f"раздел панели «{page}»", cl.get(P + page).status_code == 200)
    r = cl.post(P + "notices", headers=H, json={"title": "Тест", "body": "Привет", "level": "info"})
    check("уведомление в приложение", r.status_code == 200 and
          cl.get(API + "/v1/notifications?since_id=0").json()["items"][-1]["title"] == "Тест")
    cl.post(P + "announce", headers=H, json={"text": "Плановые работы в 03:00"})
    r = cl.get(f"/sub/{u['short_uuid']}", headers=sub_h)
    check("объявление в подписке", "Плановые" in base64.b64decode(r.headers["announce"][7:]).decode())

    # ------------------------------------------------------------- свой сервис обновлений (без GitHub)
    m = cl.get(APPU + "/update/latest.json").json()
    check("старая версия с VDS подхвачена (без GitHub)", m.get("versionCode") == 99 and
          m["urls"][0].startswith(APPU + "/"), str(m)[:150])
    check("в манифесте нет ссылок на GitHub", "github" not in json.dumps(m))
    T = {"Authorization": "Bearer rt-test-token"}
    RA = API + "/v1/releases/"
    a100 = apk_with_key(TMP / "a100.apk", KEY_A)
    form = {"version_name": "0.7.100b", "version_code": "100", "changelog": "Тестовая", "channel": "beta"}
    r = cl.post(RA + "app", files={"file": ("BlackDemon-0.7.100b.apk", open(a100, "rb"))}, data=form)
    check("публикация без ключа отклонена", r.status_code == 404)
    r = cl.post(RA + "app", headers=T, files={"file": ("BlackDemon-0.7.100b.apk", open(a100, "rb"))}, data=form)
    check("публикация APK скриптом (канал beta)", r.status_code == 200, r.text[:200])
    check("бета видна в beta.json", cl.get(APPU + "/update/beta.json").json().get("versionCode") == 100)
    check("клиенты пока на прежней версии", cl.get(APPU + "/update/latest.json").json().get("versionCode") == 99)
    b = make_apk(TMP / "b101.apk", KEY_B)
    r = cl.post(RA + "app", headers=T, files={"file": ("x.apk", open(b, "rb"))},
                data={**form, "version_name": "0.7.101b", "version_code": "101"})
    check("APK с чужим ключом подписи отклонён", r.status_code == 400 and "ключ" in r.text, r.text[:150])
    r = cl.post(P + "updates/promote", headers=H, json={"kind": "app", "version": 100})
    m = cl.get(APPU + "/update/latest.json").json()
    check("«Выпустить всем» из панели", r.status_code == 200 and m.get("versionCode") == 100)
    apk = cl.get(APPU + "/downloads/blackdemon-latest.apk")
    check("APK скачивается с VDS, SHA-256 совпадает", apk.status_code == 200 and
          _h.sha256(apk.content).hexdigest() == m["sha256"])
    check("ссылки на файл версии работают", cl.get(f"{APPU}/downloads/{Path(m['url']).name}").status_code == 200)
    check("чужие пути не отдаются", cl.get(APPU + "/downloads/..%2Fchannels.json").status_code == 404)
    al = cl.get(APPU + "/.well-known/assetlinks.json").json()
    check("App Links: отпечаток release-ключа", len(al[0]["target"]["sha256_cert_fingerprints"][0]) == 95)
    # прошивка роутера — из панели
    fw = TMP / "fw"; fw.mkdir()
    (fw / "BlackDemon-Router-A-ubootmod.itb").write_bytes(os.urandom(4096))
    (fw / "BlackDemon-Router-A-stock.bin").write_bytes(os.urandom(4096))
    man = {"build": 70, "openwrt": "25.12.0", "xray": "v26", "variants": {
        "ubootmod": {"file": "BlackDemon-Router-A-ubootmod.itb", "sha256": _h.sha256((fw / "BlackDemon-Router-A-ubootmod.itb").read_bytes()).hexdigest()},
        "stock": {"file": "BlackDemon-Router-A-stock.bin", "sha256": _h.sha256((fw / "BlackDemon-Router-A-stock.bin").read_bytes()).hexdigest()}}}
    (fw / "router.json").write_text(json.dumps(man))
    r = cl.post(P + "updates/router", headers=H, data={"channel": "stable"},
                files=[("manifest", ("router.json", open(fw / "router.json", "rb"))),
                       ("files", ("BlackDemon-Router-A-ubootmod.itb", open(fw / "BlackDemon-Router-A-ubootmod.itb", "rb"))),
                       ("files", ("BlackDemon-Router-A-stock.bin", open(fw / "BlackDemon-Router-A-stock.bin", "rb")))])
    check("прошивка загружена из панели", r.status_code == 200, r.text[:200])
    rm = cl.get(RTU + "/latest.json").json()
    check("роутер видит сборку на router.blackdemon.online", rm.get("build") == 70 and
          rm["variants"]["stock"]["url"].startswith(RTU + "/fw/70/"))
    img = cl.get(RTU + "/fw/70/BlackDemon-Router-A-stock.bin")
    check("образ прошивки скачивается, SHA-256 совпадает", _h.sha256(img.content).hexdigest() == man["variants"]["stock"]["sha256"])
    check("старый формат ссылки /fw/<файл>", cl.get(RTU + "/fw/BlackDemon-Router-A-stock.bin").status_code == 200)
    # ядро Xray для нод и сборки прошивки — с VDS
    xzip = Path(os.environ.get("XRAY_ZIP", "/tmp/x.zip"))
    xv = "v" + subprocess.run([XRAY, "version"], capture_output=True, text=True).stdout.split()[1]
    r = cl.post(P + "updates/xray/upload", headers=H, data={"version": xv, "arch": "64"},
                files={"file": ("Xray-linux-64.zip", open(xzip, "rb"))})
    check("ядро Xray загружено на VDS", r.status_code == 200, r.text[:150])
    r = cl.get(RA + "xray/64", headers=T)
    check("сборка прошивки берёт Xray с VDS", r.status_code == 200 and r.headers.get("x-xray-version") == xv and
          _h.sha256(r.content).hexdigest() == _h.sha256(xzip.read_bytes()).hexdigest())
    up = cl.get(P + "updates").json()
    check("раздел «Релизы»: всё на месте", up["xray"]["current"] == xv and up["app"]["stable"] == 100 and up["router"]["stable"] == 70)
    cl.post(P + "updates/server", headers=H, json={"action": "now"})
    check("запрос «обновить сервер» передан автообновлению", (TMP / "data" / "update-request").read_text() == "now")
    # вебхук GitHub: push в ветку автообновления → обновление сразу
    import hashlib as _hl, hmac as _hm
    (TMP / "data" / "update-request").unlink()

    def gh(event, payload, secret="gh-hook-secret"):
        body = json.dumps(payload).encode()
        sig = "sha256=" + _hm.new(secret.encode(), body, _hl.sha256).hexdigest()
        return cl.post(API + "/v1/releases/github", content=body,
                       headers={"x-github-event": event, "x-hub-signature-256": sig, "content-type": "application/json"})
    check("вебхук GitHub: чужая подпись отклонена", gh("push", {"ref": "refs/heads/platform"}, "wrong").status_code == 404)
    check("вебхук GitHub: ping", gh("ping", {"zen": "x"}).json().get("pong") is True)
    r = gh("push", {"ref": "refs/heads/main"})
    check("вебхук GitHub: push в другую ветку не обновляет", r.json().get("update") == "skipped" and
          not (TMP / "data" / "update-request").exists())
    r = gh("push", {"ref": "refs/heads/platform"})
    check("вебхук GitHub: push в platform → обновление сервера", r.json().get("update") == "started" and
          (TMP / "data" / "update-request").read_text() == "now")

    # ------------------------------------------------------------- настройки (без перезапуска) и VDS
    from app import config as sc
    r = cl.post(P + "settings", headers=H, json={"service": {"trial_days": 5, "device_limit": 4, "sync_interval": 20,
                                                            "sub_update_hours": 3}})
    time.sleep(5.5)                              # кэш настроек у бота/сайта — 5 с
    check("настройки сервиса применяются без перезапуска", r.status_code == 200 and sc.TRIAL_DAYS == 5 and sc.DEVICE_LIMIT == 4)
    nu = asyncio.run(remna.create_user("tg999", sc.TRIAL_DAYS, 999))
    check("новый клиент из бота: 5 пробных дней и 4 устройства", remna.days_left(nu) >= 4 and nu["hwidDeviceLimit"] == 4)
    r = cl.get(f"/sub/{u['short_uuid']}", headers=sub_h)
    check("интервал обновления подписки из панели", r.headers.get("profile-update-interval") == "3")
    plans = cl.get(P + "settings").json()["plans"]
    plans.append({"code": "y2", "title": "Тень · 2 года", "days": 730, "stars": 3000, "rub": 4000})
    r = cl.post(P + "settings/plans", headers=H, json={"plans": plans})
    check("ранги из панели сразу видны приложению", r.status_code == 200 and
          any(p["code"] == "y2" for p in cl.get(API + "/v1/plans").json()["plans"]))
    bad = cl.post(P + "settings/plans", headers=H, json={"plans": [{"code": "x", "title": "x", "days": 0, "stars": 1}]})
    check("неверный ранг отклонён", bad.status_code == 400)
    r = cl.get(P + "vds")
    check("раздел «Сервер VDS»", r.status_code == 200 and r.json()["system"].get("diskTotal"))
    r = cl.post(P + "vds/backup", headers=H)
    name = r.json().get("name", "")
    dl = cl.get(P + "vds/backup/" + name)
    check("резервная копия создаётся и скачивается", r.status_code == 200 and dl.status_code == 200 and dl.content[:2] == b"\x1f\x8b")
    cl.post(P + "vds/action", headers=H, json={"action": "restart", "target": "bot"})
    check("перезапуск службы передан автообновлению", (TMP / "data" / "update-request").read_text() == "restart bot")
    check("публикация релизов только на api.layersync.online",
          cl.post(SITE + "/v1/releases/app", headers=T).status_code == 404)


    # ------------------------------------------------------------- маскировка ноды под свой сайт (self-steal)
    from app.panel import camo
    NGINX = shutil.which("nginx") or "/usr/sbin/nginx"
    try:
        resolves = socket.gethostbyname("node.test") == "127.0.0.1"
    except OSError:
        resolves = False
    if not (os.path.exists(NGINX) and resolves):
        check("маскировка: в CI есть nginx и node.test → 127.0.0.1", not os.environ.get("CI"), f"{NGINX} {resolves}")
    else:
        nd = db.one("SELECT * FROM nodes")
        nid = nd["id"]
        db.ex("UPDATE nodes SET address='node.test' WHERE id=?", (nid,))
        site = TMP / "site"; site.mkdir()
        for name, data in camo.site_files({**nd, "address": "node.test"}, "cloud").items():
            (site / name).write_bytes(data)
        crt, key = TMP / "site.crt", TMP / "site.key"
        subprocess.run(["openssl", "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes",
                        "-days", "2", "-subj", "/CN=node.test", "-addext", "subjectAltName=DNS:node.test",
                        "-keyout", str(key), "-out", str(crt)], check=True, capture_output=True)
        for d in ("ngtmp", "nglogs"):
            (TMP / d).mkdir()
        conf = camo.nginx_conf("node.test", True, str(crt), str(key), webroot=str(site), http_port=free_port())
        conf = conf.replace("    listen [::]:", "    # listen [::]:")           # в контейнере CI IPv6 может не быть
        main_conf = TMP / "nginx.conf"
        main_conf.write_text(f"""pid {TMP}/nginx.pid; error_log {TMP}/nglogs/error.log;
events {{}}
http {{ include /etc/nginx/mime.types; access_log off; client_body_temp_path {TMP}/ngtmp/b; proxy_temp_path {TMP}/ngtmp/p;
fastcgi_temp_path {TMP}/ngtmp/f; uwsgi_temp_path {TMP}/ngtmp/u; scgi_temp_path {TMP}/ngtmp/s;
{conf} }}
""")
        t = subprocess.run([NGINX, "-t", "-p", str(TMP), "-e", f"{TMP}/nglogs/error.log", "-c", str(main_conf)],
                           capture_output=True, text=True)
        check("конфиг nginx сайта ноды принят (nginx -t)", t.returncode == 0, t.stderr[-300:])
        ng = subprocess.Popen([NGINX, "-p", str(TMP), "-e", f"{TMP}/nglogs/error.log", "-c", str(main_conf),
                               "-g", "daemon off;"])
        procs.append(ng)
        time.sleep(1)

        def probe(port: int, sni: str = "node.test") -> str:
            r = subprocess.run(["curl", "-sk", "--max-time", "8", "--resolve", f"{sni}:{port}:127.0.0.1",
                                f"https://{sni}:{port}/"], capture_output=True, text=True)
            return r.stdout

        check("сайт ноды работает на 127.0.0.1:9443", "Ваши файлы" in probe(camo.CAMO_PORT))
        r = cl.get(P + f"nodes/{nid}/camouflage")
        check("панель: предпросмотр сайта ноды", r.status_code == 200 and r.json()["domain_ok"] and "<html" in r.json()["preview"])
        r = cl.post(P + f"nodes/{nid}/camouflage/preview", headers=H, json={"template": "status"})
        check("панель: другой шаблон сайта", "edge node node.test" in r.json().get("html", ""))
        r = cl.post(P + f"nodes/{nid}/camouflage", headers=H, json={"template": "nope"})
        check("неизвестный шаблон отклонён", r.status_code == 400)
        # установка nginx/certbot идёт по SSH — в CI сайт уже поднят выше, включаем как после успешного задания
        db.ex("UPDATE nodes SET camouflage=1, camo_since=?, camo_template='cloud', camo_status='ok' WHERE id=?",
              (int(time.time()), nid))
        cl.post(P + "sync", headers=H)
        time.sleep(2)
        nd = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
        rs = [ib["streamSettings"]["realitySettings"] for ib in core.build_node_config(nd, core.active_users())["inbounds"]
              if (ib.get("streamSettings") or {}).get("security") == "reality"]
        check("Reality ведёт на свой сайт 127.0.0.1:9443",
              rs and all((x.get("target") or x.get("dest")) == "127.0.0.1:9443" for x in rs), json.dumps(rs)[:300])
        check("SNI ноды = её домен (+ старый на переходный период)",
              all(x["serverNames"] == ["node.test", "dl.google.com"] for x in rs), str([x["serverNames"] for x in rs]))
        eps_c = core.sub_endpoints(nd)
        check("подписка отдаёт SNI = домен ноды", eps_c and all(e["sni"] == "node.test" for e in eps_c))
        ub = db.one("SELECT * FROM users WHERE username='bob'")
        nc = {"name": "DE", "address": "node.test"}
        for ep in eps_c:
            check(f"маскировка: VLESS {ep['label']} с SNI домена работает",
                  curl_via(tl.client_config([(nc, [ep])], ub["vless_uuid"], "mobile", {"block_ads": False}), "camo-" + ep["label"]))
        old = [dict(ep, sni="dl.google.com") for ep in eps_c[:1]]
        check("старые настройки клиента (SNI донора) пока работают",
              curl_via(tl.client_config([(nc, old)], ub["vless_uuid"], "mobile", {"block_ads": False}), "camo-old"))
        check("посторонний на :Vision видит сайт ноды", "Ваши файлы" in probe(P_VISION))
        check("посторонний на :XHTTP видит сайт ноды", "Ваши файлы" in probe(P_XHTTP))
        r = subprocess.run(["sh", "-c", f"echo | openssl s_client -connect 127.0.0.1:{P_VISION} -servername node.test 2>/dev/null"
                                         " | openssl x509 -noout -subject"], capture_output=True, text=True)
        check("сертификат на порту ноды — её собственный (CN=node.test)", "node.test" in r.stdout, r.stdout.strip())
        db.ex("UPDATE nodes SET camo_since=? WHERE id=?", (int(time.time()) - 4 * 86400, nid))
        nd = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
        check("после переходного периода — только домен ноды",
              all(e["sni"] == "node.test" for e in core.sub_endpoints(nd)) and
              all(ib["streamSettings"]["realitySettings"]["serverNames"] == ["node.test"]
                  for ib in core.node_inbounds(nd) if (ib.get("streamSettings") or {}).get("security") == "reality"))
        r = cl.post(P + f"nodes/{nid}/camouflage", headers=H, json={"enabled": False})
        nd = db.one("SELECT * FROM nodes WHERE id=?", (nid,))
        check("маскировку можно выключить", r.status_code == 200 and not nd["camouflage"] and
              all(e["sni"] == "dl.google.com" for e in core.sub_endpoints(nd)))
        r = cl.put(P + f"nodes/{nid}", headers=H, json={"name": "Германия", "country": "DE", "address": "127.0.0.1",
                                                       "host": "127.0.0.1", "agent_port": AGENT_PORT, "profile_id": pid})
        check("нода с IP-адресом: маскировка недоступна (нужен домен)",
              cl.post(P + f"nodes/{nid}/camouflage", headers=H, json={}).status_code == 400)

for p in procs:
    p.terminate()
subprocess.run(["pkill", "-f", str(NODE / "bin" / "xray")], check=False)
print("\nЛог агента:\n" + (TMP / "agent.log").read_text()[-1500:])
print(f"\nИтог: {'всё прошло' if not FAILS else 'ошибок: ' + str(len(FAILS))}")
sys.exit(1 if FAILS else 0)
