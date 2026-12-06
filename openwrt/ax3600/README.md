# BlackDemon Router — прошивка для Xiaomi AX3600

Прошивка на базе официального **OpenWrt 24.10** с клиентом **Podkop** (sing-box) и страницей **BlackDemon VPN** в веб-интерфейсе.

## Что внутри
- Имя роутера **BlackDemon**, тёмная тема, русский язык, часовой пояс Москвы.
- Wi-Fi: **BlackDemon** (2,4 ГГц) и **BlackDemon-5G**, пароль `blackdemon` — смените в «Сеть → Беспроводная сеть».
- Веб-интерфейс: http://192.168.1.1 → при первом входе задайте пароль администратора.
- Раздел **BlackDemon VPN**: вставьте ссылку подписки из бота [@BlackDemonkvn_bot](https://t.me/BlackDemonkvn_bot) → «Обновить и включить VPN». Роутер скачает серверы, выберет лучший и пустит через VPN заблокированные ресурсы; российские сайты — напрямую. Подписка обновляется автоматически.
- Ссылки: бот, кабинет https://app.blackdemon.online, сайт https://blackdemon.online, новости https://t.me/blackdemon_hub/1, поддержка https://t.me/blackdemon_support2.

## Файл
- `BlackDemon-Router-AX3600-<версия>-sysupgrade.bin` — прошивка BlackDemon.

## Установка
**Если на роутере уже OpenWrt:** Система → Резервная копия/прошивка → «Прошить новый образ» → `sysupgrade.bin`
(галочку «Сохранить настройки» лучше снять, чтобы применились настройки BlackDemon).

**Со стоковой прошивки Xiaomi** — два шага:
1. По инструкции OpenWrt для AX3600 получить SSH и записать **официальный** образ первой установки
   `openwrt-<версия>-qualcommax-ipq807x-xiaomi_ax3600-initramfs-factory.ubi`
   (https://downloads.openwrt.org/releases/ → targets/qualcommax/ipq807x). Инструкция: https://openwrt.org/toh/xiaomi/ax3600
2. Зайти на http://192.168.1.1 и прошить `BlackDemon-…-sysupgrade.bin` как выше.

Нужна версия стоковой прошивки, для которой доступен SSH. Ошибка на шаге 1 может потребовать восстановления
через Xiaomi Recovery Tool — делайте строго по инструкции.

## Первоначальная настройка
При первом входе на http://192.168.1.1 открывается **мастер настройки**: пароль администратора → подключение к интернету
(автоматически / PPPoE / статический IP) → имя и пароль Wi-Fi → ссылка подписки VPN. Позже он доступен в «BlackDemon → Мастер настройки».
По SSH то же самое: `blackdemon-setup`.

## Командная строка (SSH)
```
blackdemon-setup                                         # мастер настройки в терминале
blackdemon update https://sub.layersync.online/ВАШ_КЛЮЧ   # подключить подписку
blackdemon status                                        # состояние
blackdemon off                                           # выключить VPN
```
Podkop распространяется без изменений (GPL-2.0), его настройки — «Службы → Podkop».
