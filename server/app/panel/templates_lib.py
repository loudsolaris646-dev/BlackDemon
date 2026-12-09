"""Готовые конфиги BlackDemon.

1) Профили нод (сервер Xray, загружаются в Remnawave как Config Profile).
2) Клиентские конфиги: роутер (tproxy) и мобильная сеть — с балансировкой по пингу,
   прямым доступом к российским сервисам и запасными транспортами против DPI/ТСПУ.
"""
import base64
import copy
import secrets
from urllib.parse import quote

from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey
from cryptography.hazmat.primitives.serialization import Encoding, PrivateFormat, PublicFormat, NoEncryption


# ---------------------------------------------------------------- ключи Reality
def _b64(b: bytes) -> str:
    return base64.urlsafe_b64encode(b).decode().rstrip("=")


def reality_keypair() -> tuple[str, str]:
    k = X25519PrivateKey.generate()
    priv = k.private_bytes(Encoding.Raw, PrivateFormat.Raw, NoEncryption())
    pub = k.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)
    return _b64(priv), _b64(pub)


def reality_public(private_key: str) -> str:
    raw = base64.urlsafe_b64decode(private_key + "=" * (-len(private_key) % 4))
    k = X25519PrivateKey.from_private_bytes(raw)
    return _b64(k.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw))


def short_ids(n: int = 4) -> list[str]:
    # разная длина shortId — лишний признак для фильтра не даём
    return [secrets.token_hex(k) for k in (8, 4, 6, 2)[:n]]


def rand_path() -> str:
    return "/" + secrets.token_urlsafe(9).replace("-", "").replace("_", "")[:12].lower()


# ---------------------------------------------------------------- маскировочные SNI
# Для Reality сайт-донор должен: поддерживать TLS 1.3 + H2, не редиректить, и лучше всего
# стоять в той же сети (ASN), что и нода. Список — стартовые варианты, проверяй под свою ноду.
SNI_SUGGESTIONS = [
    "www.microsoft.com", "dl.google.com", "www.apple.com", "swdist.apple.com",
    "www.samsung.com", "gateway.icloud.com", "www.nvidia.com", "cdn.discordapp.com",
]

TEMPLATES = {
    "mobile-max": {
        "title": "Мобильная сеть MAX (3 транспорта)",
        "desc": "VLESS Reality: Vision :443 + XHTTP :8443 + XHTTP packet-up :2053. Основной профиль: если ТСПУ режет "
                "один транспорт (заморозка TCP после ~16 КБ, блок по SNI), клиент сам уходит на другой.",
        "inbounds": ["tcp", "xhttp", "xhttp_up"],
    },
    "router-stable": {
        "title": "Роутер / домашний интернет",
        "desc": "Vision :443 + XHTTP Reality. Минимум накладных расходов, максимальная скорость для проводных провайдеров.",
        "inbounds": ["tcp", "xhttp"],
    },
    "xhttp-only": {
        "title": "XHTTP Reality (антизаморозка)",
        "desc": "Только XHTTP (:443 auto + :2053 packet-up): трафик режется на множество коротких HTTP-запросов — "
                "не попадает под заморозку длинных TLS-сессий на мобильных операторах.",
        "inbounds": ["xhttp", "xhttp_up"],
    },
    "vision-only": {
        "title": "Reality Vision :443 (классика)",
        "desc": "Один inbound VLESS + XTLS-Vision + Reality на 443. Самый быстрый, совместим со всеми клиентами.",
        "inbounds": ["tcp"],
    },
}

TEMPLATE_PARAMS = {
    "sni": "www.microsoft.com",
    "port_tcp": 443,
    "port_xhttp": 8443,
    "port_up": 2053,
    "block_ru": False,        # True — нода режет запросы к российским IP (РФ-сервисы не увидят IP ноды)
    "block_torrent": True,
}


