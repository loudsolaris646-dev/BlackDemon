'use strict';
'require view';
'require form';
'require rpc';
'require ui';
'require uci';
'require blackdemon.common as bd';

// BlackDemon → Маршрутизация: что идёт через VPN, свои сайты, устройства без VPN.

var getHostHints = rpc.declare({ object: 'luci-rpc', method: 'getHostHints', expect: { '': {} } });

var SERVICES = [
	['youtube', 'YouTube'], ['telegram', 'Telegram'], ['whatsapp', 'WhatsApp'],
	['instagram', 'Instagram, Facebook, Threads'], ['twitter', 'X (Twitter)'], ['discord', 'Discord'], ['openai', 'ChatGPT']
];

return view.extend({
	load: function() {
		return Promise.all([uci.load('blackdemon'), L.resolveDefault(getHostHints(), {})]);
	},

	render: function(data) {
		var hosts = data[1] || {};
		var m = new form.Map('blackdemon', '');
		var s = m.section(form.NamedSection, 'main', 'blackdemon', 'Режим');
		var o;

		o = s.option(form.ListValue, 'mode', 'Что пускать через VPN');
		o.value('blocked', 'Только заблокированное — остальное напрямую');
		o.value('all', 'Всё, кроме российских сайтов и сервисов');
		o.value('full', 'Весь трафик через VPN');
		o.default = 'blocked';
		o.description = 'Банки, Госуслуги, маркетплейсы и сайты из списка «Напрямую» всегда работают без VPN в первых двух режимах.';

		o = s.option(form.MultiValue, 'services', 'Сервисы через VPN',
			'Всё из реестра блокировок идёт через VPN всегда. Здесь можно выключить отдельные сервисы, если они нужны напрямую.');
		SERVICES.forEach(function(x) { o.value(x[0], x[1]); });
		o.default = SERVICES.map(function(x) { return x[0]; }).join(' ');
		o.depends('mode', 'blocked');
		o.display_size = 8;

		s = m.section(form.NamedSection, 'main', 'blackdemon', 'Свои правила');

		o = s.option(form.DynamicList, 'proxy_domain', 'Сайты через VPN',
			'Домен (сайт и все его поддомены) или IP-адрес/подсеть. Например: <code>chatgpt.com</code>, <code>spotify.com</code>.');
		o.placeholder = 'example.com';
		o.datatype = 'or(hostname,cidr4,ip4addr)';

		o = s.option(form.DynamicList, 'direct_domain', 'Сайты напрямую',
			'Эти сайты никогда не пойдут через VPN — например, банк или игра, которой мешает VPN.');
		o.placeholder = 'bank.ru';
		o.datatype = 'or(hostname,cidr4,ip4addr)';

		s = m.section(form.NamedSection, 'main', 'blackdemon', 'Устройства');
		o = s.option(form.DynamicList, 'bypass_ip', 'Устройства без VPN',
			'Весь интернет этих устройств идёт напрямую: телевизор, приставка, рабочий ноутбук. ' +
			'Чтобы адрес не менялся, закрепите его в «Сеть → DHCP и DNS → Статические аренды».');
		o.datatype = 'ip4addr';
		Object.keys(hosts).forEach(function(mac) {
			var h = hosts[mac];
			(h.ipaddrs || h.ipv4 ? (h.ipaddrs || [h.ipv4]) : []).forEach(function(ip) {
				o.value(ip, (h.name ? h.name + ' — ' : '') + ip);
			});
		});

		return m.render().then(function(node) {
			return E([], [bd.style(), E('h2', { name: 'content' }, 'Маршрутизация'),
				E('p', { 'class': 'bdc-lead' }, 'Решите, какой трафик идёт через VPN, а какой — напрямую. ' +
					'После изменений нажмите «Сохранить и применить» — роутер сам пересоберёт подключение за пару секунд.'),
				node]);
		});
	}
});
