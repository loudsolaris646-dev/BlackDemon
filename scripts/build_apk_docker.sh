#!/usr/bin/env bash
# Готовый APK одной командой в Docker — без Android Studio и ручной установки SDK.
# Работает на Linux, macOS, Windows (WSL) и на любом VPS с Docker. Первый запуск 15–25 минут, дальше 3–5.
#   BD_VERSION_CODE=120 BD_VERSION_NAME=0.7.120b bash scripts/build_apk_docker.sh <username_бота> [ссылка_поддержки]
# Результат: ./BlackDemon-<версия>.apk. Если заданы BD_RELEASE_URL и BD_RELEASE_TOKEN — сразу публикуется
# на свой сервис обновлений (канал beta), GitHub не нужен. Можно собирать прямо на VDS.
# Ключ подписи: ~/blackdemon-release.jks (создаётся при первом запуске — СОХРАНИТЕ его и пароль).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
BOT="${1:-}"; SUPPORT="${2:-https://t.me/BlackDemonSupport}"
[[ -n "$BOT" ]] || read -rp "Username бота (без @): " BOT
command -v docker >/dev/null || { echo "Нужен Docker: https://docs.docker.com/get-docker/"; exit 1; }

KS="$HOME/blackdemon-release.jks"
if [[ ! -f "$ROOT/android/keystore.properties" ]]; then
  if [[ ! -f "$KS" ]]; then
    read -rsp "Придумайте пароль ключа подписи (мин. 6 символов): " PASS; echo
    docker run --rm -v "$HOME:/k" eclipse-temurin:17-jdk keytool -genkeypair -keystore /k/blackdemon-release.jks \
      -keyalg RSA -keysize 2048 -validity 10000 -alias blackdemon -storepass "$PASS" -keypass "$PASS" \
      -dname "CN=BlackDemon, O=BlackDemon, C=RU"
    echo "Ключ: $KS — сохраните его и пароль в надёжном месте."
  else
    read -rsp "Пароль ключа $KS: " PASS; echo
  fi
  printf 'storeFile=/keys/blackdemon-release.jks\nstorePassword=%s\nkeyAlias=blackdemon\nkeyPassword=%s\n' "$PASS" "$PASS" \
    > "$ROOT/android/keystore.properties"
  chmod 600 "$ROOT/android/keystore.properties"
fi

docker run --rm -t \
  -v "$ROOT:/work" -v "$HOME:/keys" -v blackdemon-gradle:/root/.gradle -v blackdemon-sdk:/opt/sdk-extra \
  -e BOT="$BOT" -e SUPPORT="$SUPPORT" -e SUB_PATH_PREFIX="${SUB_PATH_PREFIX:-}" \
  -e BD_VERSION_CODE="${BD_VERSION_CODE:-1}" -e BD_VERSION_NAME="${BD_VERSION_NAME:-0.7}" \
  -w /work ghcr.io/cirruslabs/android-sdk:35 bash -euc '
    apt-get update -qq && apt-get install -y -qq git curl unzip >/dev/null
    yes | sdkmanager --licenses >/dev/null || true
    sdkmanager "platforms;android-35" "build-tools;35.0.0" "ndk;27.2.12479018" >/dev/null
    export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018
    bash scripts/build_xray_libs.sh
    [ -z "$SUB_PATH_PREFIX" ] && unset SUB_PATH_PREFIX
    bash scripts/configure.sh "$BOT" "$SUPPORT"
    echo "sdk.dir=$ANDROID_HOME" > android/local.properties
    bash scripts/gradle_wrapper.sh
    cd android && ./gradlew --no-daemon assembleRelease
  '

V="${BD_VERSION_NAME:-0.7}"
cp "$ROOT/android/app/build/outputs/apk/release/app-release.apk" "$ROOT/BlackDemon-$V.apk"
echo
echo "✔ Готово: $ROOT/BlackDemon-$V.apk"
if [[ -n "${BD_RELEASE_URL:-}" && -n "${BD_RELEASE_TOKEN:-}" && -n "${BD_VERSION_CODE:-}" ]]; then
  bash "$ROOT/scripts/publish_app.sh" "$ROOT/BlackDemon-$V.apk" "$V" "$BD_VERSION_CODE" "${BD_CHANGELOG:-Улучшения и исправления}" beta
fi
