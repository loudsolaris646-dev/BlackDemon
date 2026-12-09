'use strict';
'require baseclass';
'require ui';

// Боковое меню BlackDemon: иконки, раскрывающиеся разделы, выдвижная панель на телефоне.

const P = {
	blackdemon: '<path d="M12 21 7.5 15.5 6 10l2-4 1.5 2.5h5L16 6l2 4-1.5 5.5z"/><path d="M9.5 12.5 11 13.5M14.5 12.5 13 13.5"/>',
	status: '<path d="M3 12h4l2.5-6 4 12 2.5-6H21"/>',
	system: '<circle cx="12" cy="12" r="3"/><path d="M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3M5.3 5.3l2.1 2.1M16.6 16.6l2.1 2.1M5.3 18.7l2.1-2.1M16.6 7.4l2.1-2.1"/>',
	services: '<rect x="3.5" y="3.5" width="7" height="7" rx="2"/><rect x="13.5" y="3.5" width="7" height="7" rx="2"/><rect x="3.5" y="13.5" width="7" height="7" rx="2"/><rect x="13.5" y="13.5" width="7" height="7" rx="2"/>',
	network: '<circle cx="12" cy="5" r="2.2"/><circle cx="5" cy="19" r="2.2"/><circle cx="19" cy="19" r="2.2"/><path d="M12 7.2v4.3M12 11.5 6.4 17.2M12 11.5l5.6 5.7"/>',
	vpn: '<path d="M12 3 5 6v5c0 4.5 3 8.5 7 10 4-1.5 7-5.5 7-10V6z"/>',
	nas: '<rect x="4" y="4" width="16" height="7" rx="2"/><rect x="4" y="13" width="16" height="7" rx="2"/><path d="M8 7.5h.01M8 16.5h.01"/>',
	statistics: '<path d="M4 20h16M7 16v-5M11 16V7M15 16v-3M19 16V9"/>',
	docker: '<rect x="3" y="10" width="18" height="8" rx="2"/><path d="M7 10V7h4v3M11 7h4v3"/>',
	wifi: '<path d="M2.5 9a14 14 0 0 1 19 0M5.5 12.5a9.5 9.5 0 0 1 13 0M9 16a4.5 4.5 0 0 1 6 0"/><circle cx="12" cy="19.3" r="1"/>',
	internet: '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c2.5 2.5 3.8 5.5 3.8 9s-1.3 6.5-3.8 9c-2.5-2.5-3.8-5.5-3.8-9S9.5 5.5 12 3z"/>',
	expert: '<path d="M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0"/><circle cx="16" cy="6" r="2"/><circle cx="10" cy="12" r="2"/><circle cx="18" cy="18" r="2"/>',
	logout: '<path d="M14 4h4a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-4M10 16l-4-4 4-4M6 12h10"/>',
	_: '<circle cx="12" cy="12" r="3.5"/>'
};

// Меню BlackDemon: только нужное, понятные названия. Остальное — в «Для опытных».
const MENU = [
	{ id: 'blackdemon', title: 'BlackDemon', icon: 'blackdemon', auto: 'blackdemon' },
	{ id: 'wifi', title: 'Wi-Fi', icon: 'wifi', path: 'network/wireless' },
	{ id: 'internet', title: 'Интернет', icon: 'internet', items: [
		['network/network', 'Подключение'], ['network/dhcp', 'Адреса и DNS'], ['network/firewall', 'Защита и порты'],
		['network/diagnostics', 'Диагностика'] ] },
	{ id: 'status', title: 'Состояние', icon: 'status', items: [
		['status/overview', 'Обзор и устройства'], ['status/realtime', 'Графики нагрузки'], ['status/logs', 'Журнал'], ['status/syslog', 'Журнал'] ] },
	{ id: 'system', title: 'Система', icon: 'system', items: [
		['system/admin', 'Пароль и доступ'], ['system/system', 'Имя и время'],
		['system/flash', 'Резервная копия и сброс'], ['system/reboot', 'Перезагрузка'] ] },
	{ id: 'expert', title: 'Для опытных', icon: 'expert', rest: true }
];
// не нужны владельцу роутера BlackDemon
const HIDE = [ 'system/package-manager', 'system/opkg', 'system/startup', 'system/crontab', 'system/mounts', 'system/leds',
	'system/commands', 'system/attendedsysupgrade', 'system/repokeys', 'status/processes', 'status/iptables', 'status/nftables',
	'status/routes', 'status/dmesg', 'status/channel_analysis', 'services/ttyd', 'network/routes', 'network/switch' ];

function icon(name) {
	const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
	s.setAttribute('viewBox', '0 0 24 24');
	s.setAttribute('class', 'bd-ico');
	s.innerHTML = P[name] || P._;
	return s;
}

