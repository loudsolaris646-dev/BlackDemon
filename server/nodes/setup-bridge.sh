#!/usr/bin/env bash
# Российский мост BlackDemon (bs.blackdemon.online): вход в РФ, выход на зарубежные ноды.
# Оператор видит соединение с российским IP (его не режут белые списки и ТСПУ),
# а мост по имени сайта (SNI) пересылает поток на нужную ноду. Шифрование не вскрывается — это просто TCP-проброс.
#
# Запуск на российском VDS:
#   sudo bash setup-bridge.sh DE_IP PL_IP CA_IP
# DNS: A-запись bs.blackdemon.online → IP этого VDS.
set -euo pipefail
DE="${1:?IP ноды Германии}"; PL="${2:?IP ноды Польши}"; CA="${3:?IP ноды Канады}"

apt-get update -qq
DEBIAN_FRONTEND=noninteractive apt-get install -y -qq nginx libnginx-mod-stream ufw >/dev/null

cat > /etc/nginx/stream-bd.conf <<NGX
# SNI → нода. Порты 443 (Reality+Vision) и 8443 (Reality+XHTTP) — у каждой ноды свой домен в SNI.
map \$ssl_preread_server_name \$bd443 {
    s3.layersync.online  $DE:443;
    s2.layersync.online  $PL:443;
    s1.layersync.online  $CA:443;
    default              $DE:443;
}
map \$ssl_preread_server_name \$bd8443 {
    s3.layersync.online  $DE:8443;
    s2.layersync.online  $PL:8443;
    s1.layersync.online  $CA:8443;
    default              $DE:8443;
}
server { listen 443;  listen [::]:443;  ssl_preread on; proxy_pass \$bd443;
         proxy_connect_timeout 5s; proxy_timeout 600s; tcp_nodelay on; }
server { listen 8443; listen [::]:8443; ssl_preread on; proxy_pass \$bd8443;
         proxy_connect_timeout 5s; proxy_timeout 600s; tcp_nodelay on; }
NGX
grep -q "stream-bd.conf" /etc/nginx/nginx.conf || echo 'stream { include /etc/nginx/stream-bd.conf; }' >> /etc/nginx/nginx.conf
rm -f /etc/nginx/sites-enabled/default
sed -i 's/^worker_processes.*/worker_processes auto;/' /etc/nginx/nginx.conf
nginx -t && systemctl restart nginx

cat > /etc/sysctl.d/99-blackdemon.conf <<SYS
net.core.default_qdisc = fq
net.ipv4.tcp_congestion_control = bbr
net.ipv4.tcp_fastopen = 3
net.ipv4.tcp_slow_start_after_idle = 0
net.core.rmem_max = 33554432
net.core.wmem_max = 33554432
net.ipv4.tcp_rmem = 4096 131072 33554432
net.ipv4.tcp_wmem = 4096 65536 33554432
net.core.somaxconn = 8192
SYS
sysctl --system >/dev/null

ufw --force reset >/dev/null
ufw default deny incoming >/dev/null; ufw default allow outgoing >/dev/null
for p in 22 443 8443; do ufw allow "$p/tcp" >/dev/null; done
ufw --force enable >/dev/null
echo "Мост готов. Проверка: на ноде Германии должны появиться подключения с IP этого VDS."
