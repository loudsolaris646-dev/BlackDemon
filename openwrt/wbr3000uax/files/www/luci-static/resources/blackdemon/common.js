'use strict';
'require baseclass';
'require fs';
'require ui';

// Общее для разделов BlackDemon: страны, оформление карточек, вызов службы, данные кабинета.

var NAMES = {
	de: 'Германия', nl: 'Нидерланды', fi: 'Финляндия', se: 'Швеция', no: 'Норвегия', dk: 'Дания', pl: 'Польша',
	cz: 'Чехия', at: 'Австрия', ch: 'Швейцария', fr: 'Франция', gb: 'Великобритания', ie: 'Ирландия', es: 'Испания',
	pt: 'Португалия', it: 'Италия', be: 'Бельгия', lu: 'Люксембург', ee: 'Эстония', lv: 'Латвия', lt: 'Литва',
	md: 'Молдова', ro: 'Румыния', bg: 'Болгария', hu: 'Венгрия', rs: 'Сербия', gr: 'Греция', cy: 'Кипр', is: 'Исландия',
	tr: 'Турция', ge: 'Грузия', am: 'Армения', az: 'Азербайджан', kz: 'Казахстан', kg: 'Киргизия', uz: 'Узбекистан',
	ru: 'Россия', by: 'Беларусь', ua: 'Украина', il: 'Израиль', ae: 'ОАЭ', in: 'Индия', sg: 'Сингапур', hk: 'Гонконг',
	jp: 'Япония', kr: 'Южная Корея', tw: 'Тайвань', au: 'Австралия', us: 'США', ca: 'Канада', br: 'Бразилия',
	ar: 'Аргентина', mx: 'Мексика', za: 'ЮАР', xx: 'Другие'
};

var CSS = '' +
	'.bdc-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(220px,1fr));gap:12px;margin:0 0 18px}' +
	'.bdc{position:relative;padding:16px 18px;border-radius:18px;background:linear-gradient(180deg,rgba(255,255,255,.05),rgba(225,29,46,.04));' +
	'border:1px solid rgba(225,29,46,.28);color:#eee;transition:border-color .15s,box-shadow .15s,transform .15s}' +
	'.bdc.click{cursor:pointer}.bdc.click:hover{border-color:#e11d2e;box-shadow:0 0 20px rgba(225,29,46,.28);transform:translateY(-1px)}' +
	'.bdc.on{border-color:#e11d2e;background:linear-gradient(180deg,rgba(225,29,46,.22),rgba(225,29,46,.05));box-shadow:0 0 24px rgba(225,29,46,.3)}' +
	'.bdc-k{color:#9a9aa0;font-size:12px;letter-spacing:.6px;text-transform:uppercase}' +
	'.bdc-v{font-family:Unbounded,Inter,sans-serif;font-weight:700;font-size:20px;margin-top:6px;color:#f4f4f4;word-break:break-word}' +
	'.bdc-s{font-size:13px;color:#a9a4aa;margin-top:4px;line-height:1.45}' +
	'.bdc-flag{font-size:30px;line-height:1;margin-bottom:8px}' +
	'.bdc-badge{position:absolute;top:14px;right:14px;font-size:11px;font-weight:700;padding:3px 9px;border-radius:99px;background:#e11d2e;color:#fff}' +
	'.bdc-ping{display:inline-block;margin-top:8px;font-size:12px;font-weight:600;padding:3px 9px;border-radius:99px;background:rgba(255,255,255,.07)}' +
	'.bdc-ping.g{color:#2ecc71}.bdc-ping.y{color:#f5c542}.bdc-ping.r{color:#ff6a2b}' +
	'.bdc-bar{height:8px;border-radius:99px;background:rgba(255,255,255,.08);overflow:hidden;margin-top:12px}' +
	'.bdc-bar i{display:block;height:100%;border-radius:99px;background:linear-gradient(90deg,#e11d2e,#ff6a2b)}' +
	'.bdc-actions{display:flex;flex-wrap:wrap;gap:10px;margin:0 0 18px}' +
	'.bdc-lead{color:#b9b4ba;margin:-6px 0 18px;max-width:820px;line-height:1.5}' +
	'.bdc-h{font-family:Unbounded,Inter,sans-serif;font-weight:700;font-size:15px;letter-spacing:.3px;color:#f2f2f2;margin:22px 0 12px}' +
	'.bdc-list{margin-top:10px;border-top:1px solid rgba(255,255,255,.07);padding-top:8px;font-size:13px;color:#cfcfd4}' +
	'.bdc-list div{display:flex;justify-content:space-between;gap:8px;padding:3px 0}' +
	'.bdc-list span:last-child{color:#9a9aa0;white-space:nowrap}' +
	'.bdc-note{padding:14px 18px;border-radius:16px;margin:0 0 16px;background:rgba(255,106,43,.08);border:1px solid rgba(255,106,43,.35);color:#f0d9cf;white-space:pre-line}';

