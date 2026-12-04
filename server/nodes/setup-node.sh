#!/usr/bin/env bash
# Подготовка ноды BlackDemon (Debian/Ubuntu): сайт-маскировка, сертификат, сеть, файрвол.
# Запуск на ноде:  sudo bash setup-node.sh s3.layersync.online [лимит_ТБ]
# Пример для Германии: sudo bash setup-node.sh s3.layersync.online 50
set -euo pipefail
DOMAIN="${1:?Укажите домен ноды, например s3.layersync.online}"
LIMIT_TB="${2:-0}"
NODE_PORT="${NODE_PORT:-2222}"          # порт remnawave-node для панели

echo "== пакеты"
apt-get update -qq
DEBIAN_FRONTEND=noninteractive apt-get install -y -qq nginx certbot ufw vnstat curl >/dev/null

echo "== сертификат для $DOMAIN (порт 80 должен смотреть на эту ноду)"
systemctl stop nginx || true
certbot certonly --standalone --non-interactive --agree-tos --register-unsafely-without-email -d "$DOMAIN" \
  --pre-hook "systemctl stop nginx" --post-hook "systemctl start nginx"

echo "== сайт-маскировка (статическая страница, 127.0.0.1:9443 — сюда Reality отдаёт «чужие» запросы)"
mkdir -p /var/www/mask
cat > /var/www/mask/index.html <<HTML
<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>LayerSync — data synchronization</title><style>body{font:16px/1.6 system-ui,sans-serif;max-width:720px;margin:60px auto;padding:0 20px;color:#222}
h1{font-size:28px}footer{margin-top:60px;color:#888;font-size:13px}</style></head><body>
<h1>LayerSync</h1><p>Secure data synchronization for distributed teams. Edge node <b>${DOMAIN%%.*}</b> is operational.</p>
<p>Status: <span style="color:#2a2">all systems normal</span></p><footer>© LayerSync</footer></body></html>
HTML
cat > /etc/nginx/sites-available/mask <<NGINX
server {
    listen 127.0.0.1:9443 ssl;
    http2 on;
    server_name $DOMAIN;
    ssl_certificate     /etc/letsencrypt/live/$DOMAIN/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/$DOMAIN/privkey.pem;
    ssl_protocols TLSv1.3;
    ssl_session_cache shared:SSL:1m;
    root /var/www/mask;
    location / { try_files \$uri /index.html; expires 1d; }
    access_log off;
}
server {               # порт 80: продление сертификата и редирект
    listen 80 default_server;
    server_name _;
    location /.well-known/acme-challenge/ { root /var/www/mask; }
    location / { return 301 https://$DOMAIN\$request_uri; }
    access_log off;
}
NGINX
rm -f /etc/nginx/sites-enabled/default
ln -sf /etc/nginx/sites-available/mask /etc/nginx/sites-enabled/mask
# лёгкий nginx: 1 воркер, без логов — нагрузка на VDS почти нулевая
sed -i 's/^worker_processes.*/worker_processes 1;/' /etc/nginx/nginx.conf
nginx -t && systemctl reload nginx
# продление сертификата без остановки: webroot
sed -i 's/^authenticator = standalone/authenticator = webroot\nwebroot_path = \/var\/www\/mask/' /etc/letsencrypt/renewal/$DOMAIN.conf || true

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

echo "== файрвол: только нужные порты (старые 10001–10003 закрыты)"
ufw --force reset >/dev/null
ufw default deny incoming >/dev/null
ufw default allow outgoing >/dev/null
for p in 22 80 443 8443 2053 "$NODE_PORT"; do ufw allow "$p/tcp" >/dev/null; done
ufw allow 443/udp >/dev/null
ufw --force enable >/dev/null

if [ "$LIMIT_TB" != "0" ]; then
  echo "== учёт трафика: лимит ${LIMIT_TB} ТБ/мес (vnstat + уведомление в лог при 90%)"
  IF=$(ip route get 1.1.1.1 | awk '{for(i=1;i<=NF;i++) if($i=="dev") print $(i+1)}')
  cat > /usr/local/bin/bd-traffic-check <<CHK
#!/usr/bin/env bash
LIMIT=\$(( $LIMIT_TB * 1000 * 1000 * 1000 * 1000 ))
USED=\$(vnstat -i $IF --oneline b | awk -F';' '{print \$11}')
PCT=\$(( USED * 100 / LIMIT ))
echo "\$(date) трафик \$((USED/1000000000)) ГБ из ${LIMIT_TB} ТБ (\$PCT%)" >> /var/log/bd-traffic.log
[ "\$PCT" -ge 90 ] && logger -t blackdemon "Нода $DOMAIN: израсходовано \$PCT% месячного лимита"
exit 0
CHK
  chmod +x /usr/local/bin/bd-traffic-check
  echo "0 * * * * root /usr/local/bin/bd-traffic-check" > /etc/cron.d/bd-traffic
fi

echo
echo "Готово. Проверка маскировки: curl -sk --resolve $DOMAIN:9443:127.0.0.1 https://$DOMAIN:9443 | head -3"
echo "Дальше — профиль Xray в панели (server/nodes/xray-*.json) и хосты, см. README.md"