def node_profile(template: str, params: dict | None = None) -> dict:
    """Собирает серверный конфиг Xray (для Remnawave Config Profile)."""
    if template not in TEMPLATES:
        raise ValueError("Неизвестный шаблон")
    p = {**TEMPLATE_PARAMS, **(params or {})}
    sni = str(p["sni"]).strip()
    priv = p.get("private_key") or reality_keypair()[0]
    sids = p.get("short_ids") or short_ids()
    reality = {
        "show": False,
        "dest": f"{sni}:443",
        "xver": 0,
        "serverNames": [sni],
        "privateKey": priv,
        "shortIds": [""] + sids if p.get("allow_empty_sid") else sids,
        # Отсекаем клиентов со старым/подозрительным временем — защита от активного зондирования
        "maxTimeDiff": 120000,
    }
    sniff = {"enabled": True, "destOverride": ["http", "tls", "quic"], "routeOnly": True}
    sockopt = {"tcpFastOpen": True, "tcpKeepAliveIdle": 100, "tcpcongestion": "bbr"}
    inbounds = []
    kinds = TEMPLATES[template]["inbounds"]
    if "tcp" in kinds:
        inbounds.append({
            "tag": "BD_VISION", "listen": "0.0.0.0", "port": int(p["port_tcp"]), "protocol": "vless",
            "settings": {"clients": [], "decryption": "none"},
            "sniffing": sniff,
            "streamSettings": {"network": "tcp", "security": "reality",
                               "realitySettings": copy.deepcopy(reality), "sockopt": sockopt},
        })
    if "xhttp" in kinds:
        inbounds.append({
            "tag": "BD_XHTTP", "listen": "0.0.0.0",
            "port": int(p["port_xhttp"] if "tcp" in kinds else p["port_tcp"]),
            "protocol": "vless",
            "settings": {"clients": [], "decryption": "none"},
            "sniffing": sniff,
            "streamSettings": {
                "network": "xhttp", "security": "reality",
                "realitySettings": copy.deepcopy(reality),
                "xhttpSettings": {"path": p.get("xhttp_path") or rand_path(), "mode": "auto",
                                  "extra": {"xPaddingBytes": "100-1000", "noSSEHeader": False,
                                            "scMaxEachPostBytes": 1000000, "scMaxBufferedPosts": 30}},
                "sockopt": sockopt,
            },
        })
    if "xhttp_up" in kinds:
        # packet-up: только короткие POST/GET — самый «скучный» для DPI вид HTTP-трафика
        inbounds.append({
            "tag": "BD_XHTTP_UP", "listen": "0.0.0.0", "port": int(p.get("port_up") or p.get("port_grpc") or 2053),
            "protocol": "vless",
            "settings": {"clients": [], "decryption": "none"},
            "sniffing": sniff,
            "streamSettings": {
                "network": "xhttp", "security": "reality",
                "realitySettings": copy.deepcopy(reality),
                "xhttpSettings": {"path": p.get("xhttp_up_path") or rand_path(), "mode": "packet-up",
                                  "extra": {"xPaddingBytes": "100-1000", "scMaxEachPostBytes": 1000000,
                                            "scMaxBufferedPosts": 30}},
                "sockopt": sockopt,
            },
        })
    rules = [{"type": "field", "ip": ["geoip:private"], "outboundTag": "BLOCK"}]
    if p.get("block_torrent", True):
        rules.append({"type": "field", "protocol": ["bittorrent"], "outboundTag": "BLOCK"})
    if p.get("block_ru"):
        rules.append({"type": "field", "ip": ["geoip:ru"], "outboundTag": "BLOCK"})
        rules.append({"type": "field", "domain": ["regexp:.*\\.ru$", "regexp:.*\\.su$", "regexp:.*\\.xn--p1ai$"],
                      "outboundTag": "BLOCK"})
    return {
        "log": {"loglevel": "warning"},
        "inbounds": inbounds,
        "outbounds": [
            {"tag": "DIRECT", "protocol": "freedom", "streamSettings": {"sockopt": {"domainStrategy": "UseIPv4"}}},
            {"tag": "BLOCK", "protocol": "blackhole"},
        ],
        "routing": {"domainStrategy": "IPIfNonMatch", "rules": rules},
        "policy": {"levels": {"0": {"handshake": 4, "connIdle": 300, "uplinkOnly": 1, "downlinkOnly": 1,
                                    "bufferSize": 64}}},
    }


# ---------------------------------------------------------------- разбор профиля Remnawave
def profile_endpoints(profile_cfg: dict) -> list[dict]:
    """Достаёт из серверного профиля всё, что нужно клиенту для каждого Reality-инбаунда."""
    out = []
    for ib in profile_cfg.get("inbounds", []):
        if ib.get("protocol") != "vless":
            continue
        ss = ib.get("streamSettings") or {}
        if ss.get("security") != "reality":
            continue
        rs = ss.get("realitySettings") or {}
        priv = rs.get("privateKey")
        if not priv:
            continue
        sids = [s for s in rs.get("shortIds", []) if s] or [""]
        net = ss.get("network", "tcp")
        net = "tcp" if net == "raw" else net
        mode = (ss.get("xhttpSettings") or {}).get("mode", "auto") if net in ("xhttp", "splithttp") else ""
        label = {"tcp": "Vision", "grpc": "gRPC"}.get(net) or ("XHTTP-UP" if mode == "packet-up" else "XHTTP")
        out.append({
            "tag": ib.get("tag"), "port": ib.get("port"), "network": net, "mode": mode, "label": label,
            "sni": (rs.get("serverNames") or [""])[0], "pbk": reality_public(priv), "sid": sids[0],
            "path": (ss.get("xhttpSettings") or {}).get("path", "/"),
            "serviceName": (ss.get("grpcSettings") or {}).get("serviceName", ""),
        })
    return out


