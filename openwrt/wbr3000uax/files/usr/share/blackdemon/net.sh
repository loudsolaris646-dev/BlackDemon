#!/bin/sh
# BlackDemon: прозрачный прокси для устройств LAN (nftables TPROXY → Xray) и DNS через Xray.
#   net.sh up | down
MARK=0x1b
TABLE=127
NFT=/usr/share/blackdemon/tproxy.nft

dns_up() {
	uci -q delete dhcp.@dnsmasq[0].server
	# сначала DNS Xray (заблокированное — через VPN), если он молчит — Яндекс DNS напрямую
	uci add_list dhcp.@dnsmasq[0].server='127.0.0.1#5353'
	uci add_list dhcp.@dnsmasq[0].server='77.88.8.8'
	uci set dhcp.@dnsmasq[0].noresolv='1'
	uci set dhcp.@dnsmasq[0].strictorder='1'
	uci commit dhcp
	/etc/init.d/dnsmasq restart >/dev/null 2>&1
}

dns_down() {
	uci -q delete dhcp.@dnsmasq[0].server
	uci -q delete dhcp.@dnsmasq[0].noresolv
	uci -q delete dhcp.@dnsmasq[0].strictorder
	uci commit dhcp
	/etc/init.d/dnsmasq restart >/dev/null 2>&1
}

case "$1" in
	up)
		nft -f "$NFT" || exit 1
		for ip in $(uci -q get blackdemon.main.bypass_ip); do
			case "$ip" in *[!0-9./]*|"") continue ;; esac
			nft add element inet blackdemon nosrc4 "{ $ip }" 2>/dev/null
		done
		ip rule del fwmark $MARK lookup $TABLE 2>/dev/null
		ip rule add fwmark $MARK lookup $TABLE
		ip route replace local 0.0.0.0/0 dev lo table $TABLE
		ip -6 rule del fwmark $MARK lookup $TABLE 2>/dev/null
		ip -6 rule add fwmark $MARK lookup $TABLE 2>/dev/null
		ip -6 route replace local ::/0 dev lo table $TABLE 2>/dev/null
		dns_up
		;;
	down)
		nft delete table inet blackdemon 2>/dev/null
		ip rule del fwmark $MARK lookup $TABLE 2>/dev/null
		ip route flush table $TABLE 2>/dev/null
		ip -6 rule del fwmark $MARK lookup $TABLE 2>/dev/null
		ip -6 route flush table $TABLE 2>/dev/null
		dns_down
		;;
	*) echo "net.sh up|down"; exit 1 ;;
esac
exit 0
