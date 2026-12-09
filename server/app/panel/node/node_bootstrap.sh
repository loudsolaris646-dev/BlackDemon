#!/usr/bin/env bash
# BlackDemon — установка ноды: Xray + агент BlackDemon + защита сервера.
# Запускается панелью по SSH (файлы агента и сертификаты панель кладёт в /opt/bd-node заранее).
#   MODE=install        полная установка (по умолчанию)
#   MODE=xray-update    только обновить Xray и базы geoip/geosite
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive

: "${MODE:=install}"
: "${AGENT_PORT:=2222}"
: "${PANEL_IP:=}"
: "${SSH_PORT:=22}"
: "${NEW_SSH_PORT:=}"
: "${DISABLE_PASSWORD:=0}"
: "${OPEN_PORTS:=443,8443,2053}"
: "${ICMP_OFF:=0}"
: "${XRAY_VERSION:=latest}"
D=/opt/bd-node

log(){ echo "[bd] $*"; }
[ "$(id -u)" = 0 ] || { echo "[bd] нужен root"; exit 1; }

install_xray() {
  case "$(uname -m)" in
    x86_64|amd64) A=64 ;; aarch64|arm64) A=arm64-v8a ;; armv7l) A=arm32-v7a ;; *) echo "арх. $(uname -m) не поддерживается"; exit 1 ;;
  esac
  if [ "$XRAY_VERSION" = latest ]; then
    URL="https://github.com/XTLS/Xray-core/releases/latest/download/Xray-linux-${A}.zip"
  else
    URL="https://github.com/XTLS/Xray-core/releases/download/${XRAY_VERSION}/Xray-linux-${A}.zip"
  fi
  log "скачиваю Xray (${XRAY_VERSION}, ${A})"
  T=$(mktemp -d)
  curl -fsSL --retry 3 -o "$T/x.zip" "$URL"
  unzip -qo "$T/x.zip" -d "$T/x"
  mkdir -p "$D/bin"
  install -m 755 "$T/x/xray" "$D/bin/xray.new"
  "$D/bin/xray.new" version | head -1
  mv -f "$D/bin/xray.new" "$D/bin/xray"
  cp -f "$T/x/geoip.dat" "$T/x/geosite.dat" "$D/bin/"
  rm -rf "$T"
}

if [ "$MODE" = xray-update ]; then
  install_xray
  systemctl restart bd-node
  log "OK: Xray обновлён"; exit 0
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
