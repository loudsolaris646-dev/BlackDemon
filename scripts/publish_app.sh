#!/usr/bin/env bash
# Публикация APK на свой сервис обновлений (VDS), без GitHub.
#   BD_RELEASE_URL=https://blackdemon.online/<PANEL_PATH>/release-api  BD_RELEASE_TOKEN=<RELEASE_TOKEN из .env сервера>
#   bash scripts/publish_app.sh BlackDemon-0.7.120b.apk 0.7.120b 120 "Что нового" [beta|stable] [mandatory]
# По умолчанию — канал beta: ставишь себе по ссылке app.blackdemon.online/downloads/blackdemon-beta.apk,
# проверяешь, затем в панели «Релизы» → «Выпустить всем».
set -euo pipefail
APK="${1:?путь к APK}"; NAME="${2:?versionName, например 0.7.120b}"; CODE="${3:?versionCode (число)}"
NOTES="${4:-Улучшения и исправления}"; CH="${5:-beta}"; MAND="${6:-false}"
: "${BD_RELEASE_URL:?задай BD_RELEASE_URL}" "${BD_RELEASE_TOKEN:?задай BD_RELEASE_TOKEN}"
curl -fsS --retry 2 -H "Authorization: Bearer $BD_RELEASE_TOKEN" \
  -F "file=@$APK" --form-string "version_name=$NAME" --form-string "version_code=$CODE" \
  --form-string "changelog=$NOTES" --form-string "channel=$CH" --form-string "mandatory=$MAND" \
  "$BD_RELEASE_URL/app" && echo && echo "✔ $NAME ($CODE) опубликован в канал $CH"
