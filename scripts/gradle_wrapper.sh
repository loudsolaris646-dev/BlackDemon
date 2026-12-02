#!/usr/bin/env bash
# Создаёт android/gradlew (Gradle Wrapper), если его нет. Нужен только для сборки из терминала;
# Android Studio работает и без него.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/android"
[[ -x gradlew && -f gradle/wrapper/gradle-wrapper.jar ]] && exit 0
VER=8.11.1
CACHE="${XDG_CACHE_HOME:-$HOME/.cache}/blackdemon"
mkdir -p "$CACHE"
if [[ ! -x "$CACHE/gradle-$VER/bin/gradle" ]]; then
  echo ">> Загрузка Gradle $VER"
  curl -fL --retry 3 -o "$CACHE/gradle.zip" "https://services.gradle.org/distributions/gradle-$VER-bin.zip"
  unzip -q -o "$CACHE/gradle.zip" -d "$CACHE"
fi
"$CACHE/gradle-$VER/bin/gradle" wrapper --gradle-version "$VER" --no-daemon -q
chmod +x gradlew
echo ">> android/gradlew готов"
