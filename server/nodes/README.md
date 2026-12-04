# Ноды BlackDemon — конфиг v2 (обход DPI/ТСПУ мобильных операторов)

## Что было не так в v1
- Маскировка «свой сайт на ноде» требовала nginx на `127.0.0.1:9443`. Reality обращается к этому сайту
  **при каждом подключении**; без него рукопожатие висит или рвётся — ровно то, что показала диагностика
  (`TLS handshake timeout` / `closed pipe` на всех портах, даже на s1, который раньше работал).
- В v2 своего сайта нет: Reality маскируется под крупный чужой сайт. Ничего ставить не нужно, нагрузки на VDS ноль.

## Схема на каждой ноде (одинаковая для 🇩🇪 s3, 🇵🇱 s2, 🇨🇦 s1)

| Порт | Инбаунд | SNI (имя сайта) | Зачем |
|---|---|---|---|
| 443 | Reality + Vision | www.microsoft.com | основной, быстрый |
| 8443 | Reality + XHTTP | www.microsoft.com | много коротких запросов — ТСПУ не «замораживает» соединение после 16 КБ |
| 2053 | Reality + Vision | vk.com | для мобильных белых списков: имя, которое оператор пропускает |

Приложение само проверяет все варианты (и «дроблёные» копии) и подключается к рабочему.

## 1. DNS
`s1.layersync.online` → IP Канады, `s2.layersync.online` → IP Польши, `s3.layersync.online` → IP Германии.
Только DNS (без проксирования Cloudflare). Сейчас **у s3 нет A-записи** — Германия не находится вообще.

## 2. Ноды (один раз на каждой)
```bash
sudo bash setup-node.sh 50     # Германия: лимит 50 ТБ/мес (учёт + предупреждение при 90%)
sudo bash setup-node.sh        # Польша, Канада
```
BBR и буферы под мобильные сети, файрвол (22, 443, 8443, 2053 и порт ноды 2222).
Если remnawave-node на другом порту: `NODE_PORT=xxxx sudo bash setup-node.sh`.
Если ставили v1 — nginx больше не нужен: `sudo systemctl disable --now nginx`.

## 3. Профили (Config Profiles)
Ключ Reality: старый из прежнего профиля ноды или новый — `docker exec remnanode xray x25519`.
Вставить `xray-de.json` / `xray-pl.json` / `xray-ca.json`, заменить `ВСТАВЬТЕ_ПРИВАТНЫЙ_КЛЮЧ_НОДЫ` (3 места),
сохранить. В **Nodes** у каждой ноды выбрать свой профиль и все три инбаунда.

## 4. Хосты (Hosts) — по три на страну
| Название | Инбаунд | Адрес : порт | SNI | Fingerprint | Flow / прочее |
|---|---|---|---|---|---|
| 🇩🇪 Германия | DE_REALITY_TCP | s3.layersync.online : 443 | www.microsoft.com | chrome | xtls-rprx-vision |
| 🇩🇪 Германия XHTTP | DE_REALITY_XHTTP | s3.layersync.online : 8443 | www.microsoft.com | chrome | path `/api/v2/stream`, extra ↓ |
| 🇩🇪 Германия WL | DE_REALITY_ALT | s3.layersync.online : 2053 | vk.com | chrome | xtls-rprx-vision |

То же для 🇵🇱 (`s2…`, `PL_…`) и 🇨🇦 (`s1…`, `CA_…`).
**Название хоста = страна ноды** (приложение группирует по флагу/названию): сейчас s1 подписан «Польша» — это Канада.
Short ID в хосте — пустой или `6ba85179e30d4fc2`. Старые хосты (10001–10003, srv-data-sync.pro) удалить.

XHTTP extra:
```json
{
  "xPaddingBytes": "100-1000",
  "xmux": { "maxConcurrency": "16-32", "maxConnections": 0, "cMaxReuseTimes": 0,
            "hMaxRequestTimes": "600-900", "hMaxReusableSecs": "1800-3000", "hKeepAlivePeriod": 0 }
}
```

## 5. Лимит Германии 50 ТБ
Nodes → Германия → Traffic limit: 50 TB, день сброса = день оплаты VDS. Торренты заблокированы на всех нодах.

## 6. Если оператор режет зарубежные IP — российский мост
Признак: на Wi-Fi нода работает, на мобильной — нет ни на одном порту.
Российский VDS, A-запись `bs.blackdemon.online` → его IP, на нём `sudo bash setup-bridge.sh <IP Германии>`.
Простой проброс 443/8443/2053; приложение само соберёт «Белые списки» через этот адрес.

## 7. Проверка
На ноде: `docker logs remnanode 2>&1 | grep -iE "reality|invalid" | tail` — `invalid connection` = не совпал ключ/shortId.
На телефоне: ⚙ → «Диагностика и логи», на мобильной сети и на Wi-Fi.
