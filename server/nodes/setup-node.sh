#!/usr/bin/env bash
# Подготовка ноды BlackDemon (Debian/Ubuntu): сеть под мобильных операторов, файрвол, учёт трафика.
# Своего сайта на ноде нет — маскировку даёт Reality (чужой сайт), нагрузки на VDS ноль.
# Запуск:  sudo bash setup-node.sh [лимит_ТБ]          пример для Германии: sudo bash setup-node.sh 50
set -euo pipefail
LIMIT_TB="${1:-0}"
NODE_PORT="${NODE_PORT:-2222}"          # порт remnawave-node (NODE_PORT в его .env)

apt-get update -qq
DEBIAN_FRONTEND=noninteractive apt-get install -y -qq ufw vnstat >/dev/null

echo "== сеть: BBR, быстрый старт TCP, буферы под мобильные сети"
cat > /etc/sysctl.d/99-blackdemon.conf <<SYS
net.core.default_qdisc = fq
net.ipv4.tcp_congestion_control = bbr
net.ipv4.tcp_fastopen = 3
net.ipv4.tcp_slow_start_after_idle = 0
net.ipv4.tcp_mtu_probing = 1
net.ipv4.tcp_notsent_lowat = 16384
net.core.rmem_max = 33554432
net.core.wmem_max = 33554432
net.ipv4.tcp_rmem = 4096 131072 33554432
net.ipv4.tcp_wmem = 4096 65536 33554432
net.ipv4.ip_local_port_range = 10240 65535
net.core.somaxconn = 8192
SYS
sysctl --system >/dev/null

echo "== файрвол: 22, 443, 8443, 2053 и порт ноды $NODE_PORT"
ufw --force reset >/dev/null
ufw default deny incoming >/dev/null; ufw default allow outgoing >/dev/null
for p in 22 443 8443 2053 "$NODE_PORT"; do ufw allow "$p/tcp" >/dev/null; done
ufw --force enable >/dev/null

if [ "$LIMIT_TB" != "0" ]; then
  echo "== учёт трафика: лимит ${LIMIT_TB} ТБ/мес"
  IF=$(ip route get 1.1.1.1 | awk '{for(i=1;i<=NF;i++) if($i=="dev") print $(i+1)}')
  cat > /usr/local/bin/bd-traffic-check <<CHK
#!/usr/bin/env bash
LIMIT=\$(( $LIMIT_TB * 1000 * 1000 * 1000 * 1000 ))
USED=\$(vnstat -i $IF --oneline b | awk -F';' '{print \$11}')
PCT=\$(( USED * 100 / LIMIT ))
echo "\$(date) трафик \$((USED/1000000000)) ГБ из ${LIMIT_TB} ТБ (\$PCT%)" >> /var/log/bd-traffic.log
[ "\$PCT" -ge 90 ] && logger -t blackdemon "Израсходовано \$PCT% месячного лимита"
exit 0
CHK
  chmod +x /usr/local/bin/bd-traffic-check
  echo "0 * * * * root /usr/local/bin/bd-traffic-check" > /etc/cron.d/bd-traffic
fi
echo "Готово. Проверка Reality-цели с ноды: curl -sI https://www.microsoft.com | head -1 ; curl -sI https://vk.com | head -1"
