'use strict';
'require view';
'require form';
'require fs';
'require ui';
'require uci';
'require blackdemon.common as bd';

// BlackDemon VPN — подписка и ссылки проекта в веб-интерфейсе роутера.

var LINKS = [
	['🤖', 'Бот и подписка', 'https://t.me/BlackDemonkvn_bot'],
	['📱', 'Mini App', 'https://app.blackdemon.online'],
	['💬', 'Сообщество', 'https://blackdemon.online/tg/chat'],
	['📡', 'Раздел «Роутер Gate»', 'https://blackdemon.online/tg/router'],
	['📣', 'Новости', 'https://blackdemon.online/tg/news'],
	['⬇️', 'Приложение для Android', 'https://app.blackdemon.online/downloads/blackdemon-latest.apk']
];
var MODES = { blocked: 'Обход блокировок', all: 'Всё, кроме РФ', full: 'Весь трафик' };

var CSS = '' +
	'.bd-hero{display:flex;align-items:center;gap:16px;padding:18px 20px;margin:0 0 16px;border-radius:18px;' +
	'background:radial-gradient(120% 140% at 0% 0%,rgba(90,14,28,.85) 0%,rgba(18,7,10,.82) 55%,rgba(11,5,7,.9) 100%);border:1px solid rgba(255,43,74,.55);backdrop-filter:blur(10px);' +
	'box-shadow:0 0 24px rgba(255,43,74,.18) inset}' +
	'.bd-hero img{width:64px;height:64px;filter:drop-shadow(0 0 10px rgba(255,43,74,.7))}' +
	'.bd-t{font-weight:900;font-size:22px;letter-spacing:.5px;color:#eee}.bd-t b{color:#ff2b4a}' +
	'.bd-s{font-size:11px;letter-spacing:4px;color:#a9a4aa;margin-top:2px}' +
	'.bd-st{margin-left:auto;text-align:right;font-size:13px;color:#ddd}.bd-dot{display:inline-block;width:9px;height:9px;border-radius:50%;margin-right:6px}' +
	'.bd-links{display:grid;grid-template-columns:repeat(auto-fill,minmax(210px,1fr));gap:10px;margin:16px 0}' +
	'.bd-links a{display:block;padding:12px 14px;border-radius:14px;text-decoration:none;color:#eee;' +
	'background:linear-gradient(180deg,rgba(255,255,255,.06),rgba(255,43,74,.06));border:1px solid rgba(255,43,74,.35)}' +
	'.bd-links a:hover{border-color:#ff2b4a;box-shadow:0 0 12px rgba(255,43,74,.35)}';

