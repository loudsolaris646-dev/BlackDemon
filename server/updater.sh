#!/bin/sh
# Автообновление из GitHub: раз в UPDATE_INTERVAL секунд проверяем ветку UPDATE_BRANCH.
# Появился новый коммит → забираем его и пересобираем web и bot (без простоя дольше пары секунд).
set -u
BR="${UPDATE_BRANCH:-server}"
INT="${UPDATE_INTERVAL:-300}"
REPO="${REPO_DIR:-/opt/BlackDemon}"
apk add --no-cache git >/dev/null 2>&1 || true
git config --global --add safe.directory '*'
cd "$REPO" || { echo "нет репозитория $REPO"; exit 1; }

notify() {
  # уведомления — от служебного бота сообщества, если он подключён (токен кладёт бот в data/)
  TOK="${BOT_TOKEN:-}"
  [ -s "$REPO/server/data/service_bot.token" ] && TOK=$(cat "$REPO/server/data/service_bot.token")
  [ -n "$TOK" ] && [ -n "${ADMIN_IDS:-}" ] || return 0
  admin=$(echo "$ADMIN_IDS" | cut -d, -f1 | tr -d ' ')
  text=$(printf '%s' "$1" | tr -d '"\\')
  wget -qO- --header 'Content-Type: application/json' --post-data "{\"chat_id\":${admin},\"text\":\"${text}\"}" \
    "https://api.telegram.org/bot${TOK}/sendMessage" >/dev/null 2>&1 || true
}

echo "автообновление: ветка $BR, проверка каждые ${INT} с"
while true; do
  if git fetch -q --depth=1 origin "$BR" 2>/dev/null; then
    L=$(git rev-parse HEAD); R=$(git rev-parse FETCH_HEAD)
    if [ "$L" != "$R" ]; then
      MSG=$(git log -1 --format=%s FETCH_HEAD 2>/dev/null)
      echo "обновление $(echo $L | cut -c1-7) → $(echo $R | cut -c1-7): $MSG"
      git reset -q --hard FETCH_HEAD
      cd server
      if docker compose up -d --build --remove-orphans web bot mtproxy; then
        docker compose exec -T caddy caddy reload --config /etc/caddy/Caddyfile >/dev/null 2>&1 || docker compose restart caddy >/dev/null 2>&1
        notify "🌑 BlackDemon обновлён: $(echo $R | cut -c1-7) — $MSG"
      else
        notify "⚠️ Обновление $(echo $R | cut -c1-7) не собралось — работает прежняя версия"
      fi
      cd "$REPO"
    fi
  fi
  sleep "$INT"
done
