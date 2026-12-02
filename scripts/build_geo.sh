#!/usr/bin/env bash
# Российские списки маршрутизации для Xray: geoip.dat + geosite.dat (runetfreedom/russia-v2ray-rules-dat).
# Полные файлы весят >100 МБ — оставляем только нужные категории (~3 МБ) в android/app/src/main/assets/geo.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/android/app/src/main/assets/geo"
SRC="https://github.com/runetfreedom/russia-v2ray-rules-dat/releases/latest/download"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
mkdir -p "$OUT"
curl -fsSL --retry 3 -o "$TMP/geoip.dat" "$SRC/geoip.dat"
curl -fsSL --retry 3 -o "$TMP/geosite.dat" "$SRC/geosite.dat"
python3 "$ROOT/scripts/geo_filter.py" "$TMP/geoip.dat" "$OUT/geoip.dat" \
  RU,PRIVATE,RU-BLOCKED,TELEGRAM,FACEBOOK,TWITTER
python3 "$ROOT/scripts/geo_filter.py" "$TMP/geosite.dat" "$OUT/geosite.dat" \
  CATEGORY-RU,TLD-RU,CATEGORY-GOV-RU,CATEGORY-BANK-RU,RU-AVAILABLE-ONLY-INSIDE,YANDEX,VK,MAILRU,TBANK-RU,MTS-RU,PRIVATE,RU-BLOCKED,YOUTUBE,TELEGRAM,WHATSAPP,META,INSTAGRAM,FACEBOOK,TWITTER,DISCORD,OPENAI
ls -la "$OUT"
