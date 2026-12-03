# BlackDemon — сервер (бот, кабинет, API, сайт обновлений)

Один VDS, один `docker compose up -d`:

| Домен | Что там |
|---|---|
| `blackdemon.online` | сайт и **личный кабинет** (`/cabinet`) |
| `api.layersync.online` | **API приложения** (`/v1/...`), приём оплаты ЮMoney |
| `app.blackdemon.online` | скачать приложение, `/update/latest.json`, зеркало APK, `/import/<id>` |
| `sub.layersync.online` | подписки — по умолчанию остаются на сервере панели (см. ниже) |
| Telegram | бот **@BlackDemonkvn_bot** |

Всё оформлено в концепции «Затмение»: «Ты в тени», порталы, ранги.

## 1. DNS
A-записи на IP нового VDS: `blackdemon.online`, `www.blackdemon.online`, `api.layersync.online`, `app.blackdemon.online`.
`sub.layersync.online` **не трогай**, пока подписки отдаёт панель.

## 2. Установка на VDS (Ubuntu 22.04/24.04)
```bash
curl -fsSL https://get.docker.com | sh
git clone -b server --depth 1 https://github.com/loudsolaris646-dev/BlackDemon.git /opt/BlackDemon
cd /opt/BlackDemon/server
cp .env.example .env && nano .env     # заполни токены (см. ниже)
docker compose up -d --build
docker compose logs -f bot web        # проверить, что всё поднялось
```
Сертификаты HTTPS Caddy выпустит сам, когда DNS начнёт смотреть на сервер.

## 3. Что вписать в `.env`
- **BOT_TOKEN** — токен бота из @BotFather. Старый бот нужно **остановить** (два процесса на одном токене мешают друг другу).
- **ADMIN_IDS** — твой Telegram ID (узнать: @userinfobot).
- **REMNA_URL** — адрес панели, например `https://srv-data-sync.pro`.
- **REMNA_TOKEN** — в панели Remnawave 3.4.11: *Настройки → API Tokens → Создать*.
- **REMNA_SQUADS** — uuid внутренних сквадов, в которые добавлять новых пользователей (Internal Squads в панели). Без них новые пользователи не увидят серверы.
- **REMNA_EXTRA_HEADERS** — только если панель закрыта дополнительной защитой (cookie/ключ).
- **YOOMONEY_WALLET / YOOMONEY_SECRET** — номер кошелька и секрет HTTP-уведомлений.
- **SECRET_KEY** — `openssl rand -hex 32`. Не меняй после запуска: им зашифрованы пароли кабинета.

## 4. ЮMoney
1. Зайди в https://yoomoney.ru/transfer/myservices/http-notification
2. Адрес уведомлений: `https://api.layersync.online/yoomoney/notify`
3. Включи «отправлять HTTP-уведомления», скопируй **секрет** в `YOOMONEY_SECRET`.
4. Кнопка «Протестировать» должна получить ответ (неподписанный тест вернёт `bad signature` — это нормально).

Метка платежа сама говорит, что оплачено:
`<shortUuid>:<тариф>` — из приложения, `p:<id>:<тариф>:…` — из бота/кабинета, `t:<id>:…` — пополнение баланса.
Повторные уведомления не продлевают дважды. Если заплатили меньше цены — сумма уходит на баланс.

## 5. Тарифы
Свои тарифы — в `data/plans.json` (скопируй `plans.json` как образец): код, название, дни, цена в звёздах и рублях.
Скидка и «в месяц» считаются сами. После правки: `docker compose restart web bot`.
Файл в `data/` автообновление не трогает.

## Автообновление из GitHub
Контейнер `updater` раз в 5 минут проверяет ветку `server`. Появился новый коммит — забирает его,
пересобирает бота и сайт и присылает админу в Telegram «🌑 BlackDemon обновлён: …».
Если сборка не удалась — продолжает работать прежняя версия, а админу приходит предупреждение.
Настройки в `.env`: `REPO_DIR` (куда клонирован репозиторий, по умолчанию `/opt/BlackDemon`), `UPDATE_BRANCH`, `UPDATE_INTERVAL`.
Свои правки держи в `.env` и `data/` — остальные файлы при обновлении приводятся к версии из GitHub.

## 6. Бот и Mini App
Вместо кнопочного меню — **Mini App** (`https://blackdemon.online/miniapp`): кнопка «🌑 Открыть BlackDemon» в сообщении бота и кнопка меню чата (ставится автоматически при запуске).
Вкладки: **Тень** (статус, срок, баланс, трафик, устройства) · **Ранги** (звёзды / карта ЮMoney / с баланса, пополнение) · **Скачать** (APK, добавить подписку, ссылка для других клиентов) · **Профиль** (логин и пароль кабинета, устройства с отвязкой, поддержка).
Пользователь подтверждается подписью Telegram (initData) — подделать чужой профиль нельзя.
Новый пользователь получает `TRIAL_DAYS` пробных дней.

**Чтобы Mini App открывался сразу, без чата** — включи «главный Mini App» в @BotFather (один раз):
`/mybots` → бот → *Bot Settings* → *Configure Mini App* → *Enable Mini App* → адрес `https://blackdemon.online/miniapp`.
После этого:
- в профиле бота и на стартовом экране чата появится кнопка **«Открыть»** — новый пользователь жмёт её вместо /start;
- все ссылки сайта, кабинета и приложения ведут на `t.me/BlackDemonkvn_bot?startapp=…` и открывают Mini App сразу на нужной вкладке
  (`?startapp=ranks` — ранги, `app` — скачать, `me` — профиль).
Само сообщение /start по правилам Telegram не может открыть Mini App без нажатия — поэтому в ответе одна большая кнопка.

Команды админа:
- `/stats` — аккаунты и оплаты
- `/broadcast Заголовок` + с новой строки текст — рассылка в бот и в уведомления приложения
- `/give <tg_id> <дней>` — подарить дни
- `/addbal <tg_id> <₽>` — пополнить баланс

## 7. Приложение
API полностью совместим с текущим приложением BlackDemon (`/v1/sync`, `/v1/account`, `/v1/plans`, `/v1/nodes`, `/v1/notifications`, `DELETE /v1/devices/<hwid>`).
В `/v1/account` добавлены `balance`, `tariff` и `cabinet {login, password, url}` — приложение показывает их в «Профиле».
Ноды с `WL` в имени показываются в приложении как мост «белых списков».

Сайт обновлений каждые 10 минут забирает свежую сборку из GitHub Releases (`app-latest`), проверяет SHA-256 и раздаёт APK со своего домена — обновления работают, даже если GitHub недоступен.

## 8. Подписки на этом же сервере (по желанию)
Раскомментируй блок `sub.layersync.online` в `Caddyfile`, задай `SUB_UPSTREAM` (адрес страницы подписок панели), `docker compose restart caddy`, и только потом переводи DNS.

## Данные и бэкап
Всё хранится в `./data` (SQLite `blackdemon.db` и зеркало APK). Бэкап: `cp -r data data.bak`.
Пользователи, сроки и устройства — в панели Remnawave; бот находит существующих пользователей по Telegram ID.
