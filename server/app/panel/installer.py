"""Установка агента BlackDemon на серверы по SSH и сервисные действия.

Пароль сервера используется один раз и не сохраняется. Панель кладёт свой SSH-ключ,
запоминает отпечаток хоста и при каждом следующем подключении его сверяет."""
import asyncio
import json
import os
import secrets
import shlex
import time

import asyncssh

from .. import releases
from . import config, core, db, pki, telegram

BOOTSTRAP = config.NODE_DIR / "node_bootstrap.sh"
AGENT = config.NODE_DIR / "agent.py"
KEY_PATH = config.SSH_DIR / "id_ed25519"
_live: dict[str, list[str]] = {}
_tasks: set = set()


# ---------------------------------------------------------------- SSH-ключ панели
def panel_key():
    config.SSH_DIR.mkdir(parents=True, exist_ok=True)
    if not KEY_PATH.exists():
        k = asyncssh.generate_private_key("ssh-ed25519", comment="blackdemon-control")
        k.write_private_key(str(KEY_PATH))
        os.chmod(KEY_PATH, 0o600)
    return asyncssh.read_private_key(str(KEY_PATH))


def panel_pubkey() -> str:
    return panel_key().export_public_key().decode().strip()


# ---------------------------------------------------------------- задания
def new_job(kind: str, target: str, admin: str) -> str:
    jid = secrets.token_hex(8)
    db.ex("INSERT INTO jobs(id,kind,target,status,created_at,admin) VALUES(?,?,?,?,?,?)",
          (jid, kind, target, "running", int(time.time()), admin))
    _live[jid] = []
    return jid


def jlog(jid: str, line: str):
    line = line.rstrip()
    if line:
        _live.setdefault(jid, []).append(f"{time.strftime('%H:%M:%S')} {line}")


def finish(jid: str, ok: bool):
    db.ex("UPDATE jobs SET status=?, finished_at=?, log=? WHERE id=?",
          ("ok" if ok else "error", int(time.time()), "\n".join(_live.get(jid, []))[-200000:], jid))
    _live.pop(jid, None)


def job_view(jid: str) -> dict | None:
    row = db.one("SELECT * FROM jobs WHERE id=?", (jid,))
    if row and jid in _live:
        row["log"] = "\n".join(_live[jid])
    return row


def spawn(coro):
    t = asyncio.create_task(coro)
    _tasks.add(t)
    t.add_done_callback(_tasks.discard)


def _mask(text: str, *hide: str) -> str:
    for s in hide:
        if s:
            text = text.replace(s, "•••")
    return text


async def _stream(conn, cmd: str, jid: str, stdin: str | None = None, hide=()) -> int:
    proc = await conn.create_process(cmd, stderr=asyncssh.STDOUT)
    if stdin is not None:
        proc.stdin.write(stdin)
    proc.stdin.write_eof()
    async for line in proc.stdout:
        jlog(jid, _mask(line, *hide))
    await proc.wait()
    return proc.exit_status or 0


def _sudo(user: str, cmd: str, pw: str = "") -> tuple[str, str | None]:
    if user == "root":
        return cmd, None
    return f"sudo -S -p '' sh -c {shlex.quote(cmd)}", (pw + "\n") if pw else None


async def _connect(node: dict, password: str = "", private_key: str = "", passphrase: str = ""):
    keys = [panel_key()]
    if private_key:
        keys.insert(0, asyncssh.import_private_key(private_key, passphrase or None))
    conn = await asyncssh.connect(node["host"], port=int(node["ssh_port"]), username=node["ssh_user"],
                                  password=password or None, client_keys=keys, known_hosts=None,
                                  connect_timeout=25, keepalive_interval=20)
    fp = conn.get_server_host_key().get_fingerprint("sha256")
    if node.get("host_key") and not password and not private_key and fp != node["host_key"]:
        conn.close()
        raise RuntimeError(f"Отпечаток хоста изменился ({fp}). Возможна подмена сервера — действие отменено.")
    return conn, fp


ARCH = {"x86_64": "64", "amd64": "64", "aarch64": "arm64-v8a", "arm64": "arm64-v8a"}


async def _xray_for(conn, jid: str) -> bytes:
    """Архив Xray для архитектуры сервера — из хранилища панели (ноды не ходят за ядром в интернет)."""
    machine = (await conn.run("uname -m", check=True)).stdout.strip()
    arch = ARCH.get(machine)
    if not arch:
        raise RuntimeError(f"архитектура {machine} не поддерживается")
    z = releases.xray_zip(arch)
    if not z:
        jlog(jid, "На VDS ещё нет ядра Xray — скачиваю один раз (дальше ноды берут его только у панели)…")
        await asyncio.to_thread(releases.fetch_xray, "latest")
        z = releases.xray_zip(arch)
    if not z:
        raise RuntimeError("нет ядра Xray для этой архитектуры: загрузите его в «Релизы» → «Ядро Xray для нод»")
    jlog(jid, f"Ядро Xray {releases.state()['xray']} ({arch}) — с панели")
    return z.read_bytes()


