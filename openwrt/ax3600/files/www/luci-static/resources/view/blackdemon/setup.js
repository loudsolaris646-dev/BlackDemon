'use strict';
'require view';
'require fs';
'require ui';

// Мастер первоначальной настройки BlackDemon Router: 4 шага и итог.

var STEPS = ['Пароль', 'Интернет', 'Wi-Fi', 'VPN', 'Готово'];

function field(label, input, hint) {
	return E('label', { 'class': 'bdw-field' }, [
		E('span', { 'class': 'bdw-label' }, label), input,
		hint ? E('span', { 'class': 'bdw-hint' }, hint) : ''
	]);
}

function inp(id, type, ph, val) {
	return E('input', { id: id, type: type || 'text', placeholder: ph || '', value: val || '', autocomplete: 'off' });
}

return view.extend({
	load: function() {
		return L.resolveDefault(fs.exec('/usr/bin/blackdemon-setup', ['status']), {}).then(function(r) {
			try { return JSON.parse(r.stdout || '{}'); } catch (e) { return {}; }
		});
	},

	render: function(st) {
		var self = this;
		this.st = st || {};
		this.step = 0;
		this.wan = (st.wan == 'pppoe' || st.wan == 'static') ? st.wan : 'dhcp';

		var root = E('div', { 'class': 'bdw' });
		this.root = root;
		this.draw();
		return root;
	},

	val: function(id) { var n = document.getElementById(id); return n ? n.value.trim() : ''; },

	draw: function() {
		var self = this, st = this.st, s = this.step;
		var stepper = E('div', { 'class': 'bdw-steps' }, STEPS.map(function(t, i) {
			return E('div', { 'class': 'bdw-step' + (i < s ? ' done' : '') + (i == s ? ' cur' : '') }, [
				E('span', { 'class': 'bdw-num' }, i < s ? '✓' : String(i + 1)), E('span', { 'class': 'bdw-st' }, t)]);
		}));

		var body;
		if (s == 0) body = [
			E('h3', {}, 'Защитите роутер паролем'),
			E('p', {}, st.has_password ? 'Пароль уже задан — можно оставить поля пустыми.' :
				'Сейчас вход без пароля. Задайте пароль администратора — он нужен для веб-интерфейса и SSH.'),
			field('Новый пароль', inp('bdw-pw', 'password', st.has_password ? 'не менять' : 'не короче 6 символов')),
			field('Повторите пароль', inp('bdw-pw2', 'password'))
		];
		else if (s == 1) {
			var opts = [['dhcp', '🔌', 'Автоматически', 'Кабель от провайдера или модема — подходит в большинстве случаев'],
				['pppoe', '🔑', 'PPPoE', 'Провайдер выдал логин и пароль (Ростелеком, Дом.ру и др.)'],
				['static', '🧭', 'Статический IP', 'Провайдер выдал IP-адрес, маску и шлюз']];
			body = [
				E('h3', {}, 'Подключение к интернету'),
				E('p', {}, 'Подключите кабель провайдера в порт WAN (Internet) и выберите тип подключения.'),
				E('div', { 'class': 'bdw-choice' }, opts.map(function(o) {
					return E('div', { 'class': 'bdw-opt' + (self.wan == o[0] ? ' on' : ''), click: function() { self.wan = o[0]; self.keep(); self.draw(); } }, [
						E('div', { 'class': 'bdw-opt-i' }, o[1]), E('b', {}, o[2]), E('span', {}, o[3])]);
				})),
				self.wan == 'pppoe' ? E('div', { 'class': 'bdw-grid' }, [
					field('Логин', inp('bdw-pu', 'text', '', self.f.pu || st.pppoe_user)),
					field('Пароль', inp('bdw-pp', 'password', '', self.f.pp))]) : '',
				self.wan == 'static' ? E('div', { 'class': 'bdw-grid' }, [
					field('IP-адрес', inp('bdw-ip', 'text', '192.0.2.10', self.f.ip)),
					field('Маска', inp('bdw-mask', 'text', '255.255.255.0', self.f.mask || '255.255.255.0')),
					field('Шлюз', inp('bdw-gw', 'text', '192.0.2.1', self.f.gw)),
					field('DNS', inp('bdw-dns', 'text', '77.88.8.8 1.1.1.1', self.f.dns || '77.88.8.8 1.1.1.1'))]) : ''
			];
		}
		else if (s == 2) body = [
			E('h3', {}, 'Беспроводная сеть'),
			E('p', {}, 'Одно имя для всех диапазонов: сеть 5 ГГц получит окончание «-5G».'),
			field('Имя сети', inp('bdw-ssid', 'text', 'BlackDemon', self.f.ssid || st.ssid || 'BlackDemon')),
			field('Пароль Wi-Fi', inp('bdw-key', 'text', 'не короче 8 символов', self.f.key), 'Стандартный пароль прошивки — blackdemon. Лучше задать свой.')
		];
		else if (s == 3) body = [
			E('h3', {}, 'VPN BlackDemon'),
			E('p', {}, 'Вставьте ссылку подписки — роутер сам выберет лучший сервер и пустит через VPN заблокированные сайты. Российские сайты будут работать напрямую.'),
			field('Ссылка подписки', inp('bdw-sub', 'text', 'https://sub.layersync.online/…', self.f.sub || st.sub)),
			E('a', { 'class': 'bdw-link', href: 'https://t.me/BlackDemonkvn_bot', target: '_blank', rel: 'noopener' }, '🤖 Получить подписку в боте @BlackDemonkvn_bot'),
			E('p', { 'class': 'bdw-hint' }, 'Можно пропустить и добавить позже в разделе BlackDemon → VPN и подписка.')
		];
		else body = [
			E('div', { 'class': 'bdw-done-ico' }, '✓'),
			E('h3', { style: 'text-align:center' }, 'Роутер настроен'),
			E('p', { style: 'text-align:center' }, self.result || 'Настройки применяются — это займёт до минуты.'),
			self.f.key ? E('p', { 'class': 'bdw-note' }, ['Если вы подключены по Wi-Fi, переподключитесь к сети ', E('b', {}, self.f.ssid || 'BlackDemon'), '.']) : '',
			E('div', { 'class': 'bdw-actions', style: 'justify-content:center' }, [
				E('a', { 'class': 'btn cbi-button-apply', href: L.url('admin/blackdemon/vpn') }, 'Перейти к VPN'),
				E('a', { 'class': 'btn', href: L.url('admin/status/overview') }, 'Состояние роутера')])
		];

		var actions = s < 4 ? E('div', { 'class': 'bdw-actions' }, [
			s > 0 ? E('button', { 'class': 'btn', click: function() { self.keep(); self.step--; self.draw(); } }, '← Назад') :
				E('button', { 'class': 'btn bdw-skip', click: function() { self.skip(); } }, 'Пропустить мастер'),
			E('span', { style: 'flex:1' }),
			E('button', { 'class': 'btn cbi-button-apply', click: function() { self.next(); } }, s == 3 ? 'Применить настройки' : 'Далее →')
		]) : '';

		var card = E('div', { 'class': 'bdw-card' }, [
			E('div', { 'class': 'bdw-hero' }, [
				E('img', { src: '/luci-static/blackdemon/demon.png' }),
				E('div', {}, [E('div', { 'class': 'bdw-title' }, ['Мастер настройки ', E('b', {}, 'BlackDemon')]),
					E('div', { 'class': 'bdw-sub' }, (st.model || 'Router') + ' · 4 простых шага')])
			]),
			stepper, E('div', { 'class': 'bdw-body' }, body), actions
		]);

		this.root.innerHTML = '';
		this.root.appendChild(card);
		var first = this.root.querySelector('input');
		if (first) first.focus();
	},

	f: {},

	keep: function() {
		var f = this.f, v = this.val.bind(this);
		['pw', 'pw2', 'pu', 'pp', 'ip', 'mask', 'gw', 'dns', 'ssid', 'key', 'sub'].forEach(function(k) {
			if (document.getElementById('bdw-' + k)) f[k] = v('bdw-' + k);
		});
	},

	err: function(t) { ui.addNotification(null, E('p', {}, t), 'warning'); return false; },

	next: function() {
		this.keep();
		var f = this.f, s = this.step;
		if (s == 0 && (f.pw || f.pw2)) {
			if (f.pw.length < 6) return this.err('Пароль администратора — не короче 6 символов');
			if (f.pw != f.pw2) return this.err('Пароли не совпадают');
		}
		if (s == 1 && this.wan == 'pppoe' && !f.pu) return this.err('Укажите логин PPPoE');
		if (s == 1 && this.wan == 'static' && (!f.ip || !f.gw)) return this.err('Укажите IP-адрес и шлюз');
		if (s == 2 && f.key && f.key.length < 8) return this.err('Пароль Wi-Fi — не короче 8 символов');
		if (s == 2 && !f.key) return this.err('Задайте пароль Wi-Fi (не короче 8 символов)');
		if (s < 3) { this.step++; return this.draw(); }
		return this.apply();
	},

	apply: function() {
		var self = this, f = this.f;
		var args = ['apply', 'wan=' + this.wan];
		if (f.pw) args.push('password=' + f.pw);
		if (this.wan == 'pppoe') args.push('pppoe_user=' + f.pu, 'pppoe_pass=' + (f.pp || ''));
		if (this.wan == 'static') args.push('ip=' + f.ip, 'mask=' + (f.mask || '255.255.255.0'), 'gw=' + f.gw, 'dns=' + (f.dns || ''));
		if (f.ssid && f.key) args.push('ssid=' + f.ssid, 'wifi_key=' + f.key);
		if (f.sub) args.push('sub=' + f.sub);
		ui.showModal('Применяем настройки', [E('p', { 'class': 'spinning' }, 'Сохраняем…')]);
		return fs.exec('/usr/bin/blackdemon-setup', args).then(function(r) {
			ui.hideModal();
			if (r.code !== 0) return self.err((r.stdout || r.stderr || 'Ошибка').trim());
			self.result = (r.stdout || '').trim();
			self.step = 4; self.draw();
		}).catch(function(e) { ui.hideModal(); self.err(String(e)); });
	},

	skip: function() {
		return fs.exec('/usr/bin/blackdemon-setup', ['skip']).then(function() {
			location.href = L.url('admin/status/overview');
		});
	},

	handleSaveApply: null,
	handleSave: null,
	handleReset: null
});