# ---------------------------------------------------------------- клиентские конфиги
RU_DOMAINS = ["geosite:category-ru", "domain:ru", "domain:su", "domain:xn--p1ai",
              "domain:yandex.net", "domain:yastatic.net", "domain:vk.com", "domain:userapi.com",
              "domain:mycdn.me", "domain:ok.ru", "domain:sberbank.com", "domain:tinkoff.ru",
              "domain:gosuslugi.ru", "domain:wildberries.ru", "domain:ozon.ru", "domain:avito.st"]

CLIENT_DEFAULTS = {
    "ru_direct": True,          # российские сайты/IP — напрямую (не видят VPN, не тратят трафик ноды)
    "block_ads": True,
    "block_quic": True,         # QUIC (UDP/443) к зарубежным сайтам режем — браузер уйдёт на TCP через туннель
    "fingerprint": "chrome",
    "probe_interval": "30s",
}


def _outbound(tag: str, node_addr: str, ep: dict, uid: str, mode: str, fp: str) -> dict:
    flow = "xtls-rprx-vision" if ep["network"] == "tcp" else ""
    ss = {
        "network": ep["network"], "security": "reality",
        "realitySettings": {"serverName": ep["sni"], "fingerprint": fp, "publicKey": ep["pbk"],
                            "shortId": ep["sid"], "spiderX": "/"},
        "sockopt": {"tcpKeepAliveIdle": 30 if mode == "mobile" else 100, "tcpFastOpen": True},
    }
    if mode == "router":
        ss["sockopt"]["mark"] = 255
    if ep["network"] == "xhttp":
        ss["xhttpSettings"] = {"path": ep["path"], "mode": ep.get("mode") or "auto",
                               "extra": {"xmux": {"maxConcurrency": "16-32", "cMaxReuseTimes": "64-128",
                                                  "hMaxRequestTimes": "600-900", "hKeepAlivePeriod": 0}}}
    if ep["network"] == "grpc":
        ss["grpcSettings"] = {"serviceName": ep["serviceName"], "multiMode": True,
                              "idle_timeout": 60, "health_check_timeout": 20}
    return {"tag": tag, "protocol": "vless",
            "settings": {"vnext": [{"address": node_addr, "port": ep["port"],
                                    "users": [{"id": uid, "encryption": "none", "flow": flow}]}]},
            "streamSettings": ss}


