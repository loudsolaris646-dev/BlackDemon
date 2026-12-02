# BlackDemon — Android-клиент на ядре Xray

Kotlin + Jetpack Compose, ядро **Xray-core** (AndroidLibXrayLite) + tun2socks (hev-socks5-tunnel).
Подписка — только с `sub.layersync.online`; автовыбор страны по пингу и доступности, живой пинг,
онлайн на нодах, синхронизация с панелью Remnawave, уведомления, автообновление, плитка в шторке.

## Готовый APK
**Actions → Build APK → последний запуск → Artifacts → BlackDemon-apk.**
Сборка запускается сама при каждом push и вручную (Run workflow).

Настройки: Settings → Secrets and variables → Actions
- Variables: `BOT_USERNAME` (без @), `SUPPORT_URL`, `SUB_PATH_PREFIX` (если ссылки подписки с префиксом)
- Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD` — ключ подписи. Без них APK подписан временным ключом:
  подходит для проверки, но обновления поверх такой сборки не установятся.

## Android Studio
1. Ядро: `bash scripts/build_xray_libs.sh` (нужен `ANDROID_NDK_HOME`) — или положите свой `libv2ray.aar`
   в `android/app/libs/` и запустите скрипт (соберёт только tun2socks).
2. File → Open → папка `android` → ▶ Run.

## Docker
`bash scripts/build_apk_docker.sh <username_бота>` → `BlackDemon-<версия>.apk`.