return view.extend({
	load: function() {
		return Promise.all([
			uci.load('blackdemon'),
			L.resolveDefault(fs.exec('/usr/bin/blackdemon', ['status']), {}),
			L.resolveDefault(fs.read('/etc/blackdemon/sub.hdr'), ''),
			L.resolveDefault(fs.read('/etc/blackdemon/servers.json'), '{}')
		]);
	},

	run: function(cmd, arg) {
		return fs.exec('/usr/bin/blackdemon', arg ? [cmd, arg] : [cmd]).then(function(r) {
			var out = ((r.stdout || '') + (r.stderr || '')).trim();
			ui.addNotification(null, E('p', {}, out || 'Готово'), r.code === 0 ? 'info' : 'warning');
			setTimeout(function() { location.reload(); }, 1500);
		});
	},

	render: function(data) {
		var st = bd.json(data[1]), acc = bd.account(data[2]), srv = bd.json(data[3]);
		var self = this;
		var on = st.running == 1;

		var hero = E('div', { 'class': 'bd-hero' }, [
			E('img', { src: '/luci-static/blackdemon/demon.png' }),
			E('div', {}, [
				E('div', { 'class': 'bd-t', style: 'font-family:Unbounded,Inter,sans-serif' }, 'BlackDemon'),
				E('div', { 'class': 'bd-s' }, 'SHADOW NETWORK · ROUTER')
			]),
			E('div', { 'class': 'bd-st' }, [
				E('div', {}, [E('span', { 'class': 'bd-dot', style: 'background:' + (on ? '#3ddc84' : '#ff2b4a') }),
					on ? 'VPN работает' : 'VPN выключен']),
				E('div', { style: 'color:#a9a4aa;margin-top:4px' },
					st.last_update ? ('Серверов: ' + (st.servers || 0) + ' · обновлено ' + st.last_update) : 'Подписка ещё не загружена')
			])
		]);

		var cc = uci.get('blackdemon', 'main', 'country') || 'auto';
		var days = bd.days(acc.expire);
		function tile(href, k, v, sub) {
			return E('a', { 'class': 'bdc click', href: L.url('admin/blackdemon', href), style: 'text-decoration:none' },
				[E('div', { 'class': 'bdc-k' }, k), E('div', { 'class': 'bdc-v', style: 'font-size:18px' }, v), E('div', { 'class': 'bdc-s' }, sub)]);
		}
		var quick = E('div', { 'class': 'bdc-grid' }, [
			tile('countries', 'Страна', (cc = srv.country || cc) == 'auto' ? '⚡ Авто' : bd.flag(cc) + ' ' + bd.cname(cc),
				(srv.servers || []).length ? 'серверов в подписке: ' + srv.servers.length : 'выбор страны'),
			tile('routing', 'Маршрутизация', MODES[uci.get('blackdemon', 'main', 'mode') || 'blocked'], 'сайты, сервисы, устройства'),
			tile('account', 'Подписка', !acc.has ? 'Не подключена' : (days == null ? 'Бессрочно' : (days < 0 ? 'Истекла' : days + ' ' + bd.plural(days, 'день', 'дня', 'дней'))),
				acc.has ? (acc.title || 'BlackDemon VPN') : 'личный кабинет')
		]);

		var m = new form.Map('blackdemon', null,
			'Вставьте ссылку подписки из бота @BlackDemonkvn_bot — роутер сам скачает серверы, выберет лучший ' +
			'и пустит через VPN заблокированные сайты. Страну и правила настройте в разделах «Страны» и «Маршрутизация».');
		var s = m.section(form.NamedSection, 'main', 'blackdemon');

		var o = s.option(form.Value, 'sub_url', 'Ссылка подписки');
		o.placeholder = 'https://sub.layersync.online/…';
		o.rmempty = false;

		o = s.option(form.Flag, 'auto_update', 'Автообновление подписки');
		o.default = '1';

		o = s.option(form.ListValue, 'interval', 'Как часто обновлять');
		o.value('1', 'Каждый час'); o.value('6', 'Каждые 6 часов'); o.value('12', 'Каждые 12 часов'); o.value('24', 'Раз в сутки');
		o.default = '6';
		o.depends('auto_update', '1');

		o = s.option(form.Button, '_update', 'Подписка');
		o.inputtitle = 'Обновить и включить VPN';
		o.inputstyle = 'apply';
		// ссылку передаём прямо в скрипт — он сам сохранит её в настройках роутера
		o.onclick = function() {
			return m.save().then(function() {
				var url = (uci.get('blackdemon', 'main', 'sub_url') || '').trim();
				if (!url) { ui.addNotification(null, E('p', {}, 'Вставьте ссылку подписки из бота @BlackDemonkvn_bot'), 'warning'); return; }
				return self.run('update', url);
			});
		};

		o = s.option(form.Button, '_off', 'VPN на роутере');
		o.inputtitle = 'Выключить';
		o.inputstyle = 'reset';
		o.onclick = function() { return self.run('off'); };

		var links = E('div', { 'class': 'bd-links' }, LINKS.map(function(l) {
			return E('a', { href: l[2], target: '_blank', rel: 'noopener' }, [l[0] + ' ', E('b', {}, l[1])]);
		}));

		return m.render().then(function(node) {
			var diag = E('div', { 'class': 'bdc-actions' }, [E('button', { 'class': 'btn cbi-button cbi-button-neutral', click: function(ev) {
				ev.target.disabled = true; ev.target.textContent = 'Проверяем… (до 40 с)';
				return fs.exec('/usr/bin/blackdemon', ['diag']).then(function(r) {
					ev.target.disabled = false; ev.target.textContent = 'Диагностика VPN';
					ui.showModal('Диагностика VPN', [
						E('pre', { style: 'white-space:pre-wrap;font-size:13px;line-height:1.55;max-height:60vh;overflow:auto' }, (r.stdout || '') + (r.stderr || '')),
						E('div', { 'class': 'right' }, [E('button', { 'class': 'btn cbi-button', click: ui.hideModal }, 'Закрыть')])]);
				});
			} }, 'Диагностика VPN')]);

			return E([], [E('style', {}, CSS), bd.style(), hero, quick, diag, node,
				E('div', { 'class': 'bdc-h' }, 'BlackDemon'), links,
				E('p', { style: 'color:#888;font-size:12px' },
					'VPN работает на собственной службе BlackDemon на ядре Xray. ID роутера: ' + (st.hwid || '—'))]);
		});
	}
});
