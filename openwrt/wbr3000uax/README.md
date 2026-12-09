# BlackDemon Router — прошивка для Cudy WBR3000UAX v1

Прошивка на базе официального **OpenWrt 25.12** (mediatek/filogic, MT7981B) с собственной службой **BlackDemon VPN на ядре Xray** — без сторонних надстроек — и страницей **BlackDemon VPN** в веб-интерфейсе.

## Что внутри
- Имя роутера **BlackDemon**, тёмная тема, русский язык, часовой пояс Москвы.
- Wi-Fi: **BlackDemon** (2,4 ГГц) и **BlackDemon-5G**, пароль `blackdemon` — смените в «Сеть → Беспроводная сеть».
- Веб-интерфейс: http://192.168.1.1 → при первом входе задайте пароль администратора.
- Раздел **BlackDemon VPN**: вставьте ссылку подписки из бота [@BlackDemonkvn_bot](https://t.me/BlackDemonkvn_bot) → «Обновить и включить VPN». Роутер скачает серверы, выберет лучший и пустит через VPN заблокированные ресурсы; российские сайты — напрямую. Подписка обновляется автоматически.
- Ссылки: бот, кабинет https://app.blackdemon.online, сайт https://blackdemon.online, сообщество https://blackdemon.online/tg/chat, новости https://blackdemon.online/tg/news, поддержка https://t.me/blackdemon_support2.

## Файлы — выберите вариант под свой роутер
- `BlackDemon-Router-WBR3000UAX-ubootmod-<версия>-sysupgrade.itb` — если на роутере OpenWrt с загрузчиком ubootmod
  (в «Система → Обзор» модель «Cudy WBR3000UAX v1 (OpenWrt U-Boot layout)», или sysupgrade пишет `Device cudy,wbr3000uax-v1-ubootmod`).
- `BlackDemon-Router-WBR3000UAX-stock-<версия>-sysupgrade.bin` — если OpenWrt ставился через промежуточную прошивку Cudy
  (заводской загрузчик, устройство `cudy,wbr3000uax-v1`).

Ошибка «Device … not supported by this image» значит, что выбран не тот вариант. Не прошивайте принудительно —
разметка памяти у вариантов разная.

## Установка
**Если на роутере уже OpenWrt:** Система → Резервная копия/прошивка → «Прошить новый образ» → `sysupgrade.bin`
Обновление BlackDemon → BlackDemon: галочку «Сохранить настройки» **оставьте** — Wi-Fi, пароль, подписка и VPN сохранятся,
мастер настройки второй раз не откроется. Снимайте её только при переходе с другой прошивки (чистый OpenWrt и т. п.).

**Со стоковой прошивки Cudy** — два шага:
1. Скачайте промежуточную прошивку OpenWrt от Cudy для WBR3000UAX:
   https://www.cudy.com/blogs/faq/openwrt-software-download (папка WBR3000UAX). Заводская прошивка проверяет подпись,
   поэтому сначала ставится именно этот файл — через веб-интерфейс Cudy: «Обновление прошивки».
2. Зайдите на http://192.168.1.1 (уже OpenWrt) и прошейте `BlackDemon-…-sysupgrade.bin` как выше.

Если промежуточного образа для вашей ревизии в папке нет, напишите в поддержку Cudy с моделью и версией заводской прошивки.
Аварийное восстановление — TFTP + официальный `openwrt-<версия>-mediatek-filogic-cudy_wbr3000uax-v1-initramfs-kernel.bin`
(https://downloads.openwrt.org/releases/ → targets/mediatek/filogic) по инструкции OpenWrt для Cudy WR3000-серии.

## Обновления прошивки
Роутер не связан с серверами обновлений OpenWrt: «Attended Sysupgrade» и owut убраны.
- Прошивка обновляется только с **router.blackdemon.online** (наш VDS): «BlackDemon VPN → Прошивка» → «Обновить прошивку»,
  или галочка «Автообновление прошивки» (проверка раз в сутки ночью). По SSH: `blackdemon fw-check`, `blackdemon fw-update`.
- Перед установкой роутер проверяет SHA-256 и совместимость образа (`sysupgrade -T`); настройки, Wi-Fi и подписка сохраняются.
- Пакеты OpenWrt («Система → Программное обеспечение») тоже идут через наш домен: `https://router.blackdemon.online/openwrt/…`.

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
Как устроено: устройства из домашней сети → nftables TPROXY → Xray (балансировщик leastPing по всем серверам подписки,
упавший сервер сам выпадает) → заблокированное через VPN, российское напрямую. DNS — тоже через Xray, с запасным Яндекс DNS.
Режим «Что пускать через VPN»: только заблокированное или всё, кроме российских сайтов.
