'use strict';
'require view';
'require fs';
'require uci';
'require blackdemon.common as bd';

// BlackDemon → Личный кабинет: тариф, срок, трафик — из подписки (как в боте и Mini App).

var BOT = 'https://t.me/BlackDemonkvn_bot';
var APP = 'https://app.blackdemon.online';
var SUPPORT = 'https://t.me/blackdemon_support2';

return view.extend({
	load: function() {
		return Promise.all([
			uci.load('blackdemon'),
			L.resolveDefault(fs.read('/etc/blackdemon/sub.hdr'), ''),
			L.resolveDefault(fs.read('/etc/blackdemon/sub.ts'), ''),
			L.resolveDefault(fs.exec('/usr/bin/blackdemon', ['status']), {})
		]);
	},

	render: function(data) {
		var a = bd.account(data[1]);
		var ts = +(data[2] || 0);
		var st = bd.json(data[3]);
		var head = [bd.style(), E('h2', { name: 'content' }, 'Личный кабинет')];

		function link(cls, href, text) {
			return E('a', { 'class': 'btn cbi-button ' + cls, href: href, target: '_blank', rel: 'noopener' }, text);
		}

		if (!a.has) {
			return E([], head.concat([
				E('div', { 'class': 'bdc-note' }, 'Данные кабинета появятся после подключения подписки в разделе «VPN».\n' +
					'Ссылку подписки выдаёт бот @BlackDemonkvn_bot.'),
				E('div', { 'class': 'bdc-actions' }, [link('cbi-button-apply', BOT, 'Получить подписку'), link('cbi-button-neutral', APP, 'Открыть кабинет')])
			]));
		}

		var d = bd.days(a.expire);
		var expTitle, expSub, expCls = '';
		if (d == null) { expTitle = 'Бессрочно'; expSub = 'подписка без ограничения по времени'; }
		else if (d < 0) { expTitle = 'Истекла'; expSub = bd.date(a.expire); expCls = ' on'; }
		else { expTitle = d + ' ' + bd.plural(d, 'день', 'дня', 'дней'); expSub = 'до ' + bd.date(a.expire); if (d <= 3) expCls = ' on'; }

		var pct = a.total ? Math.min(100, Math.round(a.used * 100 / a.total)) : 0;

		var tiles = E('div', { 'class': 'bdc-grid' }, [
			E('div', { 'class': 'bdc' }, [E('div', { 'class': 'bdc-k' }, 'Тариф'),
				E('div', { 'class': 'bdc-v' }, a.title || 'BlackDemon VPN'),
				E('div', { 'class': 'bdc-s' }, [st.servers ? st.servers + ' ' + bd.plural(+st.servers, 'сервер', 'сервера', 'серверов') : '',
					st.running == 1 ? 'VPN работает' : 'VPN выключен'].filter(Boolean).join(' · '))]),
			E('div', { 'class': 'bdc' + expCls }, [E('div', { 'class': 'bdc-k' }, 'Осталось'),
				E('div', { 'class': 'bdc-v' }, expTitle), E('div', { 'class': 'bdc-s' }, expSub)]),
			E('div', { 'class': 'bdc' }, [E('div', { 'class': 'bdc-k' }, 'Трафик'),
				E('div', { 'class': 'bdc-v' }, bd.bytes(a.used)),
				E('div', { 'class': 'bdc-s' }, a.total ? 'из ' + bd.bytes(a.total) + ' · ' + pct + '%' : 'безлимит'),
				a.total ? E('div', { 'class': 'bdc-bar' }, E('i', { style: 'width:' + pct + '%' })) : '']),
			E('div', { 'class': 'bdc' }, [E('div', { 'class': 'bdc-k' }, 'Этот роутер'),
				E('div', { 'class': 'bdc-v', style: 'font-size:15px;letter-spacing:.5px' }, st.hwid || '—'),
				E('div', { 'class': 'bdc-s' }, 'ID устройства в подписке. Данные обновлены ' +
					(ts ? new Date(ts * 1000).toLocaleString('ru-RU', { day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' }) : '—'))])
		]);

		var actions = E('div', { 'class': 'bdc-actions' }, [
			link('cbi-button-apply', BOT, d != null && d <= 7 ? 'Продлить подписку' : 'Тарифы и продление'),
			link('cbi-button-neutral', a.web || APP, 'Открыть кабинет'),
			link('cbi-button-neutral', a.support || SUPPORT, 'Поддержка'),
			E('button', { 'class': 'btn cbi-button cbi-button-neutral', click: function() { return bd.run(['update']); } }, 'Обновить данные')
		]);

		return E([], head.concat([
			a.announce ? E('div', { 'class': 'bdc-note' }, a.announce) : '',
			tiles, actions,
			E('p', { 'class': 'bdc-lead', style: 'font-size:12.5px' },
				'Данные приходят вместе с подпиской и обновляются автоматически. Оплата и смена тарифа — в боте или Mini App.')
		]));
	},

	handleSave: null,
	handleSaveApply: null,
	handleReset: null
});