function b64utf8(s) {
	try {
		var bin = atob(s.trim());
		var bytes = new Uint8Array(bin.length);
		for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
		return new TextDecoder().decode(bytes);
	} catch (e) { return s; }
}

return baseclass.extend({
	NAMES: NAMES,
	CSS: CSS,

	flag: function(cc) {
		if (!cc || cc == 'xx' || cc.length != 2) return '🌐';
		return String.fromCodePoint(0x1F1E6 + cc.charCodeAt(0) - 97, 0x1F1E6 + cc.charCodeAt(1) - 97);
	},

	cname: function(cc, fallback) {
		return NAMES[cc] || fallback || cc.toUpperCase();
	},

	style: function() { return E('style', {}, CSS); },

	// вызвать службу и показать её ответ
	run: function(args, reload) {
		return fs.exec('/usr/bin/blackdemon', args).then(function(r) {
			var out = ((r.stdout || '') + (r.stderr || '')).trim();
			ui.addNotification(null, E('p', {}, out || 'Готово'), r.code === 0 ? 'info' : 'warning');
			if (reload !== false) setTimeout(function() { location.reload(); }, 1300);
			return r;
		});
	},

	json: function(r) {
		try { return JSON.parse((r && (r.stdout != null ? r.stdout : r)) || '{}'); } catch (e) { return {}; }
	},

	// данные кабинета из заголовков подписки
	account: function(hdr) {
		var a = {};
		(hdr || '').split('\n').forEach(function(l) {
			var i = l.indexOf(':');
			if (i < 0) return;
			var k = l.slice(0, i).trim().toLowerCase(), v = l.slice(i + 1).trim();
			if (v.indexOf('base64:') == 0) v = b64utf8(v.slice(7));
			a[k] = v;
		});
		var ui_ = {};
		(a['subscription-userinfo'] || '').split(';').forEach(function(p) {
			var kv = p.split('=');
			if (kv.length == 2) ui_[kv[0].trim()] = +kv[1];
		});
		return {
			has: !!a['subscription-userinfo'],
			title: a['profile-title'] || '',
			web: a['profile-web-page-url'] || '',
			support: a['support-url'] || '',
			announce: a['announce'] || '',
			used: (ui_.upload || 0) + (ui_.download || 0),
			total: ui_.total || 0,
			expire: ui_.expire || 0
		};
	},

	bytes: function(n) {
		if (!n) return '0 ГБ';
		var g = n / 1073741824;
		return g >= 1000 ? (g / 1024).toFixed(2) + ' ТБ' : (g >= 10 ? g.toFixed(0) : g.toFixed(1)) + ' ГБ';
	},

	days: function(exp) {
		if (!exp) return null;
		return Math.ceil((exp * 1000 - Date.now()) / 86400000);
	},

	date: function(exp) {
		return new Date(exp * 1000).toLocaleDateString('ru-RU', { day: 'numeric', month: 'long', year: 'numeric' });
	},

	plural: function(n, a, b, c) {
		var m = Math.abs(n) % 100, d = m % 10;
		return (m > 10 && m < 20) ? c : (d == 1 ? a : (d >= 2 && d <= 4 ? b : c));
	},

	pingCls: function(ms) { return ms < 0 ? 'r' : (ms < 90 ? 'g' : (ms < 200 ? 'y' : 'r')); },
	pingText: function(ms) { return ms < 0 ? 'нет ответа' : ms + ' мс'; }
});
