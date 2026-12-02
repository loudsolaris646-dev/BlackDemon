#!/usr/bin/env bash
# Публикация обновления на app.blackdemon.online.
# Перед релизом поднимите versionCode/versionName в android/app/build.gradle.kts.
#   scripts/release_apk.sh "Что нового" [true — обязательное]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CHANGELOG="${1:-Улучшения и исправления}"; MANDATORY="${2:-false}"
GRADLE_FILE="$ROOT/android/app/build.gradle.kts"
CODE=$(grep -E '^\s*versionCode\s*=' "$GRADLE_FILE" | grep -oE '[0-9]+' | head -1)
NAME=$(grep -E '^\s*versionName\s*=' "$GRADLE_FILE" | grep -oE '"[^"]+"' | tr -d '"' | head -1)
[[ -n "$CODE" && -n "$NAME" ]] || { echo "Не нашёл versionCode/versionName в $GRADLE_FILE"; exit 1; }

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
  "sha256": "$SHA",
  "mandatory": $MANDATORY,
  "changelog": "$CHANGELOG"
}
JSON
echo ">> $APK (versionCode $CODE) готов к публикации:"
echo "   rsync -av site/ root@<IP_веб-сервера>:/opt/blackdemon/site/"