async def _upload_agent(conn, node: dict, stage: str, xray: bytes | None = None):
    key, crt = pki.issue(f"node-{node['uuid']}", list({node["host"], node["address"]}))
    files = {
        "agent.py": AGENT.read_bytes(),
        "node_bootstrap.sh": BOOTSTRAP.read_bytes(),
        "agent.json": json.dumps({"port": node["agent_port"], "ca": "/opt/bd-node/ca.crt",
                                  "cert": "/opt/bd-node/node.crt", "key": "/opt/bd-node/node.key",
                                  "work_dir": "/opt/bd-node"}, indent=1).encode(),
        "ca.crt": pki.CA_CRT.read_bytes(), "node.crt": crt, "node.key": key,
    }
    if xray:
        files["xray.zip"] = xray
    async with conn.start_sftp_client() as sftp:
        await sftp.mkdir(stage)
        await sftp.chmod(stage, 0o700)
        for name, data in files.items():
            async with sftp.open(f"{stage}/{name}", "wb") as f:
                await f.write(data)


# ---------------------------------------------------------------- установка
async def install_node(jid: str, node_id: int, p: dict):
    node = db.one("SELECT * FROM nodes WHERE id=?", (node_id,))
    pw = p.get("password") or ""
    ok = False
    try:
        pki.ensure_ca()
        jlog(jid, f"▶ Установка ноды «{node['name']}» на {node['host']}")
        conn, fp = await _connect(node, pw, p.get("private_key") or "", p.get("key_passphrase") or "")
        async with conn:
            jlog(jid, f"SSH ок, отпечаток хоста {fp}")
            pub = panel_pubkey()
            await conn.run("mkdir -p ~/.ssh && chmod 700 ~/.ssh && touch ~/.ssh/authorized_keys && "
                           f"(grep -qxF {shlex.quote(pub)} ~/.ssh/authorized_keys || echo {shlex.quote(pub)} >> ~/.ssh/authorized_keys)"
                           " && chmod 600 ~/.ssh/authorized_keys", check=True)
            jlog(jid, "Ключ панели добавлен")
            stage = f"/tmp/bd-{secrets.token_hex(6)}"
            await _upload_agent(conn, node, stage, await _xray_for(conn, jid))
            jlog(jid, "Агент, ядро Xray и сертификаты mTLS загружены")
            env = {"AGENT_PORT": str(node["agent_port"]), "PANEL_IP": config.PANEL_PUBLIC_IP,
                   "SSH_PORT": str(node["ssh_port"]), "NEW_SSH_PORT": str(p.get("new_ssh_port") or ""),
                   "DISABLE_PASSWORD": "1" if p.get("disable_password") else "0",
                   "OPEN_PORTS": p.get("open_ports") or open_ports(node), "ICMP_OFF": "1" if p.get("icmp_off") else "0",
                   }
            envs = " ".join(f"{k}={shlex.quote(v)}" for k, v in env.items())
            cmd, stdin = _sudo(node["ssh_user"],
                               f"mkdir -p /opt/bd-node && cp -f {stage}/* /opt/bd-node/ && rm -rf {stage} && "
                               f"env {envs} bash /opt/bd-node/node_bootstrap.sh", pw)
            jlog(jid, "Запускаю установку (2–4 минуты)…")
            rc = await _stream(conn, cmd, jid, stdin, hide=(pw,))
            if rc != 0:
                raise RuntimeError(f"скрипт завершился с кодом {rc}")
        ssh_port = int(p.get("new_ssh_port") or node["ssh_port"])
        db.ex("UPDATE nodes SET host_key=?, ssh_port=?, installed=1, config_hash=NULL WHERE id=?",
              (fp, ssh_port, node_id))
        jlog(jid, "Проверяю связь с агентом по mTLS…")
        node = db.one("SELECT * FROM nodes WHERE id=?", (node_id,))
        for _ in range(10):
            try:
                h = await core.agent(node, "GET", "/health")
                jlog(jid, f"Агент отвечает, Xray {h.get('xray_version')}")
                break
            except Exception as e:  # noqa: BLE001
                last = e
                await asyncio.sleep(3)
        else:
            raise RuntimeError(f"агент не отвечает: {last}. Проверь BD_PANEL_PUBLIC_IP и фаервол.")
        core.mark_dirty()
        jlog(jid, "✔ Нода установлена. Конфиг с клиентами придёт в течение нескольких секунд.")
        ok = True
        await telegram.alert(f"🟢 Нода <b>{node['name']}</b> установлена ({node['address']})")
    except Exception as e:  # noqa: BLE001
        jlog(jid, f"✖ Ошибка: {_mask(str(e), pw)}")
    finally:
        finish(jid, ok)


