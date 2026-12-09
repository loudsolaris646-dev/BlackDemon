"""Сервис обновлений BlackDemon на своём VDS — без GitHub.

Хранит и раздаёт:
  • приложение (APK)        — app.blackdemon.online/update/latest.json, /downloads/…
  • прошивку роутера        — router.blackdemon.online/latest.json, /fw/…
  • ядро Xray для нод       — панель сама кладёт его на ноды по SSH

Каналы: beta (тестовая сборка — сначала проверяешь сам) и stable (получают все).
Релизы загружаются из панели («Релизы») или скриптом scripts/publish_*.sh / publish.ps1 с ключом RELEASE_TOKEN.
Защита: SHA-256 каждого файла; APK обязан быть подписан тем же ключом, что и текущая версия
(иначе у клиентов обновление не встанет поверх) — проверяется при публикации.
"""
import hashlib
import json
import logging
import re
import shutil
import struct
import time
import zipfile
from pathlib import Path

from . import config

log = logging.getLogger("blackdemon.releases")

ROOT = config.DATA_DIR / "releases"
APP, ROUTER, XRAY = ROOT / "app", ROOT / "router", ROOT / "xray"
STATE = ROOT / "channels.json"
ROUTER_URL = config.ROUTER_URL
KEEP = 6                     # сколько старых версий хранить (откат)
XRAY_ARCHES = ("64", "arm64-v8a")
SAFE = re.compile(r"^[A-Za-z0-9._-]{1,120}$")


class ReleaseError(Exception):
    pass


def _init():
    for d in (APP, ROUTER, XRAY):
        d.mkdir(parents=True, exist_ok=True)


def state() -> dict:
    try:
        s = json.loads(STATE.read_text())
    except (OSError, ValueError):
        s = {}
    s.setdefault("app", {})
    s.setdefault("router", {})
    s.setdefault("xray", None)
    return s


def _save_state(s: dict):
    _init()
    tmp = STATE.with_suffix(".tmp")
    tmp.write_text(json.dumps(s, ensure_ascii=False, indent=1))
    tmp.replace(STATE)


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


# ═════════════════════════════════ подпись APK ═════════════════════════════════
def apk_cert_sha256(path: Path) -> str:
    """SHA-256 сертификата подписи APK (как `apksigner --print-certs` и как считает приложение).
    Схемы v2/v3 (APK Signing Block), запасной путь — v1 (META-INF/*.RSA|DSA|EC)."""
    data = path.read_bytes()
    eocd = data.rfind(b"PK\x05\x06", max(0, len(data) - 65557))
    if eocd >= 0:
        cd_off = struct.unpack_from("<I", data, eocd + 16)[0]
        if cd_off >= 32 and data[cd_off - 16:cd_off] == b"APK Sig Block 42":
            size = struct.unpack_from("<Q", data, cd_off - 24)[0]
            start = cd_off - size - 8
            pos, end = start + 8, cd_off - 24
            blocks = {}
            while pos + 12 <= end:
                ln = struct.unpack_from("<Q", data, pos)[0]
                bid = struct.unpack_from("<I", data, pos + 8)[0]
                blocks[bid] = data[pos + 12:pos + 8 + ln]
                pos += 8 + ln
            for bid in (0x7109871A, 0xF05368C0, 0x1B93AD61):       # v2, v3, v3.1
                b = blocks.get(bid)
                if not b:
                    continue

                def lp(buf, off):                                  # length-prefixed (uint32)
                    n = struct.unpack_from("<I", buf, off)[0]
                    return buf[off + 4:off + 4 + n], off + 4 + n

                signers, _ = lp(b, 0)
                signer, _ = lp(signers, 0)
                signed, _ = lp(signer, 0)
                _digests, off = lp(signed, 0)
                certs, _ = lp(signed, off)
                cert, _ = lp(certs, 0)
                return hashlib.sha256(cert).hexdigest()
    with zipfile.ZipFile(path) as z:                               # v1
        for n in z.namelist():
            if n.upper().startswith("META-INF/") and n.upper().rsplit(".", 1)[-1] in ("RSA", "DSA", "EC"):
                from cryptography.hazmat.primitives.serialization import Encoding, pkcs7
                certs = pkcs7.load_der_pkcs7_certificates(z.read(n))
                if certs:
                    return hashlib.sha256(certs[0].public_bytes(Encoding.DER)).hexdigest()
    return ""


