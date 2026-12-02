#!/usr/bin/env bash
# Подставляет имя бота и ссылку поддержки в приложение и на сайты.
#   scripts/configure.sh <bot_username> [support_url]
#   SUB_PATH_PREFIX=sub scripts/configure.sh ...  — если ссылки подписки вида sub.layersync.online/sub/<id>
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
BOT="${1:?Укажите username бота без @}"; BOT="${BOT#@}"
SUPPORT="${2:-}"
STATE="$ROOT/.configured"
OLD_BOT=$({ grep -s '^BOT=' "$STATE" || true; } | cut -d= -f2-); OLD_BOT=${OLD_BOT:-BlackDemonkvn_bot}
OLD_SUP=$({ grep -s '^SUPPORT=' "$STATE" || true; } | cut -d= -f2-); OLD_SUP=${OLD_SUP:-https://t.me/BlackDemonSupport}
FILES=("$ROOT/android/app/src/main/java/online/blackdemon/app/core/Constants.kt" "$ROOT/site/blackdemon.online/index.html"
       "$ROOT/site/app.blackdemon.online/index.html" "$ROOT/backend/app/config.py")
for f in "${FILES[@]}"; do
  [[ -f "$f" ]] || continue
  sed -i "s|t.me/${OLD_BOT}|t.me/${BOT}|g; s|\"${OLD_BOT}\"|\"${BOT}\"|g" "$f"
  [[ -n "$SUPPORT" ]] && sed -i "s|${OLD_SUP}|${SUPPORT}|g" "$f"
done
if [[ -n "${SUB_PATH_PREFIX+x}" ]]; then
  P="${SUB_PATH_PREFIX#/}"; P="${P%/}"
  sed -i "s|const val SUB_PATH_PREFIX = \".*\"|const val SUB_PATH_PREFIX = \"${P}\"|" "$ROOT/android/app/src/main/java/online/blackdemon/app/core/Constants.kt"
fi
printf 'BOT=%s\nSUPPORT=%s\n' "$BOT" "${SUPPORT:-$OLD_SUP}" > "$STATE"
echo "Бот: @$BOT${SUPPORT:+, поддержка: $SUPPORT}"
