#!/usr/bin/env bash
# BlackDemon — установка ноды: Xray + агент BlackDemon + защита сервера.
# Запускается панелью по SSH (агент, сертификаты и ядро Xray панель кладёт в /opt/bd-node заранее).
#   MODE=install        полная установка (по умолчанию)
#   MODE=xray-update    только обновить Xray и базы geoip/geosite (из xray.zip от панели)
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive
echo 'DPkg::Lock::Timeout "900";' > /etc/apt/apt.conf.d/99-blackdemon-lock 2>/dev/null || true   # apt занят автообновлениями — ждать

: "${MODE:=install}"
: "${AGENT_PORT:=2222}"
: "${PANEL_IP:=}"
: "${SSH_PORT:=22}"
: "${NEW_SSH_PORT:=}"
: "${DISABLE_PASSWORD:=0}"
: "${OPEN_PORTS:=443,8443,2053}"
: "${ICMP_OFF:=0}"
D=/opt/bd-node

log(){ echo "[bd] $*"; }
[ "$(id -u)" = 0 ] || { echo "[bd] нужен root"; exit 1; }

install_xray() {
  # Ядро Xray приносит панель (xray.zip) — нода не скачивает его из интернета
  Z="$D/xray.zip"
  [ -s "$Z" ] || { echo "[bd] нет $Z — ядро Xray передаёт панель при установке/обновлении"; exit 1; }
  T=$(mktemp -d)
  unzip -qo "$Z" -d "$T/x"
  mkdir -p "$D/bin"
  install -m 755 "$T/x/xray" "$D/bin/xray.new"
  "$D/bin/xray.new" version | head -1
  mv -f "$D/bin/xray.new" "$D/bin/xray"
  for g in geoip.dat geosite.dat; do [ -f "$T/x/$g" ] && cp -f "$T/x/$g" "$D/bin/"; done
  rm -rf "$T" "$Z"
}

if [ "$MODE" = xray-update ]; then
  install_xray
  systemctl restart bd-node
  log "OK: Xray обновлён"; exit 0
fi

if [ "$MODE" = camouflage ]; then
  # Сайт ноды на её домене + сертификат Let's Encrypt. nginx: :80 (сайт, ACME) и 127.0.0.1:9443 (TLS — цель Reality)
  : "${DOMAIN:?нужен DOMAIN}"
  : "${ACME_EMAIL:=}"
  : "${CAMO_SELFSIGNED:=0}"      # только для тестов: самоподписанный сертификат вместо Let's Encrypt
  C="$D/camo"; W=/var/www/bd-site
  [ -s "$C/index.html" ] && [ -s "$C/nginx-http.conf" ] || { echo "[bd] нет файлов сайта в $C"; exit 1; }
  log "1/4 nginx и certbot"
  apt-get update -y -qq
  apt-get install -y -qq nginx certbot openssl >/dev/null
  log "2/4 сайт $DOMAIN"
  mkdir -p "$W/.well-known/acme-challenge"
  find "$W" -maxdepth 1 -type f -delete
  for f in index.html 404.html favicon.svg robots.txt; do [ -f "$C/$f" ] && install -m 644 "$C/$f" "$W/$f"; done
  rm -f /etc/nginx/sites-enabled/default
  install -m 644 "$C/nginx-http.conf" /etc/nginx/conf.d/bd-site.conf
  nginx -t -q && systemctl enable nginx >/dev/null 2>&1 && systemctl restart nginx
  command -v ufw >/dev/null && ufw allow 80/tcp >/dev/null 2>&1 || true
  log "3/4 сертификат"
  if [ "$CAMO_SELFSIGNED" = 1 ]; then
    L="/etc/letsencrypt/live/$DOMAIN"; mkdir -p "$L"
    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 30 -subj "/CN=$DOMAIN" \
      -addext "subjectAltName=DNS:$DOMAIN" -keyout "$L/privkey.pem" -out "$L/fullchain.pem" 2>/dev/null
  else
    if [ -n "$ACME_EMAIL" ]; then M=(-m "$ACME_EMAIL"); else M=(--register-unsafely-without-email); fi
    if ! certbot certonly --webroot -w "$W" -d "$DOMAIN" --non-interactive --agree-tos "${M[@]}" \
         --keep-until-expiring --key-type ecdsa -q; then
      echo "[bd] Let's Encrypt не выдал сертификат для $DOMAIN."
      echo "[bd] Проверьте: A-запись $DOMAIN → IP этой ноды (без прокси Cloudflare), порт 80 открыт у хостера."
      exit 3
    fi
    mkdir -p /etc/letsencrypt/renewal-hooks/deploy
    printf '#!/bin/sh\nsystemctl reload nginx\n' > /etc/letsencrypt/renewal-hooks/deploy/bd-nginx.sh
    chmod 755 /etc/letsencrypt/renewal-hooks/deploy/bd-nginx.sh
    systemctl enable --now certbot.timer >/dev/null 2>&1 || true
  fi
  log "4/4 TLS-сайт для Reality (127.0.0.1:9443)"
  install -m 644 "$C/nginx-tls.conf" /etc/nginx/conf.d/bd-site.conf
  nginx -t -q && systemctl reload nginx
  sleep 1
  if curl -sk --max-time 5 --resolve "$DOMAIN:9443:127.0.0.1" "https://$DOMAIN:9443/" | grep -qi '<html'; then
    log "OK: сайт $DOMAIN отвечает по TLS"; exit 0
  fi
  echo "[bd] сайт не отвечает на 127.0.0.1:9443"; exit 4
