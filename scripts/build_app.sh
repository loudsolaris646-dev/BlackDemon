#!/usr/bin/env bash
# Сборка Android-приложения BlackDemon из терминала (Ubuntu / WSL / macOS).
#   scripts/build_app.sh <bot_username> [support_url]
#   SUB_PATH_PREFIX=sub scripts/build_app.sh ...   — если ссылки подписки вида sub.layersync.online/sub/<id>
# То же самое можно сделать в Android Studio: File → Open → папка android → Build → Generate Signed APK.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
AND="$ROOT/android"
say() { echo -e "\e[36m==>\e[0m $*"; }
die() { echo -e "\e[31m✘ $*\e[0m" >&2; exit 1; }

BOT="${1:-}"; SUPPORT="${2:-}"
[[ -n "$BOT" ]] || read -rp "Username бота (без @): " BOT

say "Проверка инструментов"
command -v java >/dev/null || die "Нет Java 17 (sudo apt install openjdk-17-jdk)"
command -v keytool >/dev/null || die "Нет keytool (входит в JDK)"
[[ -n "${ANDROID_HOME:-}" ]] || die "Не задан ANDROID_HOME (путь к Android SDK)"
echo "sdk.dir=$ANDROID_HOME" > "$AND/local.properties"

if [[ ! -s "$AND/app/libs/libv2ray.aar" || ! -s "$AND/app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so" ]]; then
  [[ -n "${ANDROID_NDK_HOME:-}" && -d "$ANDROID_NDK_HOME" ]] || die "Не задан ANDROID_NDK_HOME"
  say "Ядро Xray и tun2socks"
  bash "$ROOT/scripts/build_xray_libs.sh"
fi

KS="${KEYSTORE:-$HOME/blackdemon-release.jks}"
if [[ ! -f "$AND/keystore.properties" ]]; then
  if [[ ! -f "$KS" ]]; then
    say "Создание ключа подписи $KS (сохраните файл и пароль — без них не выпустить обновление)"
    read -rsp "Пароль ключа (мин. 6 символов): " PASS; echo
    keytool -genkeypair -v -keystore "$KS" -keyalg RSA -keysize 2048 -validity 10000 -alias blackdemon \
      -storepass "$PASS" -keypass "$PASS" -dname "CN=BlackDemon, O=BlackDemon, C=RU" >/dev/null
  else
    read -rsp "Пароль существующего ключа $KS: " PASS; echo
  fi
  printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=blackdemon\nkeyPassword=%s\n' "$KS" "$PASS" "$PASS" > "$AND/keystore.properties"
  chmod 600 "$AND/keystore.properties"
fi

say "Ссылки на бота"
bash "$ROOT/scripts/configure.sh" "$BOT" ${SUPPORT:+"$SUPPORT"}

say "Gradle"
bash "$ROOT/scripts/gradle_wrapper.sh"

say "Сборка APK"
cd "$AND"
./gradlew --no-daemon assembleRelease

say "Отпечаток ключа для App Links"
STORE=$(grep '^storeFile=' keystore.properties | cut -d= -f2-)
SP=$(grep '^storePassword=' keystore.properties | cut -d= -f2-)
SHA=$(keytool -list -v -keystore "$STORE" -alias blackdemon -storepass "$SP" | awk '/SHA256:/{print $2; exit}')
[[ -n "$SHA" ]] && sed -i "s|REPLACE_WITH_RELEASE_KEY_SHA256|$SHA|" "$ROOT/site/app.blackdemon.online/.well-known/assetlinks.json"

APK="$AND/app/build/outputs/apk/release/app-release.apk"
echo
echo -e "\e[32m✔ Готово:\e[0m $APK ($(du -h "$APK" | cut -f1))"
echo "Опубликовать как обновление:  scripts/release_apk.sh \"Что нового\""
echo "Затем загрузить сайт:         rsync -av site/ root@<IP_веб-сервера>:/opt/blackdemon/site/"