return baseclass.extend({
	__init__() {
		ui.menu.load().then(L.bind(this.render, this));
	},

	render(tree) {
		const mode = tree.children[L.env.requestpath[0] || 'admin'] || tree.children.admin;
		if (mode) this.renderSide(mode, mode.name || 'admin');

		let node = tree, url = '';
		if (L.env.dispatchpath.length >= 3) {
			for (let i = 0; i < 3 && node; i++) {
				node = node.children[L.env.dispatchpath[i]];
				url = url + (url ? '/' : '') + L.env.dispatchpath[i];
			}
			if (node) this.renderTabMenu(node, url);
		}
	},

	renderSide(tree, base) {
		const ul = document.querySelector('#bd-menu');
		if (!ul) return;

		// все страницы второго уровня: «раздел/страница» → узел
		const pages = {}, order = [];
		ui.menu.getChildren(tree).forEach(sec => {
			if (sec.name == 'logout') return;
			ui.menu.getChildren(sec).forEach(pg => {
				const p = sec.name + '/' + pg.name;
				pages[p] = { sec: sec, node: pg };
				order.push(p);
			});
		});
		const used = {};
		const cur = (L.env.dispatchpath[1] || '') + '/' + (L.env.dispatchpath[2] || '');

		const add = (g, items) => {
			items = items.filter(it => pages[it[0]] && !used[it[0]]);
			items.forEach(it => used[it[0]] = true);
			if (!items.length) return;
			const active = items.some(it => it[0] == cur);
			const li = E('li', { 'class': 'bd-item' + (active ? ' active open' : '') });
			if (g.path) {
				li.appendChild(E('a', { 'href': L.url(base, g.path) }, [icon(g.icon), E('span', { 'class': 'bd-label' }, g.title)]));
			}
			else {
				li.appendChild(E('a', { 'href': '#', 'click': ev => { ev.preventDefault(); li.classList.toggle('open'); } },
					[icon(g.icon), E('span', { 'class': 'bd-label' }, g.title), E('span', { 'class': 'bd-caret' })]));
				li.appendChild(E('ul', { 'class': 'bd-sub' }, items.map(it => E('li', { 'class': it[0] == cur ? 'active' : '' },
					E('a', { 'href': L.url(base, it[0]) }, it[1])))));
			}
			ul.appendChild(li);
		};

		MENU.forEach(g => {
			if (g.auto) add(g, order.filter(p => p.indexOf(g.auto + '/') == 0).map(p => [p, _(pages[p].node.title)]));
			else if (g.path) add(g, [[g.path, g.title]]);
			else if (g.items) add(g, g.items);
			else if (g.rest) add(g, order.filter(p => !used[p] && HIDE.indexOf(p) < 0)
				.map(p => [p, _(pages[p].sec.title) + ' · ' + _(pages[p].node.title)]));
		});

		ul.appendChild(E('li', { 'class': 'bd-item' }, E('a', { 'href': L.url(base, 'logout') },
			[icon('logout'), E('span', { 'class': 'bd-label' }, 'Выйти')])));
		document.body.classList.add('bd-has-menu');
		this.rebrand();
	},

	// упоминания базовой системы в текстах страниц → BlackDemon OS
	rebrand() {
		const root = document.querySelector('#maincontent');
		if (!root || !window.MutationObserver) return;
		const fix = () => {
			const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
			let n;
			while ((n = w.nextNode())) {
				const t = n.nodeValue;
				if (t.indexOf('OpenWrt') < 0 && t.indexOf('LuCI') < 0) continue;
				const tag = n.parentNode && n.parentNode.nodeName;
				if (tag == 'TEXTAREA' || tag == 'SCRIPT' || tag == 'STYLE' || tag == 'CODE' || tag == 'PRE') continue;
				const v = t.replace(/\s*\/\s*LuCI\b.*$/, '').replace(/LuCI\s+\S+\s+branch\s*\S*/g, 'BlackDemon')
					.replace(/OpenWrt/g, 'BlackDemon OS').replace(/(BlackDemon OS [0-9.]+)\s+r\d+-[0-9a-f]+/, '$1');
				if (v != t) n.nodeValue = v;
			}
		};
		let pending = false;
		new MutationObserver(() => {
			if (pending) return;
			pending = true;
			requestAnimationFrame(() => { pending = false; fix(); });
		}).observe(root, { childList: true, subtree: true, characterData: true });
		fix();
	},

	renderTabMenu(tree, url, level) {
		const container = document.querySelector('#tabmenu');
		const ul = E('ul', { 'class': 'tabs' });
		const children = ui.menu.getChildren(tree);
		let activeNode = null;

		children.forEach(child => {
			const isActive = (L.env.dispatchpath[3 + (level || 0)] == child.name);
			ul.appendChild(E('li', { 'class': 'tabmenu-item-%s %s'.format(child.name, isActive ? ' active' : '') }, [
				E('a', { 'href': L.url(url, child.name) }, [ _(child.title) ])]));
			if (isActive) activeNode = child;
		});

		if (ul.children.length == 0) return E([]);
		container.appendChild(ul);
		container.style.display = '';
		if (activeNode) this.renderTabMenu(activeNode, url + '/' + activeNode.name, (level || 0) + 1);
		return ul;
	}
});
