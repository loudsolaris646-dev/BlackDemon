#!/usr/bin/env bash
# Ручная публикация обновления на app.blackdemon.online (обычно не нужна:
# GitHub Actions публикует релиз app-latest, а сервер забирает его сам — deploy/web-server/sync-app.sh).
# versionCode должен быть больше последней сборки CI:
#   BD_VERSION_CODE=500 scripts/release_apk.sh "Что нового" [true — обязательное]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CHANGELOG="${1:-Улучшения и исправления}"; MANDATORY="${2:-false}"
GRADLE_FILE="$ROOT/android/app/build.gradle.kts"
CODE="${BD_VERSION_CODE:?Задайте BD_VERSION_CODE (больше номера последней сборки в GitHub Actions)}"
NAME="1.0.$CODE"; export BD_VERSION_CODE

bash "$ROOT/scripts/gradle_wrapper.sh"
(cd "$ROOT/android" && ./gradlew --no-daemon assembleRelease)

OUT="$ROOT/site/app.blackdemon.online/downloads"; mkdir -p "$OUT"
APK="blackdemon-$NAME.apk"
cp "$ROOT/android/app/build/outputs/apk/release/app-release.apk" "$OUT/$APK"
cp "$OUT/$APK" "$OUT/blackdemon-latest.apk"
SHA=$(sha256sum "$OUT/$APK" | awk '{print $1}')
cat > "$ROOT/site/app.blackdemon.online/update/latest.json" <<JSON
{
  "versionCode": $CODE,
  "versionName": "$NAME",
  "url": "https://app.blackdemon.online/downloads/$APK",
  "urls": ["https://app.blackdemon.online/downloads/$APK"],
  "sha256": "$SHA",
  "mandatory": $MANDATORY,
  "changelog": "$CHANGELOG"
}
JSON
echo ">> $APK (versionCode $CODE) готов к публикации:"
echo "   rsync -av site/ root@<IP_веб-сервера>:/opt/blackdemon/site/"