fi

. /etc/os-release 2>/dev/null || true
log "ОС: ${PRETTY_NAME:-unknown}"

log "1/8 пакеты"
apt-get update -y -qq
apt-get install -y -qq curl ca-certificates unzip python3 ufw fail2ban chrony unattended-upgrades >/dev/null
systemctl enable --now chrony >/dev/null 2>&1 || true   # точное время обязательно для Reality

log "2/8 сетевой стек"
cat >/etc/sysctl.d/99-blackdemon.conf <<EOF
net.core.default_qdisc=fq
net.ipv4.tcp_congestion_control=bbr
net.ipv4.tcp_fastopen=3
net.ipv4.tcp_mtu_probing=1
net.ipv4.tcp_slow_start_after_idle=0
net.ipv4.tcp_notsent_lowat=16384
net.core.rmem_max=67108864
net.core.wmem_max=67108864
net.ipv4.tcp_rmem=4096 131072 67108864
net.ipv4.tcp_wmem=4096 65536 67108864
net.core.somaxconn=65535
net.ipv4.tcp_max_syn_backlog=65535
net.ipv4.tcp_syncookies=1
net.ipv4.conf.all.rp_filter=1
net.ipv4.conf.all.accept_redirects=0
net.ipv4.conf.all.send_redirects=0
net.ipv4.icmp_echo_ignore_all=${ICMP_OFF}
net.ipv4.ip_local_port_range=10000 65000
fs.file-max=2097152
EOF
sysctl --system >/dev/null

log "3/8 уход с Remnawave Node (если был)"
if command -v docker >/dev/null 2>&1 && docker ps -a --format '{{.Names}}' | grep -qx remnanode; then
  docker stop remnanode >/dev/null || true
  docker rm remnanode >/dev/null || true
  [ -f /opt/remnanode/docker-compose.yml ] && mv /opt/remnanode/docker-compose.yml /opt/remnanode/docker-compose.yml.disabled
  log "  remnanode остановлен и удалён (папка /opt/remnanode сохранена)"
else
  log "  remnanode не найден"
fi

log "4/8 Xray"
install_xray

log "5/8 агент BlackDemon"
for f in agent.py agent.json ca.crt node.crt node.key; do [ -f "$D/$f" ] || { echo "нет $D/$f"; exit 1; }; done
chmod 700 "$D"; chmod 600 "$D"/node.key "$D"/agent.json
cat >/etc/systemd/system/bd-node.service <<EOF
[Unit]
Description=BlackDemon Node Agent (Xray)
After=network-online.target
Wants=network-online.target

