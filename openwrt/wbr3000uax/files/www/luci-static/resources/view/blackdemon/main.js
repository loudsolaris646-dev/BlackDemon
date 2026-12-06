'use strict';
'require view';
'require form';
'require fs';
'require ui';
'require uci';

// BlackDemon VPN — подписка и ссылки проекта в веб-интерфейсе роутера.

var LINKS = [
	['🤖', 'Бот и подписка', 'https://t.me/BlackDemonkvn_bot'],
	['📱', 'Личный кабинет (Mini App)', 'https://app.blackdemon.online'],
	['🌐', 'Сайт проекта', 'https://blackdemon.online'],
	['💬', 'Сообщество @blackdemon_hub', 'https://blackdemon.online/tg/chat'],
	['📡', 'Раздел «Роутер Gate»', 'https://blackdemon.online/tg/router'],
	['📣', 'Новости', 'https://blackdemon.online/tg/news'],
	['💬', 'Поддержка', 'https://t.me/blackdemon_support2'],
	['⬇️', 'Приложение для Android', 'https://app.blackdemon.online/downloads/blackdemon-latest.apk'],
	['🛠', 'Обновления прошивки', 'https://router.blackdemon.online']
];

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
			L.resolveDefault(fs.exec('/usr/bin/blackdemon', ['fw-check']), {})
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
		var st = {}, fw = {};
		try { st = JSON.parse((data[1] && data[1].stdout) || '{}'); } catch (e) {}
		try { fw = JSON.parse((data[2] && data[2].stdout) || '{}'); } catch (e) {}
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

		var m = new form.Map('blackdemon', null,
			'Вставьте ссылку подписки из бота @BlackDemonkvn_bot — роутер сам скачает серверы, выберет лучший ' +
			'и пустит через VPN заблокированные сайты. Российские сайты и сервисы работают напрямую.');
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

		o = s.option(form.ListValue, 'mode', 'Что пускать через VPN',
			'Применяется кнопкой «Обновить и включить VPN».');
		o.value('blocked', 'Только заблокированное (YouTube, Telegram, Instagram и др.)');
		o.value('all', 'Всё, кроме российских сайтов и сервисов');
		o.default = 'blocked';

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

		// ── прошивка: обновления только с router.blackdemon.online
		o = s.option(form.Flag, 'fw_auto', 'Автообновление прошивки',
			'Раз в сутки (ночью) роутер проверяет router.blackdemon.online и сам ставит новую версию. Настройки и подписка сохраняются.');
		o.default = '0';

		var fwText = fw.error ? fw.error :
			('Установлена сборка ' + (fw.current || '—') + ' (' + (fw.variant || '—') + ')' +
			 (fw.available == 1 ? ' · доступна сборка ' + fw.latest : ' · это последняя версия'));
		var fwBox = E('div', { 'class': 'bd-hero', style: 'margin-top:16px' }, [
			E('div', {}, [
				E('div', { style: 'font-weight:700;color:#eee' }, 'Прошивка BlackDemon'),
				E('div', { style: 'color:#a9a4aa;margin-top:4px' }, fwText),
				E('div', { style: 'color:#777;font-size:12px;margin-top:4px' }, 'Сервер обновлений: router.blackdemon.online')
			]),
			E('div', { style: 'margin-left:auto' }, [
				E('button', { 'class': 'btn cbi-button cbi-button-' + (fw.available == 1 ? 'apply' : 'neutral'),
					click: function() {
						if (!confirm('Установить новую прошивку? Роутер перезагрузится (около 3 минут), настройки сохранятся.')) return;
						return self.run('fw-update');
					}, disabled: fw.available == 1 ? null : true }, fw.available == 1 ? 'Обновить прошивку' : 'Обновлений нет')
			])
		]);

		var links = E('div', { 'class': 'bd-links' }, LINKS.map(function(l) {
			return E('a', { href: l[2], target: '_blank', rel: 'noopener' }, [l[0] + ' ', E('b', {}, l[1])]);
		}));

		return m.render().then(function(node) {
			return E([], [E('style', {}, CSS), hero, node, fwBox,
				E('h3', {}, 'BlackDemon'), links,
				E('p', { style: 'color:#888;font-size:12px' },
					'VPN работает на собственной службе BlackDemon (ядро Xray) — без сторонних надстроек. ID роутера для лимита устройств: ' + (st.hwid || '—'))]);
		});
	}
});
