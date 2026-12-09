#!/bin/sh
# Автообновление сервиса BlackDemon.
#   Источник кода:
#   • GITHUB_REPO=владелец/репозиторий в .env — ветка UPDATE_BRANCH с GitHub (приватный — GITHUB_TOKEN);
#     вебхук GitHub (https://API/v1/releases/github) запускает обновление сразу после push;
#   • иначе — свой git на VDS: `git push vds platform` в /opt/BlackDemon.git (server/selfhost-git.sh);
#   • хук/вебхук сразу просит обновиться (файл data/update-request), иначе — проверка раз в UPDATE_INTERVAL;
#   • сборка не удалась — продолжает работать прежняя версия, админу приходит предупреждение;
#   • из панели («Сервер VDS»): обновить сейчас, откатить, перезапустить службу, очистить Docker;
#   • состояние — в data/updater.json (панель его показывает).
set -u
BR="${UPDATE_BRANCH:-platform}"
INT="${UPDATE_INTERVAL:-300}"
REPO="${REPO_DIR:-/opt/BlackDemon}"
REQ="$REPO/server/data/update-request"
STATUS="$REPO/server/data/updater.json"
SKIP="$REPO/server/data/updater.skip"    # версия, которую не ставить сама (откатили с неё или она не собралась)
GH="${GITHUB_REPO:-}"
GH=$(printf '%s' "$GH" | sed -E 's#^https?://github.com/##; s#\.git$##; s#/+$##')
apk add --no-cache git >/dev/null 2>&1 || true
git config --global --add safe.directory '*'
cd "$REPO" || { echo "нет репозитория $REPO"; exit 1; }

# получить ветку из источника → FETCH_HEAD (токен не попадает ни в настройки git, ни в состояние для панели)
fetch_src() {
  if [ -n "$GH" ]; then
    if [ -n "${GITHUB_TOKEN:-}" ]; then
      A=$(printf 'x-access-token:%s' "$GITHUB_TOKEN" | base64 | tr -d '\n')
      git -c http.extraHeader="Authorization: Basic $A" fetch -q "https://github.com/$GH.git" "$BR"
    else
      git fetch -q "https://github.com/$GH.git" "$BR"
    fi
  else
    git fetch -q origin "$BR"
  fi
}
if [ -n "$GH" ]; then SRCN="github.com/$GH"; else SRCN=$(git remote get-url origin 2>/dev/null); fi

notify() {
  TOK="${BOT_TOKEN:-}"
  [ -s "$REPO/server/data/service_bot.token" ] && TOK=$(cat "$REPO/server/data/service_bot.token")
  [ -n "$TOK" ] && [ -n "${ADMIN_IDS:-}" ] || return 0
  admin=$(echo "$ADMIN_IDS" | cut -d, -f1 | tr -d ' ')
  text=$(printf '%s' "$1" | tr -d '"\\')
  wget -qO- --header 'Content-Type: application/json' --post-data "{\"chat_id\":${admin},\"text\":\"${text}\"}" \
    "${TG_API:-https://api.telegram.org}/bot${TOK}/sendMessage" >/dev/null 2>&1 || true
}

