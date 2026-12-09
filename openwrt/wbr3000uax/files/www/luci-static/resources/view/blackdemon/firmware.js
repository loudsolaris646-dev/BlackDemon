'use strict';
'require view';
'require form';
'require fs';
'require ui';
'require uci';

// BlackDemon → Прошивка: версия, автообновление и обновление с router.blackdemon.online

var CSS = '' +
	'.bdf-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(190px,1fr));gap:12px;margin:0 0 16px}' +
	'.bdf-tile{padding:16px 18px;border-radius:18px;background:rgba(255,255,255,.04);border:1px solid rgba(225,29,46,.28)}' +
	'.bdf-k{color:#9a9aa0;font-size:12px;letter-spacing:.5px;text-transform:uppercase}' +
	'.bdf-v{color:#f2f2f2;font-family:Unbounded,Inter,sans-serif;font-weight:700;font-size:22px;margin-top:6px;word-break:break-word}' +
	'.bdf-v small{display:block;font-family:Inter,sans-serif;font-weight:500;font-size:12.5px;color:#a9a4aa;margin-top:4px}' +
	'.bdf-new{border-color:#e11d2e;box-shadow:0 0 22px rgba(225,29,46,.25);background:linear-gradient(180deg,rgba(225,29,46,.18),rgba(225,29,46,.04))}' +
	'.bdf-actions{display:flex;flex-wrap:wrap;gap:10px;margin:4px 0 18px}';

return view.extend({
	load: function() {
		return Promise.all([
			uci.load('blackdemon'),
			L.resolveDefault(fs.exec('/usr/bin/blackdemon', ['status']), {}),
			L.resolveDefault(fs.exec('/usr/bin/blackdemon', ['fw-check']), {})
		]);
	},

	run: function(cmd) {
		return fs.exec('/usr/bin/blackdemon', [cmd]).then(function(r) {
			var out = ((r.stdout || '') + (r.stderr || '')).trim();
			ui.addNotification(null, E('p', {}, out || 'Готово'), r.code === 0 ? 'info' : 'warning');
			if (cmd !== 'fw-update') setTimeout(function() { location.reload(); }, 1200);
		});
	},

	render: function(data) {
		var st = {}, fw = {};
		try { st = JSON.parse((data[1] && data[1].stdout) || '{}'); } catch (e) {}
		try { fw = JSON.parse((data[2] && data[2].stdout) || '{}'); } catch (e) {}
		var self = this;
		var cur = String(st.build || fw.current || '');
		var avail = fw.available == 1;
		var latest = fw.latest || st.fw_latest || '—';

		var tiles = E('div', { 'class': 'bdf-grid' }, [
			E('div', { 'class': 'bdf-tile' }, [E('div', { 'class': 'bdf-k' }, 'Установлена'),
				E('div', { 'class': 'bdf-v' }, [(cur && cur != '0' ? 'Сборка ' + cur : 'Тестовая'), E('small', {}, 'вариант ' + (st.variant || fw.variant || '—'))])]),
			E('div', { 'class': 'bdf-tile' + (avail ? ' bdf-new' : '') }, [E('div', { 'class': 'bdf-k' }, 'На сервере'),
				E('div', { 'class': 'bdf-v' }, [fw.error ? 'нет связи' : ('Сборка ' + latest),
					E('small', {}, fw.error ? fw.error : (avail ? 'доступно обновление' : 'у вас последняя версия'))])]),
			E('div', { 'class': 'bdf-tile' }, [E('div', { 'class': 'bdf-k' }, 'Система'),
				E('div', { 'class': 'bdf-v' }, ['BlackDemon OS', E('small', {}, 'версия ' + (st.openwrt || '—') + ' · ядро Xray ' + (st.xray || '—'))])]),
			E('div', { 'class': 'bdf-tile' }, [E('div', { 'class': 'bdf-k' }, 'Автообновление'),
				E('div', { 'class': 'bdf-v' }, [st.fw_auto == '1' ? 'Включено' : 'Выключено',
					E('small', {}, 'проверено: ' + (st.fw_checked || '—'))])])
		]);

		var actions = E('div', { 'class': 'bdf-actions' }, [
			E('button', { 'class': 'btn cbi-button cbi-button-' + (avail ? 'apply' : 'neutral'), disabled: avail ? null : true,
				click: function() {
					if (!confirm('Установить сборку ' + latest + '? Роутер перезагрузится (около 3 минут), настройки, Wi-Fi и подписка сохранятся.')) return;
					return self.run('fw-update');
				} }, avail ? 'Обновить до сборки ' + latest : 'Обновлений нет'),
			E('button', { 'class': 'btn cbi-button cbi-button-neutral', click: function() { return self.run('fw-check'); } }, 'Проверить сейчас')
		]);

		var m = new form.Map('blackdemon', '',
			'Обновления приходят только с нашего сервера router.blackdemon.online. Перед установкой роутер проверяет ' +
			'контрольную сумму и совместимость образа; настройки, Wi-Fi, пароль и подписка сохраняются.');
		var s = m.section(form.NamedSection, 'main', 'blackdemon');
		var o = s.option(form.Flag, 'fw_auto', 'Автообновление прошивки',
			'Роутер проверяет обновления каждые 3 часа, а устанавливает их ночью (3:00–6:00), чтобы не прерывать интернет днём.');
		o.default = '1';

		return m.render().then(function(node) {
			return E([], [E('style', {}, CSS), E('h2', { name: 'content' }, 'Прошивка'), tiles, actions, node]);
		});
	}
});
