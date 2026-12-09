#!/usr/bin/env bash
# BlackDemon — установка всего сервиса на чистый VDS (Ubuntu 22.04/24.04, Debian 12).
#   sudo bash server/install.sh            (из распакованного архива или клона репозитория)
# Ставит Docker, спрашивает токен бота и Telegram ID, сам генерирует ключи, настраивает фаервол,
# свой git для обновлений и запускает: панель, бот, сайт/кабинет, API, подписки, сервис обновлений, прокси.
set -euo pipefail

say()  { printf '\n\033[1;31m▌\033[0m \033[1m%s\033[0m\n' "$*"; }
ok()   { printf '  \033[32m✔\033[0m %s\n' "$*"; }
warn() { printf '  \033[33m!\033[0m %s\n' "$*"; }
TTY=; (exec </dev/tty) 2>/dev/null && TTY=1
ask()  { local v=""; [ -n "$TTY" ] && { read -r -p "  $1 [${2:-}]: " v </dev/tty || true; }; echo "${v:-${2:-}}"; }

[ "$(id -u)" = 0 ] || { echo "Запусти от root: sudo bash $0"; exit 1; }
SRC=$(cd "$(dirname "$0")/.." && pwd)
DEST=/opt/BlackDemon
. /etc/os-release 2>/dev/null || true

say "1/9 Пакеты и Docker (${PRETTY_NAME:-Linux})"
export DEBIAN_FRONTEND=noninteractive
# на свежем сервере apt часто занят автообновлениями — ждём, а не падаем (действует и для установщика Docker)
echo 'DPkg::Lock::Timeout "900";' > /etc/apt/apt.conf.d/99-blackdemon-lock
if pgrep -x unattended-upgr >/dev/null 2>&1 || pgrep -x apt-get >/dev/null 2>&1; then
  echo "  … система ставит обновления — жду, пока apt освободится (до 15 мин)"
fi
apt-get update -qq && apt-get install -y -qq curl git ca-certificates ufw openssl dnsutils >/dev/null
command -v docker >/dev/null || curl -fsSL https://get.docker.com | sh >/dev/null
systemctl enable --now docker >/dev/null 2>&1 || true
ok "Docker $(docker --version | awk '{print $3}' | tr -d ,)"

say "2/9 Код сервиса → $DEST"
if [ "$SRC" != "$DEST" ]; then
  mkdir -p "$DEST" && cp -a "$SRC/." "$DEST/"
fi
cd "$DEST"
git config --global --add safe.directory '*'
if [ ! -d .git ]; then
  git init -q -b platform && git add -A && git -c user.email=server@blackdemon -c user.name=BlackDemon commit -qm "Установка BlackDemon"
fi
git checkout -q -B platform 2>/dev/null || true
# повторный запуск из нового архива = обновление: фиксируем новый код в истории (откат — в панели)
if [ -n "$(git status --porcelain -- . ':!server/.env' ':!server/data' 2>/dev/null)" ]; then
  git add -A -- . ':!server/.env' ':!server/data' && git -c user.email=server@blackdemon -c user.name=BlackDemon commit -qm "Обновление из архива $(date '+%d.%m.%Y %H:%M')"
  [ -d /opt/BlackDemon.git ] && git push -q /opt/BlackDemon.git HEAD:platform 2>/dev/null || true
  ok "код обновлён из архива"
fi
ok "версия $(git rev-parse --short HEAD)"
cd server

get() { grep -E "^$1=" .env | cut -d= -f2- ; }
host_of() { echo "$1" | sed -E 's|https?://||; s|/.*||'; }

