'use strict';
// BlackDemon: подписка (ссылки vless/trojan/vmess/ss) → конфиг Xray для роутера.
//   ucode gen.uc <файл ссылок> <blocked|all> <выходной json>
// Все серверы — в балансировщике leastPing с наблюдателем: упал один — трафик сам уходит на живой.
import { readfile, writefile } from 'fs';

const links_file = ARGV[0], mode = ARGV[1] || 'blocked', out_file = ARGV[2];

const RE_STD = regexp('^(vless|trojan)://([^@]+)@(\\[[^]]+\\]|[^]:/?#[]+):([0-9]+)/?(\\?[^#]*)?(#.*)?$');
const RE_VMESS = regexp('^vmess://(.+)$');
const RE_SS = regexp('^ss://([^@#]+)@(\\[[^]]+\\]|[^]:/?#[]+):([0-9]+)');
const RE_PCT = regexp('%([0-9A-Fa-f][0-9A-Fa-f])', 'g');

function urldec(s) {
	if (s == null) return null;
	return replace(s, RE_PCT, (m, h) => chr(hex(h)));
}

function query(q) {
	let p = {};
	for (let kv in split(q || '', '&')) {
		if (kv == '') continue;
		let i = index(kv, '=');
		if (i < 0) p[kv] = '';
		else p[substr(kv, 0, i)] = urldec(substr(kv, i + 1));
	}
	return p;
}

function clean(o) {
	if (type(o) == 'object') {
		for (let k in keys(o)) {
			if (o[k] == null || o[k] == '') delete o[k];
			else clean(o[k]);
		}
	}
	else if (type(o) == 'array') {
		for (let v in o) clean(v);
	}
	return o;
}

function b64(s) {
	s = replace(replace(trim(s), regexp('-', 'g'), '+'), regexp('_', 'g'), '/');
	while (length(s) % 4) s += '=';
	return b64dec(s);
}

function unbracket(h) {
	return replace(h, regexp('[][]', 'g'), '');
}

function stream(p) {
	let net = p.type || 'tcp';
	if (net == 'raw') net = 'tcp';
	if (net == 'splithttp') net = 'xhttp';
	let st = { network: net, security: p.security || 'none' };
	if (st.security == 'reality')
		st.realitySettings = { serverName: p.sni, fingerprint: p.fp || 'chrome', publicKey: p.pbk, shortId: p.sid, spiderX: p.spx };
	else if (st.security == 'tls')
		st.tlsSettings = { serverName: p.sni || p.host, fingerprint: p.fp || 'chrome',
			alpn: p.alpn ? split(p.alpn, ',') : null, allowInsecure: (p.allowInsecure == '1' || p.insecure == '1') ? true : null };
	else
		st.security = 'none';
	if (net == 'ws')
		st.wsSettings = { path: p.path || '/', host: p.host };
	else if (net == 'grpc')
		st.grpcSettings = { serviceName: p.serviceName || p.path, multiMode: p.mode == 'multi' ? true : null };
	else if (net == 'httpupgrade')
		st.httpupgradeSettings = { path: p.path || '/', host: p.host };
	else if (net == 'xhttp') {
		st.xhttpSettings = { path: p.path || '/', host: p.host, mode: p.mode || 'auto' };
		if (p.extra) {
			try { st.xhttpSettings.extra = json(p.extra); } catch (e) {}
		}
	}
	else if (net == 'tcp' && p.headerType == 'http')
		st.tcpSettings = { header: { type: 'http', request: { path: [ p.path || '/' ], headers: { Host: [ p.host ] } } } };
	st.sockopt = { tcpKeepAliveIdle: 30, tcpKeepAliveInterval: 15, tcpNoDelay: true };
	return st;
}

function parse(line) {
	line = trim(line);
	let m = match(line, RE_STD);
	if (m) {
		let p = query(m[5] ? substr(m[5], 1) : '');
		let host = unbracket(m[3]), port = int(m[4]);
		let ob;
		if (m[1] == 'vless')
			ob = { protocol: 'vless', settings: { vnext: [ { address: host, port: port,
				users: [ { id: urldec(m[2]), encryption: p.encryption || 'none', flow: p.flow } ] } ] } };
		else {
			ob = { protocol: 'trojan', settings: { servers: [ { address: host, port: port, password: urldec(m[2]) } ] } };
			if (!p.security) p.security = 'tls';
		}
		ob.streamSettings = stream(p);
		return ob;
	}
	m = match(line, RE_VMESS);
	if (m) {
		let j = json(b64(m[1]));
		let p = { type: j.net, security: j.tls == 'tls' ? 'tls' : 'none', sni: j.sni, host: j.host, path: j.path,
			fp: j.fp, alpn: j.alpn, serviceName: j.path, headerType: j.type };
		return { protocol: 'vmess', settings: { vnext: [ { address: j.add, port: int(j.port),
			users: [ { id: j.id, alterId: int(j.aid || 0), security: j.scy || 'auto' } ] } ] }, streamSettings: stream(p) };
	}
	m = match(line, RE_SS);
	if (m) {
		let up = b64(urldec(m[1])) || urldec(m[1]);
		let i = index(up, ':');
		if (i < 0) return null;
		return { protocol: 'shadowsocks', settings: { servers: [ { address: unbracket(m[2]), port: int(m[3]),
			method: substr(up, 0, i), password: substr(up, i + 1) } ] } };
	}
	return null;
}