# ═════════════════════════════════ приложение ═════════════════════════════════
def app_versions() -> list[dict]:
    out = []
    for d in APP.iterdir() if APP.exists() else []:
        try:
            out.append(json.loads((d / "meta.json").read_text()))
        except (OSError, ValueError):
            continue
    return sorted(out, key=lambda m: m["versionCode"], reverse=True)


def app_meta(code: int | None) -> dict | None:
    if not code:
        return None
    try:
        return json.loads((APP / str(int(code)) / "meta.json").read_text())
    except (OSError, ValueError):
        return None


def app_file(m: dict) -> Path:
    return APP / str(m["versionCode"]) / m["file"]


def publish_app(src: Path, version_name: str, version_code: int, changelog: str = "", channel: str = "beta",
                mandatory: bool = False, force_cert: bool = False) -> dict:
    _init()
    if channel not in ("beta", "stable"):
        raise ReleaseError("канал: beta или stable")
    if not zipfile.is_zipfile(src):
        raise ReleaseError("это не APK (не zip-архив)")
    with zipfile.ZipFile(src) as z:
        if "AndroidManifest.xml" not in z.namelist():
            raise ReleaseError("в файле нет AndroidManifest.xml — это не APK")
    version_code = int(version_code)
    if version_code <= 0 or not re.fullmatch(r"[0-9A-Za-z._-]{1,32}", version_name or ""):
        raise ReleaseError("нужны versionCode (число) и versionName (например 0.7.120b)")
    if (APP / str(version_code)).exists():
        raise ReleaseError(f"версия {version_code} уже опубликована")
    cert = apk_cert_sha256(src)
    if not cert:
        raise ReleaseError("APK не подписан")
    st = state()
    cur = app_meta(st["app"].get("stable"))
    if cur and cur.get("cert") and cert != cur["cert"] and not force_cert:
        raise ReleaseError("APK подписан другим ключом, чем текущая версия — у клиентов обновление не встанет. "
                           "Подпиши своим release-ключом.")
    if cur and channel == "stable" and version_code <= cur["versionCode"]:
        raise ReleaseError(f"versionCode должен быть больше текущего ({cur['versionCode']})")
    d = APP / str(version_code)
    d.mkdir()
    name = f"BlackDemon-{version_name}.apk"
    shutil.copyfile(src, d / name)
    meta = {"versionCode": version_code, "versionName": version_name, "file": name,
            "sha256": sha256_file(d / name), "size": (d / name).stat().st_size, "cert": cert,
            "mandatory": bool(mandatory), "changelog": (changelog or "").strip()[:1000], "created_at": int(time.time())}
    (d / "meta.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1))
    st["app"]["beta"] = version_code
    if channel == "stable":
        st["app"]["stable"] = version_code
    _save_state(st)
    _prune(APP, {st["app"].get("stable"), st["app"].get("beta")})
    log.info("приложение %s (%s) → %s", version_name, version_code, channel)
    return meta


def app_manifest(channel: str = "stable", base: str | None = None) -> dict | None:
    """base — адрес, с которого спрашивают (app.layersync.online или прежний app.blackdemon.online):
    ссылки на APK отдаются на тот же домен — старые версии приложения качают только со своего."""
    st = state()
    m = app_meta(st["app"].get(channel)) or (app_meta(st["app"].get("stable")) if channel == "beta" else None)
    if not m:
        return None
    base = (base or config.APP_URL).rstrip("/")
    urls = [f"{base}/downloads/{m['file']}"]
    if channel == "stable":
        urls.append(f"{base}/downloads/blackdemon-latest.apk")
    return {k: m[k] for k in ("versionCode", "versionName", "sha256", "size", "cert", "mandatory", "changelog")} | \
        {"url": urls[0], "urls": urls, "channel": channel}


def find_app_file(name: str) -> Path | None:
    st = state()
    alias = {"blackdemon-latest.apk": "stable", "BlackDemon.apk": "stable", "blackdemon-beta.apk": "beta"}
    if name in alias:
        m = app_meta(st["app"].get(alias[name]))
        return app_file(m) if m else None
    if not SAFE.match(name):
        return None
    for m in app_versions():
        if m["file"] == name:
            return app_file(m)
    return None


# ═════════════════════════════════ прошивка роутера ═════════════════════════════════
def router_builds() -> list[dict]:
    out = []
    for d in ROUTER.iterdir() if ROUTER.exists() else []:
        try:
            out.append(json.loads((d / "router.json").read_text()))
        except (OSError, ValueError):
            continue
    return sorted(out, key=lambda m: int(m.get("build", 0)), reverse=True)


def router_meta(build) -> dict | None:
    if not build:
        return None
    try:
        return json.loads((ROUTER / str(int(build)) / "router.json").read_text())
    except (OSError, ValueError):
        return None


def publish_router(manifest: dict, files: dict[str, Path], channel: str = "beta") -> dict:
    """manifest — router.json из сборки (build, openwrt, xray, variants{вариант: {file, sha256, size}})."""
    _init()
    if channel not in ("beta", "stable"):
        raise ReleaseError("канал: beta или stable")
    try:
        build = int(manifest["build"])
        variants = dict(manifest["variants"])
    except (KeyError, TypeError, ValueError) as e:
        raise ReleaseError("router.json: нужны build и variants") from e
    if not variants:
        raise ReleaseError("в router.json нет вариантов прошивки")
    if (ROUTER / str(build)).exists():
        raise ReleaseError(f"сборка {build} уже опубликована")
    st = state()
    cur = router_meta(st["router"].get("stable"))
    if cur and channel == "stable" and build <= int(cur["build"]):
        raise ReleaseError(f"номер сборки должен быть больше текущей ({cur['build']})")
    for var, v in variants.items():
        f = files.get(v.get("file", ""))
        if not f or not SAFE.match(v["file"]):
            raise ReleaseError(f"нет файла прошивки для варианта {var}: {v.get('file')}")
        if sha256_file(f) != v.get("sha256"):
            raise ReleaseError(f"SHA-256 файла {v['file']} не совпал с router.json")
    d = ROUTER / str(build)
    d.mkdir()
    for var, v in variants.items():
        shutil.copyfile(files[v["file"]], d / v["file"])
        v["size"] = (d / v["file"]).stat().st_size
        v["url"] = f"{ROUTER_URL}/fw/{build}/{v['file']}"
    meta = {"build": build, "openwrt": manifest.get("openwrt"), "xray": manifest.get("xray"),
            "variants": variants, "changelog": (manifest.get("changelog") or "")[:1000], "created_at": int(time.time())}
    (d / "router.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1))
    st["router"]["beta"] = build
    if channel == "stable":
        st["router"]["stable"] = build
    _save_state(st)
    _prune(ROUTER, {st["router"].get("stable"), st["router"].get("beta")})
    log.info("прошивка %s → %s", build, channel)
    return meta


def router_manifest(channel: str = "stable", base: str | None = None) -> dict | None:
    """base — домен, с которого спрашивает роутер (router.layersync.online или прежний router.blackdemon.online)."""
    st = state()
    m = router_meta(st["router"].get(channel)) or (router_meta(st["router"].get("stable")) if channel == "beta" else None)
    if m:
        b = (base or ROUTER_URL).rstrip("/")
        for v in m["variants"].values():
            v["url"] = f"{b}/fw/{m['build']}/{v['file']}"
    return m


def find_router_file(build: str | None, name: str) -> Path | None:
    if not SAFE.match(name):
        return None
    if build is None:                                  # старый формат ссылок /fw/<файл>
        for m in router_builds():
            if any(v["file"] == name for v in m["variants"].values()):
                build = m["build"]
                break
    if build is None or not str(build).isdigit():
        return None
    p = ROUTER / str(int(build)) / name
    return p if p.is_file() else None


# ═════════════════════════════════ ядро Xray для нод ═════════════════════════════════
def xray_versions() -> list[str]:
    if not XRAY.exists():
        return []
    vs = [d.name for d in XRAY.iterdir() if d.is_dir() and any(d.glob("Xray-linux-*.zip"))]
    return sorted(vs, key=lambda v: [int(x) if x.isdigit() else x for x in re.split(r"[.\-]", v.lstrip("v"))], reverse=True)


def xray_store(version: str, arch: str, src: Path) -> dict:
    _init()
    if not re.fullmatch(r"v?\d+\.\d+(\.\d+)?", version) or arch not in XRAY_ARCHES:
        raise ReleaseError("версия вида v26.11.9 и архитектура 64 или arm64-v8a")
    with zipfile.ZipFile(src) as z:
        names = z.namelist()
        if "xray" not in names:
            raise ReleaseError("в архиве нет файла xray")
    version = "v" + version.lstrip("v")
    d = XRAY / version
    d.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(src, d / f"Xray-linux-{arch}.zip")
    st, vs = state(), xray_versions()
    if not st["xray"] or st["xray"] not in vs or vs.index(version) < vs.index(st["xray"]):
        st["xray"] = version                       # новее текущей — становится текущей
    _save_state(st)
    return {"version": version, "arch": arch, "geo": "geosite.dat" in names}


XRAY_SOURCE = config.env("XRAY_SOURCE", "https://github.com/XTLS/Xray-core/releases/download/{version}/Xray-linux-{arch}.zip")
XRAY_LATEST = config.env("XRAY_LATEST", "https://github.com/XTLS/Xray-core/releases/latest")


def fetch_xray(version: str = "latest") -> list[dict]:
    """Скачать ядро Xray на VDS (один раз; дальше ноды берут его только у панели). Источник — XRAY_SOURCE
    (по умолчанию официальные сборки Xray-core) — можно указать своё зеркало или загрузить архив вручную."""
    import tempfile
    import urllib.request
    if version == "latest":
        with urllib.request.urlopen(urllib.request.Request(XRAY_LATEST, method="HEAD"), timeout=30) as r:
            version = r.geturl().rstrip("/").rsplit("/", 1)[-1]
    if not re.fullmatch(r"v?\d+\.\d+(\.\d+)?", version):
        raise ReleaseError(f"не удалось определить версию Xray ({version})")
    version = "v" + version.lstrip("v")
    out = []
    for arch in XRAY_ARCHES:
        with tempfile.NamedTemporaryFile(suffix=".zip") as tmp:
            with urllib.request.urlopen(XRAY_SOURCE.format(version=version, arch=arch), timeout=300) as r:
                shutil.copyfileobj(r, tmp)
            tmp.flush()
            out.append(xray_store(version, arch, Path(tmp.name)))
    return out


def xray_set_current(version: str):
    if version not in xray_versions():
        raise ReleaseError("такой версии Xray нет на сервере")
    st = state()
    st["xray"] = version
    _save_state(st)


def xray_zip(arch: str, version: str | None = None) -> Path | None:
    v = version or state()["xray"]
    p = XRAY / str(v) / f"Xray-linux-{arch}.zip" if v else None
    return p if p and p.is_file() else None


# ═════════════════════════════════ общее ═════════════════════════════════
def promote(kind: str, version: int) -> None:
    """Сделать версию стабильной (beta → все клиенты) или откатить stable на прошлую."""
    st = state()
    if kind == "app":
        m = app_meta(version)
        if not m:
            raise ReleaseError("нет такой версии")
        st["app"]["stable"] = m["versionCode"]
    elif kind == "router":
        m = router_meta(version)
        if not m:
            raise ReleaseError("нет такой сборки")
        st["router"]["stable"] = m["build"]
    else:
        raise ReleaseError("app или router")
    _save_state(st)


def _prune(base: Path, pinned: set):
    dirs = sorted((d for d in base.iterdir() if d.is_dir() and d.name.isdigit()), key=lambda d: int(d.name), reverse=True)
    for d in dirs[KEEP:]:
        if int(d.name) not in pinned:
            shutil.rmtree(d, ignore_errors=True)


def adopt_legacy():
    """Однократно: забрать в хранилище то, что раньше зеркалировалось с GitHub (data/apk, data/router)."""
    _init()
    st = state()
    if not st["app"].get("stable"):
        old = config.DATA_DIR / "apk"
        try:
            m = json.loads((old / "latest.json").read_text())
            apk = old / "BlackDemon.apk"
            if apk.exists() and sha256_file(apk) == m.get("sha256"):
                d = APP / str(int(m["versionCode"]))
                d.mkdir(exist_ok=True)
                name = f"BlackDemon-{m.get('versionName') or m['versionCode']}.apk"
                shutil.copyfile(apk, d / name)
                meta = {"versionCode": int(m["versionCode"]), "versionName": m.get("versionName") or str(m["versionCode"]),
                        "file": name, "sha256": m["sha256"], "size": apk.stat().st_size,
                        "cert": (m.get("cert") or apk_cert_sha256(apk)).lower().replace(":", ""),
                        "mandatory": bool(m.get("mandatory")), "changelog": m.get("changelog") or "",
                        "created_at": int(time.time())}
                (d / "meta.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1))
                st["app"]["stable"] = st["app"]["beta"] = meta["versionCode"]
                log.info("релизы: перенесена текущая версия приложения %s", meta["versionName"])
        except (OSError, ValueError, KeyError):
            pass
    if not st["router"].get("stable"):
        old = config.DATA_DIR / "router"
        try:
            m = json.loads((old / "latest.json").read_text())
            files = {v["file"]: old / v["file"] for v in m["variants"].values()}
            if all(p.exists() for p in files.values()):
                d = ROUTER / str(int(m["build"]))
                d.mkdir(exist_ok=True)
                for var, v in m["variants"].items():
                    shutil.copyfile(files[v["file"]], d / v["file"])
                    v["url"] = f"{ROUTER_URL}/fw/{m['build']}/{v['file']}"
                (d / "router.json").write_text(json.dumps(m, ensure_ascii=False, indent=1))
                st["router"]["stable"] = st["router"]["beta"] = int(m["build"])
                log.info("релизы: перенесена текущая прошивка, сборка %s", m["build"])
        except (OSError, ValueError, KeyError):
            pass
    _save_state(st)


# ═════════════════════════════════ статус сервера (автообновление) ═════════════════════════════════
def server_status() -> dict:
    try:
        return json.loads((config.DATA_DIR / "updater.json").read_text())
    except (OSError, ValueError):
        return {}


def request_server_update(action: str, arg: str = "") -> None:
    """Команда автообновлению (контейнер updater, выполнит за ~10 с):
    now — проверить и обновить; rollback <коммит>; restart <web|bot|mtproxy|caddy>; prune — очистить Docker."""
    if action == "rollback" and not re.fullmatch(r"[0-9a-f]{7,40}", arg or ""):
        raise ReleaseError("нужен коммит для отката")
    if action == "restart" and arg not in ("web", "bot", "mtproxy", "caddy"):
        raise ReleaseError("служба: web, bot, mtproxy или caddy")
    if action not in ("now", "rollback", "restart", "prune"):
        raise ReleaseError("неизвестная команда")
    (config.DATA_DIR / "update-request").write_text(f"{action} {arg}".strip())