[Service]
ExecStart=/usr/bin/python3 -u $D/agent.py
Environment=BD_AGENT_CONF=$D/agent.json
Restart=always
RestartSec=3
LimitNOFILE=1048576
NoNewPrivileges=true
PrivateTmp=true
ProtectHome=true
ProtectSystem=full
ReadWritePaths=$D

[Install]
WantedBy=multi-user.target
EOF
systemctl daemon-reload
systemctl enable bd-node >/dev/null 2>&1
systemctl restart bd-node

log "6/8 фаервол"
ufw --force reset >/dev/null
ufw default deny incoming >/dev/null
ufw default allow outgoing >/dev/null
ufw allow "${SSH_PORT}/tcp" >/dev/null
[ -n "$NEW_SSH_PORT" ] && ufw allow "${NEW_SSH_PORT}/tcp" >/dev/null
for p in ${OPEN_PORTS//,/ }; do ufw allow "${p}/tcp" >/dev/null; log "  открыт ${p}/tcp"; done
if [ -n "$PANEL_IP" ]; then
  ufw allow from "$PANEL_IP" to any port "$AGENT_PORT" proto tcp >/dev/null
  log "  порт агента ${AGENT_PORT} — только для панели ${PANEL_IP}"
else
  ufw allow "${AGENT_PORT}/tcp" >/dev/null
  log "  ВНИМАНИЕ: BD_PANEL_PUBLIC_IP не задан — порт агента открыт всем (защищён только mTLS)"
fi
ufw --force enable >/dev/null

log "7/8 SSH и fail2ban"
cat >/etc/fail2ban/jail.d/blackdemon.conf <<EOF
[sshd]
enabled = true
port = ${SSH_PORT}${NEW_SSH_PORT:+,$NEW_SSH_PORT}
maxretry = 4
findtime = 10m
bantime = 24h
EOF
systemctl enable --now fail2ban >/dev/null 2>&1 || true
systemctl restart fail2ban >/dev/null 2>&1 || true
SSHD_DROP=/etc/ssh/sshd_config.d/99-blackdemon.conf
mkdir -p /etc/ssh/sshd_config.d
{
  echo "MaxAuthTries 4"; echo "LoginGraceTime 30"; echo "X11Forwarding no"
  if [ -n "$NEW_SSH_PORT" ]; then echo "Port ${SSH_PORT}"; echo "Port ${NEW_SSH_PORT}"; fi
  if [ "$DISABLE_PASSWORD" = 1 ] && [ -s /root/.ssh/authorized_keys ]; then
    echo "PasswordAuthentication no"; echo "KbdInteractiveAuthentication no"; echo "PermitRootLogin prohibit-password"
  fi
} > "$SSHD_DROP"
grep -q '^Include /etc/ssh/sshd_config.d' /etc/ssh/sshd_config || sed -i '1i Include /etc/ssh/sshd_config.d/*.conf' /etc/ssh/sshd_config
if [ -n "$NEW_SSH_PORT" ] && systemctl is-enabled ssh.socket >/dev/null 2>&1; then
  mkdir -p /etc/systemd/system/ssh.socket.d
  printf '[Socket]\nListenStream=\nListenStream=%s\nListenStream=%s\n' "$SSH_PORT" "$NEW_SSH_PORT" > /etc/systemd/system/ssh.socket.d/override.conf
  systemctl daemon-reload; systemctl restart ssh.socket || true
fi
if sshd -t 2>/dev/null; then systemctl reload ssh 2>/dev/null || systemctl reload sshd 2>/dev/null || true
else log "  sshd -t: ошибка — откатываю"; rm -f "$SSHD_DROP"; fi

log "8/8 журналы и автообновления"
mkdir -p /etc/systemd/journald.conf.d
printf '[Journal]\nSystemMaxUse=200M\n' > /etc/systemd/journald.conf.d/bd.conf
systemctl restart systemd-journald || true
dpkg-reconfigure -f noninteractive unattended-upgrades >/dev/null 2>&1 || true

sleep 2
if systemctl is-active --quiet bd-node; then log "OK: агент BlackDemon запущен"; else
  log "ОШИБКА: агент не запустился"; journalctl -u bd-node -n 40 --no-pager || true; exit 2; fi