LAST_RES=ok; LAST_NOTE=""
status() {  # $1 ok|error, $2 текст
  LAST_RES="$1"; LAST_NOTE="$2"
  H=$(git rev-parse --short HEAD 2>/dev/null); M=$(git log -1 --format=%s 2>/dev/null | tr -d '"\\')
  P=$(cat "$REPO/server/data/updater.prev" 2>/dev/null)
  LOG=$(git log -8 --format='%h|%ci|%s' 2>/dev/null | tr -d '"\\' | awk 'BEGIN{printf "["} NR>1{printf ","} {split($0,a,"|"); printf "{\"commit\":\"%s\",\"date\":\"%s\",\"message\":\"%s\"}", a[1], a[2], a[3]} END{printf "]"}')
  SVC=$(docker ps -a --filter "label=com.docker.compose.project=${COMPOSE_PROJECT:-blackdemon}" \
        --format '{{.Label "com.docker.compose.service"}}|{{.State}}|{{.Status}}' 2>/dev/null | tr -d '"\\' \
        | awk 'BEGIN{printf "["} NR>1{printf ","} {split($0,a,"|"); printf "{\"name\":\"%s\",\"state\":\"%s\",\"status\":\"%s\"}", a[1], a[2], a[3]} END{printf "]"}')
  printf '{"branch":"%s","commit":"%s","message":"%s","previous":"%s","result":"%s","note":"%s","at":%s,"remote":"%s","history":%s,"services":%s}\n' \
    "$BR" "$H" "$M" "$P" "$1" "$(printf '%s' "$2" | tr -d '"\\')" "$(date +%s)" "$SRCN" "$LOG" "${SVC:-[]}" > "$STATUS.tmp" \
    && mv "$STATUS.tmp" "$STATUS"
}

deploy() {  # $1 — коммит, на который переходим; $2 — описание
  OLD=$(git rev-parse HEAD)
  git reset -q --hard "$1" || { status error "нет коммита $1"; return 1; }
  cd server
  if docker compose up -d --build --remove-orphans web bot mtproxy; then
    docker compose exec -T caddy caddy reload --config /etc/caddy/Caddyfile >/dev/null 2>&1 || docker compose restart caddy >/dev/null 2>&1
    cd "$REPO"; echo "$OLD" > server/data/updater.prev
    status ok "$2"
    notify "🌑 BlackDemon: $2 — $(git rev-parse --short HEAD) $(git log -1 --format=%s)"
  else
    cd "$REPO"; git reset -q --hard "$OLD"
    echo "$1" > "$SKIP"                    # не пытаться собрать её снова до следующего git push
    (cd server && docker compose up -d --build web bot mtproxy >/dev/null 2>&1)
    status error "сборка $(echo "$1" | cut -c1-7) не удалась — работает прежняя версия"
    notify "⚠️ Обновление $(echo "$1" | cut -c1-7) не собралось — работает прежняя версия"
  fi
}

echo "автообновление: ветка $BR из $SRCN, проверка каждые ${INT} с"
status ok "запущено"
last=0
while true; do
  now=$(date +%s)
  if [ -s "$REQ" ]; then
    set -- $(cat "$REQ"); rm -f "$REQ"
    case "${1:-}" in
      rollback) if [ -n "${2:-}" ]; then
                  fetch_src 2>/dev/null && git rev-parse FETCH_HEAD > "$SKIP"   # не возвращаться сама
                  deploy "$2" "откат на $2"
                fi ;;
      now) last=0 ;;
      restart) case "${2:-}" in web|bot|mtproxy|caddy)
                 (cd server && docker compose restart "$2" >/dev/null 2>&1) && status ok "перезапущено: $2" || status error "не удалось перезапустить $2" ;;
               esac ;;
      prune) docker image prune -af --filter "until=72h" >/dev/null 2>&1; docker builder prune -af >/dev/null 2>&1
             status ok "Docker очищен: $(df -h "$REPO" | awk 'NR==2{print $4}') свободно" ;;
    esac
  fi
  if [ $((now - last)) -ge "$INT" ]; then
    last=$now
    if fetch_src 2>/dev/null; then
      R=$(git rev-parse FETCH_HEAD)
      if [ "$(git rev-parse HEAD)" != "$R" ] && [ "$R" != "$(cat "$SKIP" 2>/dev/null)" ]; then
        deploy "$R" "обновлён из $SRCN"
        # копия в свой git на VDS — чтобы откат и `git push vds` видели ту же историю
        [ -n "$GH" ] && git push -q -f origin "HEAD:refs/heads/$BR" >/dev/null 2>&1 || true
      fi
    else
      status error "не удалось получить ветку $BR из $SRCN"
    fi
  fi
  # раз в минуту — свежее состояние служб для панели
  [ $((now % 60)) -lt 10 ] && status "$LAST_RES" "$LAST_NOTE"
  sleep 10
done
