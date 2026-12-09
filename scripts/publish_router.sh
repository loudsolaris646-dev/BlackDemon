#!/usr/bin/env bash
# Публикация прошивки роутера на свой сервис обновлений (router.blackdemon.online), без GitHub.
#   bash scripts/publish_router.sh <папка сборки с router.json и образами> [beta|stable]
# Папка — результат openwrt/wbr3000uax/build.sh (OUT): router.json + BlackDemon-Router-*.
set -euo pipefail
DIR="${1:?папка сборки}"; CH="${2:-beta}"
: "${BD_RELEASE_URL:?задай BD_RELEASE_URL}" "${BD_RELEASE_TOKEN:?задай BD_RELEASE_TOKEN}"
args=(-F "manifest=@$DIR/router.json" --form-string "channel=$CH")
for f in $(jq -r '.variants[].file' "$DIR/router.json"); do args+=(-F "files=@$DIR/$f"); done
curl -fsS --retry 2 -H "Authorization: Bearer $BD_RELEASE_TOKEN" "${args[@]}" "$BD_RELEASE_URL/router" \
  && echo && echo "✔ прошивка (сборка $(jq -r .build "$DIR/router.json")) опубликована в канал $CH"
