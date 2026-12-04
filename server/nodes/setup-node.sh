#!/usr/bin/env bash
# Нода BlackDemon: защита IP от бана ТСПУ + сайт-маскировка + сеть под мобильные операторы.
# Запуск:  PANEL_IP=<IP панели> sudo -E bash setup-node.sh <домен ноды> [лимит_ТБ]
#   Германия:  PANEL_IP=1.2.3.4 sudo -E bash setup-node.sh s2.layersync.online 50
#   Польша:    PANEL_IP=1.2.3.4 sudo -E bash setup-node.sh s1.layersync.online
#   Канада:    PANEL_IP=1.2.3.4 sudo -E bash setup-node.sh s3.layersync.online
set -euo pipefail
DOMAIN="${1:?домен ноды, например s2.layersync.online}"
LIMIT_TB="${2:-0}"
PANEL_IP="${PANEL_IP:?укажите PANEL_IP — IP сервера панели Remnawave}"
NODE_PORT="${NODE_PORT:-2222}"
SSH_PORT="${SSH_PORT:-22}"

apt-get update -qq
DEBIAN_FRONTEND=noninteractive apt-get install -y -qq nginx certbot ufw vnstat curl >/dev/null

echo "== 1/5 сертификат $DOMAIN (A-запись домена должна уже смотреть на эту ноду)"
MYIP=$(curl -4 -s https://api.ipify.org || true)
DNSIP=$(getent ahostsv4 "$DOMAIN" | awk 'NR==1{print $1}')
[ "$MYIP" = "$DNSIP" ] || { echo "!! $DOMAIN → $DNSIP, а IP ноды $MYIP. Исправьте DNS и запустите снова."; exit 1; }
systemctl stop nginx || true
certbot certonly --standalone --non-interactive --agree-tos --register-unsafely-without-email -d "$DOMAIN"

echo "== 2/5 сайт-маскировка на 127.0.0.1:9443 (его видит ТСПУ при проверке ноды)"
mkdir -p /var/www/site
cat > /var/www/site/index.html <<HTML
<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>LayerSync · Edge</title><style>body{font:16px/1.6 system-ui,sans-serif;max-width:760px;margin:64px auto;padding:0 20px;color:#1d1d1f}
h1{font-size:30px;margin-bottom:4px}.s{color:#2a8a3a}nav a{margin-right:16px;color:#06c;text-decoration:none}footer{margin-top:64px;color:#888;font-size:13px}</style></head>
<body><nav><a href="/">Home</a><a href="/status">Status</a><a href="/docs">Docs</a></nav>
<h1>LayerSync Edge</h1><p>Content synchronization and caching node for LayerSync customers.</p>
<p>Region node: <b>${DOMAIN%%.*}</b> · <span class="s">operational</span></p>
<p>Need access? Contact your LayerSync account manager.</p><footer>© LayerSync Ltd.</footer></body></html>
HTML
cat > /etc/nginx/sites-available/site <<NGX
server {
    listen 127.0.0.1:9443 ssl http2;   # «ssl http2» понимают и старые nginx (<1.25), и новые
    server_name $DOMAIN;
    ssl_certificate     /etc/letsencrypt/live/$DOMAIN/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/$DOMAIN/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_ecdh_curve X25519:prime256v1;
    ssl_session_cache shared:SSL:2m;
    root /var/www/site;
    add_header Strict-Transport-Security "max-age=31536000" always;
    location / { try_files \$uri /index.html; expires 1h; }
    access_log off;
}
server {
    listen 80 default_server;
    server_name _;
    location /.well-known/acme-challenge/ { root /var/www/site; }
    location / { return 301 https://$DOMAIN\$request_uri; }
    access_log off;
}
NGX
rm -f /etc/nginx/sites-enabled/*
ln -sf /etc/nginx/sites-available/site /etc/nginx/sites-enabled/site
sed -i 's/^worker_processes.*/worker_processes 1;/' /etc/nginx/nginx.conf
grep -qE "^\s*server_tokens off;" /etc/nginx/nginx.conf || sed -i 's/http {/http {\n    server_tokens off;/' /etc/nginx/nginx.conf
nginx -t || { echo "!! ошибка в конфиге nginx — см. выше"; exit 1; }
systemctl enable --now nginx && systemctl reload nginx
sed -i 's/^authenticator = standalone/authenticator = webroot\nwebroot_path = \/var\/www\/site/' /etc/letsencrypt/renewal/$DOMAIN.conf || true
echo "renew_hook = systemctl reload nginx" >> /etc/letsencrypt/renewal/$DOMAIN.conf
curl -sk --resolve "$DOMAIN:9443:127.0.0.1" "https://$DOMAIN:9443" | grep -q LayerSync && echo "   сайт-маскировка отвечает ✓" \
  || { echo "!! сайт-маскировка не отвечает — Reality работать не будет"; exit 1; }

echo "== 3/5 файрвол: снаружи только 443, 8443, 2053, 80 и SSH; порт ноды — только для панели"
ufw --force reset >/dev/null
ufw default deny incoming >/dev/null; ufw default allow outgoing >/dev/null
for p in 80 443 8443 2053; do ufw allow "$p/tcp" >/dev/null; done
ufw limit "$SSH_PORT/tcp" >/dev/null                       # перебор SSH — бан
ufw allow from "$PANEL_IP" to any port "$NODE_PORT" proto tcp >/dev/null   # API ноды не светится сканерам
# не отвечать на ping — меньше внимания сканеров
sed -i 's/-A ufw-before-input -p icmp --icmp-type echo-request -j ACCEPT/-A ufw-before-input -p icmp --icmp-type echo-request -j DROP/' /etc/ufw/before.rules
ufw --force enable >/dev/null

echo "== 4/5 сеть: BBR и буферы под мобильные сети"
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
net.ipv4.tcp_timestamps = 0
SYS
sysctl --system >/dev/null

if [ "$LIMIT_TB" != "0" ]; then
  echo "== 5/5 учёт трафика: лимит ${LIMIT_TB} ТБ/мес"
  IF=$(ip route get 1.1.1.1 | awk '{for(i=1;i<=NF;i++) if($i=="dev") print $(i+1)}')
  cat > /usr/local/bin/bd-traffic-check <<CHK
#!/usr/bin/env bash
LIMIT=\$(( $LIMIT_TB * 1000 * 1000 * 1000 * 1000 ))
USED=\$(vnstat -i $IF --oneline b | awk -F';' '{print \$11}')
PCT=\$(( USED * 100 / LIMIT ))
echo "\$(date) \$((USED/1000000000)) ГБ из ${LIMIT_TB} ТБ (\$PCT%)" >> /var/log/bd-traffic.log
[ "\$PCT" -ge 90 ] && logger -t blackdemon "$DOMAIN: израсходовано \$PCT% лимита"
exit 0
CHK
  chmod +x /usr/local/bin/bd-traffic-check
  echo "0 * * * * root /usr/local/bin/bd-traffic-check" > /etc/cron.d/bd-traffic
fi
echo "Готово: $DOMAIN защищён. Дальше — профиль Xray в панели (README)."
