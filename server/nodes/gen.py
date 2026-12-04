"""Генератор профилей Xray для нод Remnawave (Config Profiles). Запуск: python3 gen.py"""
import json

NODES = {
    "de": {"name": "Германия", "domain": "s3.layersync.online"},
    "pl": {"name": "Польша", "domain": "s2.layersync.online"},
    "ca": {"name": "Канада", "domain": "s1.layersync.online"},
}
# Сайт-маскировка на самой ноде (self-steal): nginx отдаёт лёгкую статику с настоящим сертификатом домена ноды.
# Активная проверка ТСПУ видит обычный сайт sX.layersync.online, а не VPN. Статика — почти ноль нагрузки на VDS.
MASK = "127.0.0.1:9443"
# Второй вариант маскировки — чужой крупный сайт (на случай, если оператор пускает только известные SNI).
ALT_DEST = "www.google.com:443"
ALT_SNI = ["www.google.com"]


def reality(server_names, dest, short_ids):
    return {
        "show": False,
        "dest": dest,
        "xver": 0,
        "serverNames": server_names,
        "privateKey": "ВСТАВЬТЕ_ПРИВАТНЫЙ_КЛЮЧ_НОДЫ",   # xray x25519 → Private key (свой у каждой ноды)
        "shortIds": short_ids,
        "maxTimeDiff": 120000,
    }


def profile(code, n):
    dom = n["domain"]
    sids = ["", "6ba85179e30d4fc2", "a1"]
    sniff = {"enabled": True, "destOverride": ["http", "tls", "quic"], "routeOnly": True}
    xhttp = {
        "mode": "auto",                       # клиент сам выберет packet-up/stream-up — дробит поток против «заморозки 16 КБ»
        "path": "/api/v2/stream",
        "host": "",
        "xPaddingBytes": "100-1000",          # случайный паддинг — нет постоянного размера запросов
        "scMaxEachPostBytes": "500000-1000000",
        "scMaxBufferedPosts": 30,
        "scStreamUpServerSecs": "20-80",
        "noSSEHeader": False,
    }
    return {
        "log": {"loglevel": "warning"},
        "inbounds": [
            {   # 1. основной: Reality + Vision на 443, маскировка — свой сайт ноды
                "tag": f"{code.upper()}_REALITY_TCP",
                "listen": "0.0.0.0", "port": 443, "protocol": "vless",
                "settings": {"clients": [], "decryption": "none"},
                "streamSettings": {
                    "network": "raw", "security": "reality",
                    "realitySettings": reality([dom], MASK, sids),
                    "rawSettings": {"acceptProxyProtocol": False},
                    "sockopt": {"tcpFastOpen": True, "tcpKeepAliveIdle": 30, "tcpNoDelay": True},
                },
                "sniffing": sniff,
            },
            {   # 2. Reality + XHTTP на 8443: много коротких HTTP-запросов вместо одного потока — обход лимита ТСПУ на соединение
                "tag": f"{code.upper()}_REALITY_XHTTP",
                "listen": "0.0.0.0", "port": 8443, "protocol": "vless",
                "settings": {"clients": [], "decryption": "none"},
                "streamSettings": {
                    "network": "xhttp", "security": "reality",
                    "realitySettings": reality([dom], MASK, sids),
                    "xhttpSettings": xhttp,
                    "sockopt": {"tcpFastOpen": True, "tcpNoDelay": True},
                },
                "sniffing": sniff,
            },
            {   # 3. запасной: Reality с SNI крупного сайта на 2053 — если оператор пропускает только «известные» имена
                "tag": f"{code.upper()}_REALITY_ALT",
                "listen": "0.0.0.0", "port": 2053, "protocol": "vless",
                "settings": {"clients": [], "decryption": "none"},
                "streamSettings": {
                    "network": "raw", "security": "reality",
                    "realitySettings": reality(ALT_SNI, ALT_DEST, sids),
                    "sockopt": {"tcpFastOpen": True, "tcpNoDelay": True},
                },
                "sniffing": sniff,
            },
        ],
        "outbounds": [
            {"tag": "DIRECT", "protocol": "freedom", "settings": {"domainStrategy": "UseIPv4"}},
            {"tag": "BLOCK", "protocol": "blackhole"},
        ],
        "routing": {
            "domainStrategy": "IPIfNonMatch",
            "rules": [
                {"type": "field", "ip": ["geoip:private"], "outboundTag": "BLOCK"},
                {"type": "field", "protocol": ["bittorrent"], "outboundTag": "BLOCK"},   # торренты — бан хостера и расход 50 ТБ
            ],
        },
        "policy": {
            "levels": {"0": {"handshake": 6, "connIdle": 600, "uplinkOnly": 2, "downlinkOnly": 5, "bufferSize": 512}},
            "system": {"statsInboundUplink": True, "statsInboundDownlink": True},
        },
    }


for code, n in NODES.items():
    with open(f"xray-{code}.json", "w", encoding="utf-8") as f:
        json.dump(profile(code, n), f, ensure_ascii=False, indent=2)
    # копия для проверки `xray run -test` (с тестовым ключом)
    test = profile(code, n)
    for ib in test["inbounds"]:
        ib["streamSettings"]["realitySettings"]["privateKey"] = "aGSYystUbf59_9_6LKRxD27rmSW_-2_nyd9YG_Gwbks"
    with open(f"test-{code}.json", "w", encoding="utf-8") as f:
        json.dump(test, f, indent=2)
print("ok")