let outs = [];
for (let l in split(readfile(links_file) || '', '\n')) {
	let ob = null;
	try { ob = parse(l); } catch (e) { ob = null; }
	if (ob) {
		clean(ob);
		ob.tag = sprintf('out-%d', length(outs));
		push(outs, ob);
	}
}
if (!length(outs)) {
	warn('нет поддерживаемых серверов в подписке\n');
	exit(1);
}

const RU_DOMAINS = [ 'geosite:category-ru', 'geosite:tld-ru', 'geosite:category-gov-ru', 'geosite:category-bank-ru',
	'geosite:ru-available-only-inside', 'geosite:yandex', 'geosite:vk', 'geosite:mailru', 'geosite:tbank-ru', 'geosite:mts-ru' ];
const BLOCKED_DOMAINS = [ 'geosite:ru-blocked', 'geosite:youtube', 'geosite:telegram', 'geosite:whatsapp', 'geosite:meta',
	'geosite:instagram', 'geosite:facebook', 'geosite:twitter', 'geosite:discord', 'geosite:openai' ];
const BLOCKED_IPS = [ 'geoip:ru-blocked', 'geoip:telegram', 'geoip:facebook', 'geoip:twitter' ];

let rules = [
	{ type: 'field', inboundTag: [ 'dns-in' ], outboundTag: 'dns-out' },
	{ type: 'field', inboundTag: [ 'dns-module' ], ip: [ '77.88.8.8', '77.88.8.1' ], outboundTag: 'direct' },
	{ type: 'field', inboundTag: [ 'dns-module' ], balancerTag: 'best' },
	{ type: 'field', ip: [ 'geoip:private' ], outboundTag: 'direct' },
];
let dns_servers;
if (mode == 'all') {
	// всё через VPN, кроме российских сайтов
	push(rules, { type: 'field', domain: RU_DOMAINS, outboundTag: 'direct' });
	push(rules, { type: 'field', ip: [ 'geoip:ru' ], outboundTag: 'direct' });
	push(rules, { type: 'field', network: 'tcp,udp', balancerTag: 'best' });
	dns_servers = [ { address: '77.88.8.8', domains: RU_DOMAINS, skipFallback: true }, '1.1.1.1', '77.88.8.8' ];
}
else {
	// только заблокированное — через VPN, остальное напрямую
	push(rules, { type: 'field', domain: BLOCKED_DOMAINS, balancerTag: 'best' });
	push(rules, { type: 'field', ip: BLOCKED_IPS, balancerTag: 'best' });
	push(rules, { type: 'field', network: 'tcp,udp', outboundTag: 'direct' });
	dns_servers = [ { address: '1.1.1.1', domains: BLOCKED_DOMAINS, skipFallback: true }, '77.88.8.8', '77.88.8.1' ];
}

push(outs, { tag: 'direct', protocol: 'freedom', settings: { domainStrategy: 'UseIPv4' } });
push(outs, { tag: 'block', protocol: 'blackhole' });
push(outs, { tag: 'dns-out', protocol: 'dns' });

let cfg = {
	log: { loglevel: 'warning' },
	dns: { tag: 'dns-module', queryStrategy: 'UseIPv4', servers: dns_servers },
	inbounds: [
		{ tag: 'tproxy-in', listen: '::', port: 12345, protocol: 'dokodemo-door',
			settings: { network: 'tcp,udp', followRedirect: true },
			streamSettings: { sockopt: { tproxy: 'tproxy' } },
			sniffing: { enabled: true, routeOnly: true, destOverride: [ 'http', 'tls', 'quic' ] } },
		{ tag: 'dns-in', listen: '127.0.0.1', port: 5353, protocol: 'dokodemo-door',
			settings: { address: '1.1.1.1', port: 53, network: 'tcp,udp' } },
	],
	outbounds: outs,
	observatory: { subjectSelector: [ 'out-' ], probeURL: 'https://www.gstatic.com/generate_204',
		probeInterval: '1m', enableConcurrency: true },
	routing: {
		domainStrategy: 'IPIfNonMatch',
		balancers: [ { tag: 'best', selector: [ 'out-' ], strategy: { type: 'leastPing' }, fallbackTag: 'out-0' } ],
		rules: rules,
	},
	policy: { levels: { '0': { handshake: 8, connIdle: 300 } } },
};

writefile(out_file, sprintf('%J', cfg));
print(sprintf('%d\n', length(outs) - 3));
