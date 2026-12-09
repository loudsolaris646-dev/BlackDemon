'use strict';
'require view';
'require fs';
'require ui';
'require uci';
'require blackdemon.common as bd';

// BlackDemon → Страны: серверы из подписки по странам, выбор страны или автовыбор лучшего.

return view.extend({
	load: function() {
		return Promise.all([
			uci.load('blackdemon'),
			L.resolveDefault(fs.read('/etc/blackdemon/servers.json'), '{}')
		]);
	},

	pick: function(cc) {
		ui.showModal('Переключаем страну…', [E('p', { 'class': 'spinning' }, 'Пересобираем подключение, это займёт пару секунд.')]);
		return bd.run(['country', cc]).finally(function() { ui.hideModal(); });
	},

	render: function(data) {
		var self = this;
		var info = bd.json(data[1]);
		var servers = info.servers || [];
		// что реально применено в подключении; если списка ещё нет — из настроек
		var cur = info.country || uci.get('blackdemon', 'main', 'country') || 'auto';

		var groups = {}, order = [];
		servers.forEach(function(s) {
			if (!groups[s.cc]) { groups[s.cc] = []; order.push(s.cc); }
			groups[s.cc].push(s);
		});

		var head = [bd.style(), E('h2', { name: 'content' }, 'Страны'),
			E('p', { 'class': 'bdc-lead' }, 'Выберите страну — роутер будет подключаться только к её серверам и сам переключится на живой, ' +
				'если один упадёт. В режиме «Авто» роутер каждую минуту меряет все серверы и выбирает самый быстрый.')];

		if (!servers.length)
			return E([], head.concat([E('div', { 'class': 'bdc-note' },
				'Серверов пока нет. Подключите подписку в разделе «VPN» — список стран появится здесь.')]));

		var pings = {};
		var cards = {};

		function card(cc, title, sub, list) {
			var on = (cc == cur);
			var badge = E('span', { 'class': 'bdc-badge', style: on ? '' : 'display:none' }, 'Выбрано');
			var pingEl = E('span', { 'class': 'bdc-ping', style: 'display:none' });
			var c = E('div', { 'class': 'bdc click' + (on ? ' on' : ''), click: function() { if (!on) self.pick(cc); } }, [
				badge,
				E('div', { 'class': 'bdc-flag' }, cc == 'auto' ? '⚡' : bd.flag(cc)),
				E('div', { 'class': 'bdc-v' }, title),
				E('div', { 'class': 'bdc-s' }, sub),
				pingEl,
				list || ''
			]);
			cards[cc] = { el: c, ping: pingEl };
			return c;
		}

		var grid = E('div', { 'class': 'bdc-grid' }, [
			card('auto', 'Авто', 'Самый быстрый из ' + servers.length + ' ' + bd.plural(servers.length, 'сервера', 'серверов', 'серверов'))
		].concat(order.map(function(cc) {
			var g = groups[cc];
			var title = bd.cname(cc, (g[0].name || '').replace(/^[^\wА-Яа-яЁё]+/, '').split('·')[0].trim());
			var list = E('div', { 'class': 'bdc-list' }, g.map(function(s) {
				var t = (s.name || '').split('·')[1];
				return E('div', { 'data-tag': s.tag }, [E('span', {}, (t ? t.trim() : (s.net || 'tcp').toUpperCase())), E('span', {}, '')]);
			}));
			return card(cc, title, g.length + ' ' + bd.plural(g.length, 'сервер', 'сервера', 'серверов'), list);
		})));

		var pingBtn = E('button', { 'class': 'btn cbi-button cbi-button-neutral', click: function(ev) {
			ev.target.disabled = true; ev.target.textContent = 'Меряем…';
			return fs.exec('/usr/bin/blackdemon', ['ping']).then(function(r) {
				pings = bd.json(r);
				var best = { auto: -1 };
				servers.forEach(function(s) {
					var ms = pings[s.tag];
					if (ms == null) return;
					if (ms >= 0 && (best[s.cc] == null || best[s.cc] < 0 || ms < best[s.cc])) best[s.cc] = ms;
					else if (best[s.cc] == null) best[s.cc] = -1;
					if (ms >= 0 && (best.auto < 0 || ms < best.auto)) best.auto = ms;
					var row = grid.querySelector('[data-tag="' + s.tag + '"] span:last-child');
					if (row) row.textContent = bd.pingText(ms);
				});
				Object.keys(best).forEach(function(cc) {
					if (!cards[cc]) return;
					cards[cc].ping.style.display = '';
					cards[cc].ping.className = 'bdc-ping ' + bd.pingCls(best[cc]);
					cards[cc].ping.textContent = best[cc] < 0 ? 'нет ответа' : 'пинг ' + best[cc] + ' мс';
				});
				ev.target.disabled = false; ev.target.textContent = 'Проверить пинг';
			});
		} }, 'Проверить пинг');

		var reBtn = E('button', { 'class': 'btn cbi-button cbi-button-neutral', click: function() {
			return bd.run(['update']);
		} }, 'Обновить список');

		return E([], head.concat([E('div', { 'class': 'bdc-actions' }, [pingBtn, reBtn]), grid,
			E('p', { 'class': 'bdc-lead', style: 'font-size:12.5px' },
				'Пинг — время соединения от роутера до сервера. Список стран приходит из вашей подписки и обновляется вместе с ней.')]));
	},

	handleSave: null,
	handleSaveApply: null,
	handleReset: null
});