def open_ports(node: dict) -> str:
    ports = {str(ib.get("port")) for ib in core.node_inbounds(node) if ib.get("port")}
    if node.get("camouflage"):
        ports.add("80")                      # сайт ноды и продление сертификата Let's Encrypt
    return ",".join(sorted(ports)) or "443"


# ---------------------------------------------------------------- обслуживание
ACTIONS = {
    "status": "uptime; echo; free -h; echo; df -h /; echo; systemctl status bd-node --no-pager -n 0; echo; ufw status | head -20",
    "logs": "journalctl -u bd-node -n 150 --no-pager",
    "restart": "systemctl restart bd-node && sleep 2 && systemctl is-active bd-node",
    "xray-update": "",           # собирается в node_action: ядро загружается с панели
    "speedtest": "curl -s -o /dev/null -w 'download: %{speed_download} B/s\\n' https://speed.cloudflare.com/__down?bytes=50000000",
    "reboot": "nohup sh -c 'sleep 2; reboot' >/dev/null 2>&1 &",
}


async def node_action(jid: str, node_id: int, action: str):
    node = db.one("SELECT * FROM nodes WHERE id=?", (node_id,))
    ok = False
    try:
        jlog(jid, f"▶ {action} на {node['name']} ({node['host']})")
        conn, _ = await _connect(node)
        async with conn:
            if action == "xray-update":
                stage = f"/tmp/bd-{secrets.token_hex(6)}"
                async with conn.start_sftp_client() as sftp:
                    await sftp.mkdir(stage)
                    async with sftp.open(f"{stage}/xray.zip", "wb") as f:
                        await f.write(await _xray_for(conn, jid))
                cmd = (f"cp -f {stage}/xray.zip /opt/bd-node/xray.zip && rm -rf {stage} && "
                       "MODE=xray-update bash /opt/bd-node/node_bootstrap.sh")
            elif action == "agent-update":
                stage = f"/tmp/bd-{secrets.token_hex(6)}"
                await _upload_agent(conn, node, stage)
                fw = (f"ufw allow from {config.PANEL_PUBLIC_IP} to any port {node['agent_port']} proto tcp >/dev/null 2>&1; "
                      if config.PANEL_PUBLIC_IP else "")       # новый IP панели (переезд VDS) — открыть ему агент
                cmd = (f"cp -f {stage}/agent.py {stage}/node_bootstrap.sh {stage}/ca.crt {stage}/node.crt "
                       f"{stage}/node.key /opt/bd-node/ && rm -rf {stage} && {fw}systemctl restart bd-node && "
                       "sleep 2 && systemctl is-active bd-node")
            else:
                cmd = ACTIONS[action]
            cmd, _ = _sudo(node["ssh_user"], cmd)
            if node["ssh_user"] != "root":
                cmd = cmd.replace("sudo -S -p ''", "sudo -n")
            rc = await _stream(conn, cmd, jid)
            ok = rc == 0
        if action in ("agent-update", "restart", "xray-update"):
            db.ex("UPDATE nodes SET config_hash=NULL WHERE id=?", (node_id,))
            core.mark_dirty()
        jlog(jid, "✔ Готово" if ok else f"✖ код {rc}")
    except Exception as e:  # noqa: BLE001
        jlog(jid, f"✖ Ошибка: {e}")
    finally:
        finish(jid, ok)


