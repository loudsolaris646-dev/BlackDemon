# BlackDemon Router — прошивка для Xiaomi AX3600

Прошивка на базе официального **OpenWrt 24.10** с клиентом **Podkop** (sing-box) и страницей **BlackDemon VPN** в веб-интерфейсе.

## Что внутри
- Имя роутера **BlackDemon**, тёмная тема, русский язык, часовой пояс Москвы.
- Wi-Fi: **BlackDemon** (2,4 ГГц) и **BlackDemon-5G**, пароль `blackdemon` — смените в «Сеть → Беспроводная сеть».
- Веб-интерфейс: http://192.168.1.1 → при первом входе задайте пароль администратора.
- Раздел **BlackDemon VPN**: вставьте ссылку подписки из бота [@BlackDemonkvn_bot](https://t.me/BlackDemonkvn_bot) → «Обновить и включить VPN». Роутер скачает серверы, выберет лучший и пустит через VPN заблокированные ресурсы; российские сайты — напрямую. Подписка обновляется автоматически.
- Ссылки: бот, кабинет https://app.blackdemon.online, сайт https://blackdemon.online, новости https://t.me/blackdemon_news, поддержка https://t.me/blackdemon_support2.

## Файлы
- `…-factory.ubi` — первая установка со стоковой прошивки Xiaomi.
- `…-sysupgrade.bin` — обновление, если на роутере уже стоит OpenWrt.

## Установка
**С OpenWrt:** Система → Резервная копия/прошивка → «Прошить новый образ» → `sysupgrade.bin`.

**Со стоковой прошивки Xiaomi** — по инструкции OpenWrt для AX3600 (получение SSH, затем `ubiformat` с `factory.ubi`):
https://openwrt.org/toh/xiaomi/ax3600
Нужна версия стоковой прошивки, для которой доступен SSH. Ошибка на этом шаге может сделать роутер неработоспособным до восстановления через Xiaomi Recovery Tool — делайте строго по инструкции.

## Командная строка (SSH)
```
blackdemon update https://sub.layersync.online/ВАШ_КЛЮЧ   # подключить подписку
blackdemon status                                        # состояние
blackdemon off                                           # выключить VPN
```
Podkop распространяется без изменений (GPL-2.0), его настройки — «Службы → Podkop».
