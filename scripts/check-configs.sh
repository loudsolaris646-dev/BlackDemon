#!/usr/bin/env bash
# Проверяет конфиги из DataTest настоящим ядром: scripts/check-configs.sh <папка с xray, geoip.dat и geosite.dat>
set -euo pipefail
core=$1; tmp=$(mktemp --suffix=.json); bad=0
for f in app/build/configs/*.json; do
  # TUN доступен только на телефоне, для проверки вход заменяется на socks
  jq '.inbounds=[{tag:"tun",protocol:"socks",listen:"127.0.0.1",port:10800}]' "$f" > "$tmp"
  if out=$(XRAY_LOCATION_ASSET=$core "$core/xray" run -test -format json -c "$tmp" 2>&1); then echo "ok   $(basename "$f")"; else echo "FAIL $(basename "$f"): $(tail -1 <<<"$out")"; bad=1; fi
  grep -i deprecat <<<"$out" || true
done
exit $bad