# ---------------------------------------------------------------- маскировка под свой сайт
async def camouflage(jid: str, node_id: int, email: str = ""):
    """Сайт ноды + сертификат Let's Encrypt на её домен → Reality ведёт посторонних на этот сайт."""
    import socket
    import ssl as _ssl
    from . import camo
    node = db.one("SELECT * FROM nodes WHERE id=?", (node_id,))
    domain = node["address"]
    ok = False
    try:
        jlog(jid, f"▶ Маскировка ноды «{node['name']}» под сайт https://{domain}")
        try:
            ips = sorted({a[4][0] for a in await asyncio.to_thread(socket.getaddrinfo, domain, 443, 0, socket.SOCK_STREAM)})
        except OSError:
            ips = []
        host_ips = {node["host"]}
        try:
            host_ips |= {a[4][0] for a in await asyncio.to_thread(socket.getaddrinfo, node["host"], 22)}
        except OSError:
            pass
        jlog(jid, f"DNS {domain} → {', '.join(ips) or 'нет записи'}")
        if not ips:
            raise RuntimeError(f"у домена {domain} нет A-записи. Создайте её на IP ноды ({node['host']}) и повторите.")
        if not set(ips) & host_ips:
            jlog(jid, f"⚠ {domain} указывает не на {node['host']} — Let's Encrypt не выдаст сертификат, "
                      "если домен ведёт на другой сервер (за прокси Cloudflare — отключите «облако»)")
        files = camo.site_files(dict(node), node["camo_template"] or "cloud", node["camo_html"] or "")
        files["nginx-http.conf"] = camo.nginx_conf(domain, tls=False).encode()
        files["nginx-tls.conf"] = camo.nginx_conf(domain, tls=True).encode()
        conn, _ = await _connect(node)
        async with conn:
            stage = f"/tmp/bd-{secrets.token_hex(6)}"
            async with conn.start_sftp_client() as sftp:
                await sftp.mkdir(stage)
                for name, data in {**files, "node_bootstrap.sh": BOOTSTRAP.read_bytes()}.items():
                    async with sftp.open(f"{stage}/{name}", "wb") as f:
                        await f.write(data)
            mail = email or os.environ.get("ACME_EMAIL", "")
            cmd = (f"rm -rf /opt/bd-node/camo && mkdir -p /opt/bd-node/camo && cp -f {stage}/* /opt/bd-node/camo/ && "
                   f"mv -f /opt/bd-node/camo/node_bootstrap.sh /opt/bd-node/ && rm -rf {stage} && "
                   f"MODE=camouflage DOMAIN={shlex.quote(domain)} ACME_EMAIL={shlex.quote(mail)} "
                   "bash /opt/bd-node/node_bootstrap.sh")
            cmd, _ = _sudo(node["ssh_user"], cmd)
            if node["ssh_user"] != "root":
                cmd = cmd.replace("sudo -S -p ''", "sudo -n")
            jlog(jid, "Ставлю nginx, сайт и сертификат Let's Encrypt (1–2 минуты)…")
            rc = await _stream(conn, cmd, jid)
            if rc != 0:
                raise RuntimeError(f"скрипт завершился с кодом {rc}")
        db.ex("UPDATE nodes SET camouflage=1, camo_since=?, camo_status=?, config_hash=NULL WHERE id=?",
              (int(time.time()), "настраивается", node_id))
        core.mark_dirty()
        jlog(jid, "Сайт работает. Переключаю Reality на свой сайт (SNI = домен ноды)…")
        await core.sync_all()
        # проверка снаружи: обычный HTTPS на домен:443 должен отдать сайт с настоящим сертификатом
        port = next((ib.get("port") for ib in core.node_inbounds(db.one("SELECT * FROM nodes WHERE id=?", (node_id,)))
                     if (ib.get("streamSettings") or {}).get("security") == "reality"), 443)
        seen = ""
        for _ in range(8):
            try:
                ctx = _ssl.create_default_context()
                r, w = await asyncio.wait_for(asyncio.open_connection(node["host"], port, ssl=ctx, server_hostname=domain), 10)
                w.write(f"GET / HTTP/1.1\r\nHost: {domain}\r\nConnection: close\r\n\r\n".encode())
                await w.drain()
                body = (await asyncio.wait_for(r.read(65536), 10)).decode("utf-8", "replace")
                w.close()
                if " 200 " in body.split("\r\n", 1)[0]:
                    seen = body
                    break
            except Exception as e:  # noqa: BLE001
                seen = f"ошибка: {e}"
            await asyncio.sleep(3)
        if seen.startswith("HTTP"):
            jlog(jid, f"Проверка: https://{domain}:{port} отдаёт сайт с действительным сертификатом ✔")
            status = "ok"
        else:
            jlog(jid, f"⚠ Проверка снаружи не прошла ({seen[:160]}). Нода работает; повторите через минуту.")
            status = "проверка не прошла"
        db.ex("UPDATE nodes SET camo_status=? WHERE id=?", (status, node_id))
        jlog(jid, f"✔ Маскировка включена. Клиенты получат SNI {domain} при обновлении подписки; "
                  f"старые настройки принимаются ещё {camo.COMPAT_DAYS} дн.")
        ok = True
        await telegram.alert(f"🎭 Нода <b>{node['name']}</b> замаскирована под сайт {domain}")
    except Exception as e:  # noqa: BLE001
        db.ex("UPDATE nodes SET camo_status=? WHERE id=?", (f"ошибка: {str(e)[:150]}", node_id))
        jlog(jid, f"✖ Ошибка: {e}")
    finally:
        finish(jid, ok)