say "3/9 Настройки (.env)"
IP=$(curl -4 -fsS --max-time 6 https://api.ipify.org 2>/dev/null || hostname -I | awk '{print $1}')
if [ ! -f .env ]; then
  cp .env.example .env
  set_env() { local k="$1" v="$2"; v=${v//|/\\|}; sed -i "s|^$k=.*|$k=$v|" .env; }
  echo "  Нажимай Enter, чтобы оставить значение в скобках."
  set_env BOT_TOKEN "$(ask 'Токен бота (@BotFather)' '')"
  set_env ADMIN_IDS "$(ask 'Твой Telegram ID (@userinfobot), через запятую' '')"
  set_env ACME_EMAIL "$(ask 'Почта для HTTPS-сертификатов' 'admin@blackdemon.online')"
  set_env PANEL_URL "$(ask 'Панель' 'https://srv-data-sync.pro')"
  set_env SITE_URL "$(ask 'Сайт и кабинет' 'https://blackdemon.online')"
  set_env SITE_WWW "www.$(echo "$(get SITE_URL)" | sed -E 's|https?://||; s|/.*||')"
  set_env API_URL "$(ask 'API (все операции)' 'https://api.layersync.online')"
  set_env SUB_URL "$(ask 'Подписки' 'https://sub.layersync.online')"
  set_env APP_URL "$(ask 'Обновления приложения' 'https://app.blackdemon.online')"
  set_env ROUTER_URL "$(ask 'Обновления роутеров' 'https://router.blackdemon.online')"
  set_env YOOMONEY_WALLET "$(ask 'Кошелёк ЮMoney (можно пусто)' '')"
  set_env YOOMONEY_SECRET "$(ask 'Секрет уведомлений ЮMoney (можно пусто)' '')"
  set_env GITHUB_REPO "$(ask 'Автообновление с GitHub (владелец/репозиторий, пусто — нет)' 'loudsolaris646-dev/BlackDemon')"
  set_env GITHUB_WEBHOOK_SECRET "$(openssl rand -hex 20)"
  set_env SECRET_KEY "$(openssl rand -hex 32)"
  set_env RELEASE_TOKEN "$(openssl rand -hex 32)"
  set_env PANEL_PASSWORD "$(openssl rand -base64 18 | tr -d '/+=')7a"
  set_env PANEL_PUBLIC_IP "$IP"
  chmod 600 .env
  ok "создан .env (ключи сгенерированы)"
else
  # адреса обновлений: app./router.blackdemon.online (раньше в образце были app./router.layersync.online)
  sed -i -e 's|^APP_URL=https://app.layersync.online$|APP_URL=https://app.blackdemon.online|' \
         -e 's|^ROUTER_URL=https://router.layersync.online$|ROUTER_URL=https://router.blackdemon.online|' \
         -e '/^APP_HOSTS_OLD=/d' -e '/^ROUTER_HOSTS_OLD=/d' .env
  # автообновление с GitHub (новое): добавить настройки, если их ещё нет
  if ! grep -q '^GITHUB_REPO=' .env; then
    printf '\n# автообновление с GitHub (пусто — только свой git на VDS)\nGITHUB_REPO=%s\nGITHUB_TOKEN=\nGITHUB_WEBHOOK_SECRET=%s\n' \
      "$(ask 'Автообновление с GitHub (владелец/репозиторий, пусто — нет)' 'loudsolaris646-dev/BlackDemon')" "$(openssl rand -hex 20)" >> .env
  fi
  grep -q '^GITHUB_WEBHOOK_SECRET=.' .env || sed -i "s|^GITHUB_WEBHOOK_SECRET=.*|GITHUB_WEBHOOK_SECRET=$(openssl rand -hex 20)|" .env
  ok ".env уже есть — оставляю как есть (адреса обновлений: $(get APP_URL), $(get ROUTER_URL))"
fi
# домены — из .env (их же читает Caddy)
P=$(host_of "$(get PANEL_URL)"); S=$(host_of "$(get SITE_URL)"); A=$(host_of "$(get API_URL)")
SU=$(host_of "$(get SUB_URL)"); AP=$(host_of "$(get APP_URL)"); R=$(host_of "$(get ROUTER_URL)")

say "4/9 Проверка DNS (A-записи → $IP)"
for d in "$P" "$S" "$A" "$SU" "$AP" "$R"; do
  got=$(dig +short A "$d" @1.1.1.1 2>/dev/null | tail -1)
  if [ "$got" = "$IP" ]; then ok "$d → $IP"; else warn "$d → ${got:-нет записи} (нужно $IP; HTTPS для него появится, когда запись обновится)"; fi
done

say "5/9 Фаервол"
if [ -n "${BD_SKIP_FIREWALL:-}" ]; then warn "пропущено (BD_SKIP_FIREWALL)"; else
SSHP=$(ss -tlnp 2>/dev/null | awk '/sshd/ {split($4,a,":"); print a[length(a)]}' | sort -u | head -1)
ufw allow "${SSHP:-22}/tcp" >/dev/null; ufw allow 80/tcp >/dev/null; ufw allow 443/tcp >/dev/null; ufw allow 443/udp >/dev/null
ufw allow "$(get PROXY_PORT || echo 8443)/tcp" >/dev/null
ufw --force enable >/dev/null && ok "открыты: SSH ${SSHP:-22}, 80, 443, прокси Telegram $(get PROXY_PORT)"
fi

say "6/9 Свой git для обновлений сервиса"
REPO_DIR="$DEST" GIT_BARE=/opt/BlackDemon.git UPDATE_BRANCH=platform sh "$DEST/server/selfhost-git.sh" | sed 's/^/  /'

say "7/9 Сборка и запуск (3–6 минут)"
mkdir -p data
docker compose up -d --build
say "8/9 Ожидание запуска"
for i in $(seq 1 60); do
  st=$(docker inspect --format '{{.State.Health.Status}}' "$(docker compose ps -q web)" 2>/dev/null || echo starting)
  [ "$st" = healthy ] && break; sleep 3
done
[ "$st" = healthy ] && ok "сервис работает" || { warn "web не отвечает — смотри: docker compose logs web"; }
sleep 2

say "9/9 Готово"
if [ -s data/panel/FIRST_LOGIN.txt ]; then sed 's/^/  /' data/panel/FIRST_LOGIN.txt
else printf '  Панель: https://%s/\n  Логин:  %s\n  Пароль: %s\n' "$P" "$(get PANEL_ADMIN || echo owner)" "$(get PANEL_PASSWORD)"; fi
echo "  (смени пароль и включи 2FA в разделе «Аккаунт»)"
cat <<EOF

  Адреса:   панель https://$P · сайт https://$S · API https://$A
            подписки https://$SU · приложение https://$AP · роутеры https://$R
  Публикация релизов: BD_RELEASE_URL=https://$A/v1/releases  BD_RELEASE_TOKEN=$(get RELEASE_TOKEN | cut -c1-6)… (полностью — в server/.env)

  Автообновление: $( [ -n "$(get GITHUB_REPO)" ] && echo "GitHub $(get GITHUB_REPO), ветка $(get UPDATE_BRANCH) — проверка каждые $(get UPDATE_INTERVAL) с" || echo "свой git на VDS (git push vds platform)")
$( [ -n "$(get GITHUB_REPO)" ] && printf '  Мгновенно после push — вебхук GitHub (Settings → Webhooks → Add webhook):\n    Payload URL  https://%s/v1/releases/github\n    Content type application/json\n    Secret       %s\n' "$A" "$(get GITHUB_WEBHOOK_SECRET)")

  Дальше — по INSTALL.md: 2FA в панели → (переезд с Remnawave) → ноды → бот в @BotFather → ЮMoney → релизы.
EOF
