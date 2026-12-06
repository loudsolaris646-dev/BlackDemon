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
	logout: '<path d="M14 4h4a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-4M10 16l-4-4 4-4M6 12h10"/>',
	_: '<circle cx="12" cy="12" r="3.5"/>'
};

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
		const kids = ui.menu.getChildren(tree);
		// раздел проекта — первым
		kids.sort((a, b) => (b.name == 'blackdemon') - (a.name == 'blackdemon'));

		kids.forEach(child => {
			const subs = ui.menu.getChildren(child);
			const active = L.env.dispatchpath[1] == child.name;
			const li = E('li', { 'class': 'bd-item' + (active ? ' active open' : '') });
			const link = E('a', {
				'href': subs.length ? '#' : L.url(base, child.name),
				'click': subs.length ? function(ev) { ev.preventDefault(); li.classList.toggle('open'); } : null
			}, [icon(child.name), E('span', { 'class': 'bd-label' }, _(child.title)),
				subs.length ? E('span', { 'class': 'bd-caret' }) : '']);
			li.appendChild(link);

			if (subs.length) {
				li.appendChild(E('ul', { 'class': 'bd-sub' }, subs.map(s => E('li', {
					'class': (active && L.env.dispatchpath[2] == s.name) ? 'active' : ''
				}, E('a', { 'href': L.url(base, child.name, s.name) }, _(s.title))))));
			}
			ul.appendChild(li);
		});
		document.body.classList.add('bd-has-menu');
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
