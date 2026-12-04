#!/usr/bin/env bash
# Российский мост BlackDemon (bs.blackdemon.online): вход с российского IP, выход на зарубежную ноду.
# Простой TCP-проброс 443/8443/2053 (ничего не расшифровывается). Оператор видит только российский IP.
# Запуск на российском VDS:  sudo bash setup-bridge.sh <IP ноды>     (обычно Германия)
# DNS: A-запись bs.blackdemon.online → IP этого VDS.
set -euo pipefail
NODE="${1:?IP зарубежной ноды}"
apt-get update -qq
DEBIAN_FRONTEND=noninteractive apt-get install -y -qq nginx libnginx-mod-stream ufw >/dev/null
cat > /etc/nginx/stream-bd.conf <<NGX
server { listen 443;  proxy_pass $NODE:443;  proxy_connect_timeout 5s; proxy_timeout 600s; tcp_nodelay on; }
server { listen 8443; proxy_pass $NODE:8443; proxy_connect_timeout 5s; proxy_timeout 600s; tcp_nodelay on; }
server { listen 2053; proxy_pass $NODE:2053; proxy_connect_timeout 5s; proxy_timeout 600s; tcp_nodelay on; }
NGX
grep -q "stream-bd.conf" /etc/nginx/nginx.conf || echo 'stream { include /etc/nginx/stream-bd.conf; }' >> /etc/nginx/nginx.conf
rm -f /etc/nginx/sites-enabled/default
nginx -t && systemctl restart nginx
cat > /etc/sysctl.d/99-blackdemon.conf <<SYS
net.core.default_qdisc = fq
net.ipv4.tcp_congestion_control = bbr
net.ipv4.tcp_fastopen = 3
net.ipv4.tcp_slow_start_after_idle = 0
SYS
sysctl --system >/dev/null
ufw --force reset >/dev/null; ufw default deny incoming >/dev/null; ufw default allow outgoing >/dev/null
for p in 22 443 8443 2053; do ufw allow "$p/tcp" >/dev/null; done
ufw --force enable >/dev/null
echo "Мост готов: bs.blackdemon.online → $NODE"
