"""Генератор профилей Xray для нод Remnawave (Config Profiles). Запуск: python3 gen.py"""
import json

NODES = {
    "pl": {"name": "Польша", "domain": "s1.layersync.online"},
    "de": {"name": "Германия", "domain": "s2.layersync.online"},   # лимит 50 ТБ/мес
    "ca": {"name": "Канада", "domain": "s3.layersync.online"},
}
# Маскировка без нагрузки на VDS: Reality «одалживает» TLS у крупного чужого сайта (dest), своего сайта на ноде нет.
# Reality обращается к dest при КАЖДОМ подключении — только надёжные сайты с TLS 1.3 + X25519 + h2.
# Приоритет — мобильные сети: на 443 и 8443 имя из российских белых списков (vk.com) — ТСПУ его пропускает
# даже в режиме белых списков; 2053 — классическая маскировка под microsoft для Wi-Fi/домашнего интернета.
WL_DEST, WL_SNI = "vk.com:443", ["vk.com", "m.vk.com", "id.vk.com"]
WIFI_DEST, WIFI_SNI = "www.microsoft.com:443", ["www.microsoft.com"]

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
    sids = ["", "6ba85179e30d4fc2"]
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
            {   # 1. основной (мобильные сети): Reality + Vision на 443, маскировка под vk.com
                "tag": f"{code.upper()}_REALITY_TCP",
                "listen": "0.0.0.0", "port": 443, "protocol": "vless",
                "settings": {"clients": [], "decryption": "none"},
                "streamSettings": {
                    "network": "raw", "security": "reality",
                    "realitySettings": reality(WL_SNI, WL_DEST, sids),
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
                    "realitySettings": reality(WL_SNI, WL_DEST, sids),
                    "xhttpSettings": xhttp,
                    "sockopt": {"tcpFastOpen": True, "tcpNoDelay": True},
                },
                "sniffing": sniff,
            },
            {   # 3. Wi-Fi/домашний интернет: Reality + Vision на 2053, маскировка под www.microsoft.com
                "tag": f"{code.upper()}_REALITY_WIFI",
                "listen": "0.0.0.0", "port": 2053, "protocol": "vless",
                "settings": {"clients": [], "decryption": "none"},
                "streamSettings": {
                    "network": "raw", "security": "reality",
                    "realitySettings": reality(WIFI_SNI, WIFI_DEST, sids),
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
                # Российские сервисы не должны видеть зарубежный IP VPN: клиент шлёт их напрямую (приложение и шаблон
                # подписки). Если такой запрос всё же пришёл на ноду — не выпускаем его с зарубежного IP.
                {"type": "field", "domain": ["geosite:category-ru", "geosite:category-gov-ru", "geosite:category-bank-ru",
                                             "geosite:yandex", "geosite:vk", "geosite:mailru",
                                             "regexp:\\.ru$", "regexp:\\.su$", "regexp:\\.xn--p1ai$"], "outboundTag": "BLOCK"},
                {"type": "field", "ip": ["geoip:ru"], "outboundTag": "BLOCK"},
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