def client_config(pairs: list[tuple[dict, list[dict]]], user_uuid: str, mode: str = "router",
                  opts: dict | None = None) -> dict:
    """pairs: [(node{name,address}, profile_endpoints(...))], mode: router|mobile."""
    o = {**CLIENT_DEFAULTS, **(opts or {})}
    if mode == "mobile":
        # на мобильной сети первым пробуем XHTTP — он устойчивее к заморозке сессий
        order = {"XHTTP": 0, "XHTTP-UP": 1, "Vision": 2, "gRPC": 3}
    else:
        order = {"Vision": 0, "XHTTP": 1, "XHTTP-UP": 2, "gRPC": 3}
    outbounds, tags = [], []
    nodes = [n for n, _ in pairs]
    for n, endpoints in pairs:
        for ep in sorted(endpoints, key=lambda e: order.get(e.get("label"), 9)):
            tag = f"px-{n['name']}-{ep.get('label') or ep['network']}".replace(" ", "_")[:48]
            outbounds.append(_outbound(tag, n["address"], ep, user_uuid, mode, o["fingerprint"]))
            tags.append(tag)
    if not tags:
        raise ValueError("Нет нод или Reality-инбаундов для сборки конфига")
    def so(**kw):
        o = {"domainStrategy": "UseIPv4", **kw}
        if mode == "router":
            o["mark"] = 255
        return {"sockopt": o}

    outbounds += [
        {"tag": "direct", "protocol": "freedom", "streamSettings": so()},
        {"tag": "block", "protocol": "blackhole", "settings": {"response": {"type": "http"}}},
        {"tag": "dns-out", "protocol": "dns", "streamSettings": {"sockopt": {"mark": 255}} if mode == "router" else {}},
    ]

    rules = []
    if mode == "router":
        rules.append({"type": "field", "inboundTag": ["dns-in"], "outboundTag": "dns-out"})
    rules += [
        {"type": "field", "ip": ["1.1.1.1", "1.0.0.1", "8.8.8.8"], "balancerTag": "auto"},
        {"type": "field", "ip": ["77.88.8.8", "77.88.8.1"], "outboundTag": "direct"},
        {"type": "field", "ip": ["geoip:private"], "outboundTag": "direct"},
        # адреса самих нод — всегда напрямую, иначе петля
        {"type": "field", "domain": [f"full:{n['address']}" for n in nodes if not n["address"][0].isdigit()] or
         ["full:localhost"], "outboundTag": "direct"},
    ]
    ip_nodes = [n["address"] for n in nodes if n["address"][0].isdigit()]
    if ip_nodes:
        rules.append({"type": "field", "ip": ip_nodes, "outboundTag": "direct"})
    if o["block_ads"]:
        rules.append({"type": "field", "domain": ["geosite:category-ads-all"], "outboundTag": "block"})
    if o["ru_direct"]:
        rules.append({"type": "field", "domain": RU_DOMAINS, "outboundTag": "direct"})
        rules.append({"type": "field", "ip": ["geoip:ru"], "outboundTag": "direct"})
    if o["block_quic"]:
        rules.append({"type": "field", "network": "udp", "port": "443", "outboundTag": "block"})
    rules.append({"type": "field", "network": "tcp,udp", "balancerTag": "auto"})

    cfg = {
        "log": {"loglevel": "warning"},
        "dns": {
            "servers": [
                {"address": "https://1.1.1.1/dns-query", "skipFallback": False},
                {"address": "https://77.88.8.8/dns-query", "domains": RU_DOMAINS, "skipFallback": True},
                "localhost",
            ],
            "queryStrategy": "UseIPv4",
            "disableFallbackIfMatch": True,
        },
        "inbounds": [],
        "outbounds": outbounds,
        "routing": {
            "domainStrategy": "IPIfNonMatch",
            "balancers": [{"tag": "auto", "selector": ["px-"], "strategy": {"type": "leastPing"},
                           "fallbackTag": tags[0]}],
            "rules": rules,
        },
        "observatory": {"subjectSelector": ["px-"], "probeUrl": "https://www.gstatic.com/generate_204",
                        "probeInterval": o["probe_interval"] if mode == "router" else "60s",
                        "enableConcurrency": True},
        "policy": {"levels": {"0": {"handshake": 4, "connIdle": 300, "uplinkOnly": 1, "downlinkOnly": 1}}},
    }
    sniff = {"enabled": True, "destOverride": ["http", "tls", "quic"], "routeOnly": True}
    if mode == "router":
        cfg["inbounds"] = [
            {"tag": "tproxy-in", "port": 12345, "protocol": "dokodemo-door",
             "settings": {"network": "tcp,udp", "followRedirect": True},
             "streamSettings": {"sockopt": {"tproxy": "tproxy", "mark": 255}}, "sniffing": sniff},
            {"tag": "dns-in", "port": 5353, "listen": "127.0.0.1", "protocol": "dokodemo-door",
             "settings": {"address": "1.1.1.1", "port": 53, "network": "tcp,udp"}},
            {"tag": "socks-in", "port": 10808, "listen": "0.0.0.0", "protocol": "socks",
             "settings": {"udp": True}, "sniffing": sniff},
        ]
    else:
        cfg["inbounds"] = [
            {"tag": "socks", "port": 10808, "listen": "127.0.0.1", "protocol": "socks",
             "settings": {"udp": True}, "sniffing": sniff},
            {"tag": "http", "port": 10809, "listen": "127.0.0.1", "protocol": "http", "sniffing": sniff},
        ]
    return cfg


def share_links(nodes: list[dict], endpoints: list[dict], user_uuid: str, fp: str = "chrome",
                remark: str | None = None) -> list[str]:
    links = []
    for n in nodes:
        for ep in endpoints:
            q = {"type": ep["network"], "security": "reality", "encryption": "none", "pbk": ep["pbk"],
                 "sid": ep["sid"], "sni": ep["sni"], "fp": fp}
            if ep["network"] == "tcp":
                q["flow"] = "xtls-rprx-vision"
            if ep["network"] == "xhttp":
                q["path"] = ep["path"]
                q["mode"] = ep.get("mode") or "auto"
            if ep["network"] == "grpc":
                q["serviceName"] = ep["serviceName"]
                q["mode"] = "multi"
            qs = "&".join(f"{k}={quote(str(v), safe='')}" for k, v in q.items())
            name = quote(remark or f"BlackDemon {n['name']} {ep['network'].upper()}")
            links.append(f"vless://{user_uuid}@{n['address']}:{ep['port']}?{qs}#{name}")
    return links
