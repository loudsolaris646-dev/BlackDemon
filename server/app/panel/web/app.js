'use strict';
/* BlackDemon Control — панель всего сервиса BlackDemon (без фреймворков, строгий CSP) */
const $ = (s, r = document) => r.querySelector(s);
const esc = v => String(v ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const bytes = b => { if (!b) return '0'; const u = ['Б','КБ','МБ','ГБ','ТБ']; let i = 0; while (b >= 1024 && i < 4) { b /= 1024; i++; } return b.toFixed(i > 2 ? 2 : 0) + ' ' + u[i]; };
const dt = v => v ? new Date(typeof v === 'number' ? v * 1000 : v).toLocaleString('ru-RU', {dateStyle: 'short', timeStyle: 'short'}) : '—';
const dOnly = v => v ? new Date(v).toISOString().slice(0, 10) : '';
const flag = cc => cc && cc.length === 2 && cc !== 'XX' ? String.fromCodePoint(...[...cc.toUpperCase()].map(c => 127397 + c.charCodeAt())) : '🌐';
const GB = 1024 ** 3;
let ME = null, timer = null;

async function api(method, path, body) {
  const r = await fetch('api/' + path, {method, credentials: 'same-origin',
    headers: {'Content-Type': 'application/json', 'X-BD-CSRF': '1'}, body: body ? JSON.stringify(body) : undefined});
  if (r.status === 401 && !path.startsWith('auth/login')) { showLogin(); throw new Error('Требуется вход'); }
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(typeof data.detail === 'string' ? data.detail : data.detail ? data.detail.map(d => d.msg).join('; ') : 'Ошибка ' + r.status);
  return data;
}
function toast(msg, bad) { const t = $('#toast'); t.textContent = msg; t.className = 'toast on' + (bad ? ' bad' : ''); clearTimeout(t._t); t._t = setTimeout(() => t.className = 'toast', 3500); }
async function run(fn) { try { return await fn(); } catch (e) { toast(e.message, true); } }
function modal(html) { $('#modalBody').innerHTML = html; $('#modal').classList.remove('hidden'); }
function closeModal() { $('#modal').classList.add('hidden'); clearInterval(timer); }
$('#modalX').onclick = closeModal;
$('#modal').addEventListener('click', e => { if (e.target.id === 'modal') closeModal(); });
function download(name, obj) {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([typeof obj === 'string' ? obj : JSON.stringify(obj, null, 2)], {type: 'application/json'}));
  a.download = name; a.click();
}
function copy(text) { navigator.clipboard.writeText(text).then(() => toast('Скопировано')); }
function qr(el, text, size = 190) { if (window.QRCode && text) { const b = document.createElement('div'); b.className = 'qr'; el.append(b); new QRCode(b, {text, width: size, height: size}); } }
const form = el => Object.fromEntries(new FormData(el));

/* ---------------- вход ---------------- */
function showLogin() { $('#shell').classList.add('hidden'); $('#login').classList.remove('hidden'); }
$('#loginForm').addEventListener('submit', async e => {
  e.preventDefault(); $('#loginErr').textContent = '';
  try {
    const r = await api('POST', 'auth/login', form(e.target));
    if (r.need_totp) { $('#totpRow').classList.remove('hidden'); $('[name=totp]').focus(); return; }
    e.target.reset(); $('#totpRow').classList.add('hidden'); boot();
  } catch (err) { $('#loginErr').textContent = err.message; }
});
$('#logoutBtn').onclick = async () => { await run(() => api('POST', 'auth/logout')); showLogin(); };

/* ---------------- навигация ---------------- */
const PAGES = [
  ['dash', '◉', 'Обзор', 'support'], ['users', '◎', 'Клиенты', 'support'], ['nodes', '⬢', 'Ноды', 'support'],
  ['payments', '₽', 'Оплаты', 'admin'], ['releases', '⇡', 'Релизы', 'support'], ['notices', '✉', 'Уведомления', 'admin'],
  ['profiles', '⌘', 'Протоколы', 'admin'], ['clients', '⇅', 'Роутер/моб.', 'support'],
  ['vds', '▣', 'Сервер VDS', 'admin'], ['settings', '⚙', 'Настройки', 'admin'], ['import', '⇪', 'Переезд', 'owner'],
  ['admins', '♛', 'Админы', 'owner'],
  ['audit', '☰', 'Журнал', 'admin'], ['account', '⚿', 'Аккаунт', 'support'],
];
const RANK = {support: 1, admin: 2, owner: 3};
const can = r => RANK[ME.role] >= RANK[r];
function nav() {
  const cur = location.hash.slice(1) || 'dash';
  const html = PAGES.filter(p => can(p[3])).map(p => `<a href="#${p[0]}" class="${p[0] === cur ? 'on' : ''}"><span class="ic">${p[1]}</span>${p[2]}</a>`).join('');
  $('#nav').innerHTML = html; $('#tabbar').innerHTML = html;
}
window.addEventListener('hashchange', route);
async function boot() {
  try { ME = await api('GET', 'auth/me'); } catch { return showLogin(); }
  $('#login').classList.add('hidden'); $('#shell').classList.remove('hidden');
  $('#meName').textContent = `${ME.username} · ${ME.role}`;
  route();
}
function route() {
  if (!ME) return;
  clearInterval(timer); nav();
  const p = PAGES.find(x => x[0] === (location.hash.slice(1) || 'dash')) || PAGES[0];
  $('#title').textContent = p[2]; $('#topActions').innerHTML = '';
  $('#view').innerHTML = '<p class="mut">Загрузка…</p>';
  run(() => VIEWS[p[0]]());
}
const ACTIONS = {};
document.addEventListener('click', e => {
  const el = e.target.closest('[data-a]');
  if (!el) return;
  e.preventDefault();
  const fn = ACTIONS[el.dataset.a];
  if (fn) run(() => fn(el.dataset, el));
});
ACTIONS.cp = d => copy(d.t);

/* ---------------- задания ---------------- */
function watchJob(id, title, done) {
  modal(`<h2>${esc(title)}</h2><p id="jobSt"></p><pre class="log" id="jobLog"></pre>`);
  const tick = async () => {
    const j = await api('GET', 'jobs/' + id).catch(() => null);
    const log = $('#jobLog'); if (!j || !log) return;
    const bottom = log.scrollTop + log.clientHeight >= log.scrollHeight - 30;
    log.textContent = j.log || ''; if (bottom) log.scrollTop = log.scrollHeight;
    $('#jobSt').innerHTML = statusPill(j.status);
    if (j.status !== 'running') { clearInterval(timer); done && done(); }
  };
  clearInterval(timer); tick(); timer = setInterval(tick, 1200);
}
ACTIONS.job = d => watchJob(d.id, d.title || 'Задание');
const statusPill = s => s === 'ok' ? '<span class="pill ok">готово</span>' : s === 'running' ? '<span class="pill warn">выполняется…</span>' : '<span class="pill bad">ошибка</span>';
const stat = (l, v, sub) => `<div class="card stat"><div class="v">${esc(v)}</div><div class="l">${esc(l)}${sub ? ' · ' + esc(sub) : ''}</div></div>`;
const userPill = s => `<span class="pill ${s === 'ACTIVE' ? 'ok' : s === 'DISABLED' ? 'bad' : 'warn'}">${({ACTIVE: 'активен', EXPIRED: 'истёк', LIMITED: 'лимит', DISABLED: 'отключён'})[s] || esc(s)}</span>`;

/* ================= страницы ================= */
const VIEWS = {};

VIEWS.dash = async () => {
  const d = await api('GET', 'dashboard');
  const max = Math.max(1, ...d.traffic.map(x => x.b));
  const m1 = d.money.d1, m30 = d.money.d30;
  $('#view').innerHTML = `
  <div class="grid g4">
    ${stat('Онлайн сейчас', d.users.online)}${stat('Активных клиентов', d.users.ACTIVE, `всего ${d.users.total}`)}
    ${stat('Нод в строю', `${d.nodes.filter(n => n.alive && n.enabled).length}/${d.nodes.length}`)}
    ${stat('Новых за сутки', d.users.new24, `истёк ${d.users.EXPIRED} · лимит ${d.users.LIMITED}`)}
    ${stat('Выручка 24 ч', `${m1.rub} ₽`, `${m1.stars} ⭐`)}${stat('Выручка 30 дней', `${m30.rub} ₽`, `${m30.stars} ⭐ · ${m30.count} опл.`)}
    ${stat('Устройства (7 дн.)', d.devices.app + d.devices.router + d.devices.other, `📱 ${d.devices.app} · 🛜 ${d.devices.router} · др. ${d.devices.other}`)}
    ${stat('Релизы', `${d.releases.app.version || '—'}`, `роутер: сборка ${d.releases.router.build || '—'}`)}
  </div>
  <div class="card" style="margin-top:12px"><div class="row"><h2 style="margin:0">Трафик за 14 дней</h2><span class="sp"></span>
    <span class="mut" style="font-size:12px">синхронизация ${dt(d.lastSync)}</span></div>
    <div class="chart">${d.traffic.map(x => `<div title="${x.day}: ${bytes(x.b)}"><i style="height:${Math.max(2, x.b / max * 100)}%"></i><span>${x.day.slice(8)}</span></div>`).join('') || '<p class="mut">пока нет данных</p>'}</div></div>
  <h2 style="margin-top:20px">Ноды</h2><div class="grid g2">${d.nodes.map(nodeCard).join('') || '<p class="mut">Нод пока нет — добавь в разделе «Ноды» или перенеси из Remnawave («Переезд»).</p>'}</div>
  <h2 style="margin-top:20px">Задания</h2>
  <div class="card tbl"><table>${d.jobs.map(j => `<tr><td><a href="#" data-a="job" data-id="${j.id}" data-title="${esc(j.kind + ' · ' + j.target)}">${esc(j.kind)}</a></td>
    <td class="mono">${esc(j.target)}</td><td>${statusPill(j.status)}</td><td class="hide-m mut">${dt(j.created_at)}</td></tr>`).join('') || '<tr><td class="mut">пусто</td></tr>'}</table></div>`;
  timer = setInterval(() => (location.hash.slice(1) || 'dash') === 'dash' && VIEWS.dash().catch(() => {}), 30000);
};
function nodeCard(n) {
  const st = !n.enabled ? '<span class="pill">выключена</span>' : !n.installed ? '<span class="pill warn">нет агента</span>'
    : n.alive ? '<span class="pill ok"><i class="dot"></i>онлайн</span>' : '<span class="pill bad"><i class="dot"></i>офлайн</span>';
  const lim = n.traffic_limit ? Math.min(100, n.used_bytes / n.traffic_limit * 100) : 0;
  const s = n.sys || {};
  const up = s.uptime ? Math.floor(s.uptime / 86400) + ' дн.' : '';
  const sp = (n.traffic14 || []).length ? `<div class="spark" title="трафик за 14 дней">${(() => { const mx = Math.max(1, ...n.traffic14); return n.traffic14.map(b => `<i style="height:${Math.max(4, b / mx * 100)}%"></i>`).join(''); })()}</div>` : '';
  return `<div class="card node"><div class="hd"><h3>${flag(n.country)} ${esc(n.name)} ${n.wl ? '<span class="pill">WL</span>' : ''}</h3>${st}</div>
   <div class="row mut"><span class="mono">${esc(n.address)}</span>${n.camouflage ? ` <span class="pill ${n.camo_status === 'ok' ? 'ok' : 'warn'}" title="маскировка: ${esc(n.camo_status || '')}">🎭 свой сайт</span>` : ''}<span class="sp"></span><span>${n.ping_ms != null ? n.ping_ms + ' мс' : '—'}</span>·<span>👤 ${n.users_online}</span></div>
   <div class="row mut" style="font-size:12px"><span>Трафик ${bytes(n.used_bytes)}${n.traffic_limit ? ' / ' + bytes(n.traffic_limit) : ''}</span><span class="sp"></span>
   <span>${s.load ? 'LA ' + s.load[0].toFixed(2) : ''} ${s.memTotal ? '· RAM ' + Math.round((1 - s.memAvailable / s.memTotal) * 100) + '%' : ''} · Xray ${esc(n.xray_version || '—')}</span></div>
   ${n.traffic_limit ? `<div class="bar"><i style="width:${lim}%"></i></div>` : ''}
   ${s.diskTotal ? `<div class="mut" style="font-size:12px">Диск свободно ${bytes(s.diskFree)} из ${bytes(s.diskTotal)} · аптайм ${up} · CPU ${s.cpus || '?'}</div>` : ''}${sp}
   ${n.last_error && n.installed ? `<div class="err" style="font-size:12px">${esc(n.last_error)}</div>` : ''}</div>`;
}

/* ---------------- клиенты ---------------- */
let uPage = 0, uStatus = '', uQ = '';
VIEWS.users = async () => {
  $('#topActions').innerHTML = '<button class="btn primary" data-a="userNew">+ Клиент</button>';
  const d = await api('GET', `users?q=${encodeURIComponent(uQ)}&page=${uPage}&status=${uStatus}`);
  const pages = Math.max(1, Math.ceil(d.total / (d.size || 30)));
  $('#view').innerHTML = `<form class="row" id="us" style="margin-bottom:12px">
    <input name="q" value="${esc(uQ)}" placeholder="username, Telegram ID, UUID, ссылка" style="flex:1;min-width:180px">
    <select name="status" style="width:auto"><option value="">все</option>${['ACTIVE', 'EXPIRED', 'LIMITED', 'DISABLED'].map(s => `<option ${s === uStatus ? 'selected' : ''} value="${s}">${s}</option>`).join('')}</select>
    <button class="btn">Найти</button></form>
  <div class="card tbl"><table><tr><th>Клиент</th><th>Статус</th><th class="hide-m">Трафик</th><th>До</th></tr>
  ${d.users.map(u => `<tr><td><a href="#" data-a="user" data-id="${u.id}">${esc(u.username)}</a>
    <div class="mut" style="font-size:11px">${u.telegramId ? 'TG ' + esc(u.telegramId) : ''} ${u.onlineAt ? '· был ' + dt(u.onlineAt) : ''}</div></td>
    <td>${userPill(u.status)}<div class="mut" style="font-size:11px">📱 ${u.devices}/${u.hwidDeviceLimit || '∞'} · ${u.balance} ₽</div></td><td class="hide-m">${bytes(u.usedTrafficBytes)}${u.trafficLimitBytes ? ' / ' + bytes(u.trafficLimitBytes) : ''}</td>
    <td class="mut">${dt(u.expireAt)}</td></tr>`).join('') || '<tr><td colspan=4 class="mut">никого</td></tr>'}</table></div>
  ${uQ ? '' : `<div class="row" style="margin-top:10px"><button class="btn sm" data-a="pg" data-d="-1" ${uPage ? '' : 'disabled'}>←</button>
    <span class="mut">стр. ${uPage + 1} из ${pages} · всего ${d.total}</span><button class="btn sm" data-a="pg" data-d="1" ${uPage + 1 >= pages ? 'disabled' : ''}>→</button></div>`}`;
  $('#us').onsubmit = e => { e.preventDefault(); const f = form(e.target); uQ = f.q.trim(); uStatus = f.status; uPage = 0; run(VIEWS.users); };
};
ACTIONS.pg = d => { uPage = Math.max(0, uPage + +d.d); return VIEWS.users(); };
ACTIONS.userNew = () => {
  modal(`<h2>Новый клиент</h2><form id="nu">
    <label>Username<input name="username" required pattern="[A-Za-z0-9_.@-]{2,48}"></label>
    <div class="row"><label style="flex:1">Дней<input name="days" type="number" value="30" min="1"></label>
    <label style="flex:1">Лимит, ГБ (0 = ∞)<input name="traffic_gb" type="number" value="0" step="any"></label></div>
    <label>Telegram ID<input name="telegram_id" inputmode="numeric"></label>
    <label>Сброс трафика<select name="reset_strategy"><option value="NO_RESET">нет</option><option value="MONTH">каждый месяц</option></select></label>
    <label>Устройств (пусто — по умолчанию)<input name="device_limit" type="number" min="0"></label>
    <label>Заметка<input name="description"></label><button class="btn primary">Создать</button></form>`);
  $('#nu').onsubmit = e => { e.preventDefault(); run(async () => {
    const f = form(e.target);
    const u = await api('POST', 'users', {...f, days: +f.days, traffic_gb: +f.traffic_gb, telegram_id: f.telegram_id ? +f.telegram_id : null,
      device_limit: f.device_limit === '' ? null : +f.device_limit});
    toast('Клиент создан'); VIEWS.users(); ACTIONS.user({id: u.id});
  }); };
};
ACTIONS.user = async d => {
  const u = await api('GET', 'users/' + d.id);
  const adm = can('admin');
  modal(`<div class="row"><h2 style="margin:0">${esc(u.username)}</h2>${userPill(u.status)}</div>
   <table style="margin-top:10px">
   <tr><td class="mut">Действует до</td><td>${dt(u.expireAt)}</td></tr>
   <tr><td class="mut">Трафик</td><td>${bytes(u.usedTrafficBytes)} / ${u.trafficLimitBytes ? bytes(u.trafficLimitBytes) : '∞'} <span class="mut">(всего ${bytes(u.lifetimeUsedTrafficBytes)})</span></td></tr>
   <tr><td class="mut">Онлайн</td><td>${dt(u.onlineAt)}</td></tr>
   <tr><td class="mut">Подписка</td><td class="mono"><a href="#" data-a="cp" data-t="${esc(u.subscriptionUrl)}">${esc(u.subscriptionUrl)}</a>
     <div class="mut" style="font-size:11px">обновлял ${dt(u.subLastOpenedAt)} ${esc((u.subLastUserAgent || '').slice(0, 40))}</div></td></tr>
   <tr><td class="mut">Xray JSON</td><td class="mono"><a href="#" data-a="cp" data-t="${esc(u.links.json)}">…/json</a> · <a href="#" data-a="cp" data-t="${esc(u.links.router)}">…/router</a></td></tr>
   <tr><td class="mut">Telegram</td><td>${esc(u.telegramId || '—')}</td></tr>
   <tr><td class="mut">UUID</td><td class="mono">${esc(u.vlessUuid)}</td></tr>
   <tr><td class="mut">Кабинет</td><td>${esc(u.account.login)} / <span class="mono">${esc(u.account.password)}</span> · баланс <b>${u.account.balance} ₽</b> · ${esc(u.account.tariff)}</td></tr>
   <tr><td class="mut">В приложение</td><td class="mono"><a href="#" data-a="cp" data-t="${esc(u.links.import)}">${esc(u.links.import)}</a></td></tr></table>
   <h3 style="margin-top:12px">Устройства ${u.devicesList.length}/${u.hwidDeviceLimit || '∞'}</h3>
   <table>${u.devicesList.map(x => `<tr><td>${x.kind === 'router' ? '🛜' : x.kind === 'app' ? '📱' : '💻'} ${esc(x.model || x.platform || 'устройство')}
     <div class="mut" style="font-size:11px">${esc(x.platform || '')} ${esc(x.os_version || '')} · с ${dt(x.created_at)} · был ${dt(x.last_seen)}</div></td>
     <td><button class="btn sm" data-a="ua" data-id="${u.id}" data-x="device-delete" data-hwid="${esc(x.hwid)}">Отвязать</button></td></tr>`).join('') || '<tr><td class="mut">нет</td></tr>'}</table>
   ${u.payments.length ? `<h3 style="margin-top:12px">Оплаты</h3><table>${u.payments.map(p => `<tr><td class="mut">${dt(p.created_at)}</td><td>${esc(p.kind === 'plan' ? p.plan : 'баланс')}</td><td>${p.amount} ${p.currency === 'XTR' ? '⭐' : '₽'}</td><td class="mut">${esc(p.method)}</td></tr>`).join('')}</table>` : ''}
   <div id="uqr" style="margin-top:10px"></div>
   <div class="row" style="margin-top:12px">
     ${[30, 90, 180].map(x => `<button class="btn sm" data-a="ua" data-id="${u.id}" data-x="extend" data-days="${x}">+${x} дн.</button>`).join('')}
     <button class="btn sm" data-a="ua" data-id="${u.id}" data-x="reset-traffic">Сброс трафика</button>
     ${u.rawStatus === 'DISABLED' ? `<button class="btn sm" data-a="ua" data-id="${u.id}" data-x="enable">Включить</button>` : adm ? `<button class="btn sm danger" data-a="ua" data-id="${u.id}" data-x="disable">Отключить</button>` : ''}
     ${adm ? `<button class="btn sm" data-a="ua" data-id="${u.id}" data-x="balance">± Баланс</button>
       <button class="btn sm danger" data-a="ua" data-id="${u.id}" data-x="revoke">Новая ссылка</button>
       <button class="btn sm danger" data-a="ua" data-id="${u.id}" data-x="delete">Удалить</button>` : ''}
   </div>
   ${adm ? `<form id="ue" style="margin-top:14px"><h3>Изменить</h3>
     <div class="row"><label style="flex:1">Действует до<input name="expire_at" type="date" value="${dOnly(u.expireAt)}"></label>
     <label style="flex:1">Лимит, ГБ<input name="traffic_gb" type="number" step="any" value="${(u.trafficLimitBytes / GB).toFixed(2) * 1}"></label></div>
     <div class="row"><label style="flex:1">Telegram ID<input name="telegram_id" value="${esc(u.telegramId || '')}"></label>
     <label style="flex:1">Сброс<select name="reset_strategy"><option value="NO_RESET">нет</option><option value="MONTH" ${u.trafficLimitStrategy === 'MONTH' ? 'selected' : ''}>ежемесячно</option></select></label></div>
     <div class="row"><label style="flex:1">Устройств<input name="device_limit" type="number" min="0" value="${u.hwidDeviceLimit}"></label>
     <label style="flex:2">Заметка<input name="description" value="${esc(u.description || '')}"></label></div>
     <button class="btn primary">Сохранить</button></form>` : ''}`);
  qr($('#uqr'), u.subscriptionUrl, 170);
  const ue = $('#ue');
  if (ue) ue.onsubmit = e => { e.preventDefault(); run(async () => {
    const f = form(e.target);
    await api('PATCH', 'users/' + u.id, {expire_at: f.expire_at, traffic_gb: +f.traffic_gb, telegram_id: f.telegram_id ? +f.telegram_id : 0,
      description: f.description, reset_strategy: f.reset_strategy, device_limit: +f.device_limit});
    toast('Сохранено'); ACTIONS.user({id: u.id}); VIEWS.users();
  }); };
};
ACTIONS.ua = async d => {
  const msg = {revoke: 'Перевыпустить ссылку и UUID? Старые конфиги перестанут работать, устройства отвяжутся.', disable: 'Отключить клиента?', delete: 'Удалить клиента навсегда?'}[d.x];
  if (msg && !confirm(msg)) return;
  let rub = 0;
  if (d.x === 'balance') { const v = prompt('Сколько рублей добавить на баланс (минус — списать)?'); if (!v) return; rub = parseInt(v, 10); if (!rub) return; }
  await api('POST', `users/${d.id}/action`, {action: d.x, days: +d.days || 0, rub, hwid: d.hwid || ''});
  toast('Готово'); VIEWS.users();
  if (d.x === 'delete') closeModal(); else ACTIONS.user({id: d.id});
};

/* ---------------- ноды ---------------- */
VIEWS.nodes = async () => {
  if (can('admin')) $('#topActions').innerHTML = `<select class="btn" id="bulk" style="width:auto"><option value="">Все ноды…</option>
    <option value="sync">Отправить конфиги сейчас</option><option value="status">Состояние серверов</option><option value="restart">Перезапустить агент и Xray</option>
    <option value="xray-update">Обновить Xray + geo</option><option value="agent-update">Обновить агент</option></select>
    <button class="btn primary" data-a="nodeEdit">+ Нода</button>`;
  const bk = $('#bulk'); if (bk) bk.onchange = () => { const x = bk.value; bk.value = ''; if (!x || !confirm('Выполнить на всех установленных нодах?')) return;
    run(async () => { if (x === 'sync') { await api('POST', 'sync'); toast('Конфиги отправлены на ноды'); return VIEWS.nodes(); }
      const r = await api('POST', 'nodes/bulk', {action: x});
      modal(`<h2>Задания на нодах</h2><table>${r.jobs.map(j => `<tr><td>${esc(j.node)}</td><td><a href="#" data-a="job" data-id="${j.id || j.job}" data-title="${esc(x + ' · ' + j.node)}">лог</a></td></tr>`).join('') || '<tr><td class="mut">нет установленных нод</td></tr>'}</table>`); }); };
  const nodes = await api('GET', 'nodes');
  window._nodes = nodes;
  $('#view').innerHTML = `<div class="grid g2">${nodes.map(n => `<div class="card node">${nodeCard(n).replace(/^<div class="card node">|<\/div>$/g, '')}
    <div class="mut" style="font-size:12px">Агент: ${esc(n.host)}:${n.agent_port} · инбаунды: ${n.inbound_tags.length ? n.inbound_tags.map(esc).join(', ') : 'все из профиля'}</div>
    ${can('admin') ? `<div class="row">
      ${n.installed ? '' : `<button class="btn sm primary" data-a="install" data-id="${n.id}">Установить агент</button>`}
      <button class="btn sm" data-a="nodeEdit" data-id="${n.id}">Изменить</button>
      <button class="btn sm" data-a="nAct" data-id="${n.id}" data-x="toggle">${n.enabled ? 'Выключить' : 'Включить'}</button>
      ${n.installed ? `<select class="btn sm" data-node="${n.id}" style="width:auto"><option value="">Действия…</option>
        <option value="xray-restart">Перезапуск Xray</option><option value="xraylog">Логи Xray</option><option value="status">Состояние сервера</option>
        <option value="logs">Логи агента</option><option value="xray-update">Обновить Xray + geo</option><option value="agent-update">Обновить агент</option>
        <option value="camo">🎭 Маскировка под свой сайт</option><option value="speedtest">Тест скорости</option><option value="reinstall">Переустановить</option><option value="reboot">Перезагрузить сервер</option></select>` : ''}
    </div>` : ''}</div>`).join('') || '<p class="mut">Нод нет. Добавь новую или перенеси из Remnawave (раздел «Переезд»).</p>'}</div>`;
};
document.addEventListener('change', e => {
  const s = e.target.closest('[data-node]');
  if (!s || !s.value) return;
  const x = s.value, id = s.dataset.node; s.value = '';
  run(async () => {
    if (x === 'xraylog') { const r = await api('GET', `nodes/${id}/xray-logs`); return modal(`<h2>Логи Xray</h2><pre class="log">${esc(r.lines.join('\n'))}</pre>`); }
    if (x === 'reinstall') return ACTIONS.install({id});
    if (x === 'camo') return ACTIONS.camo({id});
    if (x === 'reboot' && !confirm('Перезагрузить сервер?')) return;
    const r = await api('POST', `nodes/${id}/action`, {action: x});
    if (r.job) watchJob(r.job, x); else toast('Готово');
  });
});
ACTIONS.camo = async d => {
  const c = await api('GET', `nodes/${d.id}/camouflage`);
  const frame = h => `<iframe sandbox="" style="width:100%;height:320px;border:1px solid var(--line,#333);border-radius:10px;background:#fff" srcdoc="${esc(h)}"></iframe>`;
  modal(`<h2>🎭 Маскировка под свой сайт</h2>
    <p class="mut" style="font-size:13px">Посторонний, открывший ноду (сканер, ТСПУ, браузер), увидит настоящий сайт <b class="mono">https://${esc(c.domain)}</b>
    с сертификатом Let's Encrypt, а не чужой сайт-донор. Reality отдаёт этот сайт всем, кто не клиент; SNI клиентов = домен ноды.
    Нужно: A-запись <span class="mono">${esc(c.domain)}</span> → IP ноды (без прокси Cloudflare) и открытый порт 80.</p>
    ${c.domain_ok ? '' : '<p class="err">Адрес ноды — IP. Укажите домен в «Изменить» → «Адрес для клиентов».</p>'}
    <p>Сейчас: ${c.enabled ? `<span class="pill ${c.status === 'ok' ? 'ok' : 'warn'}">включена</span> ${esc(c.status || '')} · с ${dt(c.since)}` : '<span class="pill">выключена</span>'}</p>
    <form id="cf"><label>Сайт<select name="template">${Object.entries(c.templates).map(([k, v]) => `<option value="${k}" ${k === c.template ? 'selected' : ''}>${esc(v)}</option>`).join('')}</select></label>
    <label id="chtml" style="display:none">Свой HTML (index.html)<textarea name="html" rows="8" class="mono">${esc(c.html)}</textarea></label>
    <label>E-mail для Let's Encrypt (пусто — из настроек сервера)<input name="email" type="email"></label>
    <div id="cprev">${frame(c.preview)}</div>
    <div class="row" style="margin-top:10px"><button class="btn primary">${c.enabled ? 'Обновить сайт' : 'Включить маскировку'}</button>
    ${c.enabled ? '<button type="button" class="btn danger" id="coff">Выключить</button>' : ''}</div></form>`);
  const f = $('#cf'), tpl = f.template, ht = f.html;
  const prev = () => run(async () => { $('#chtml').style.display = tpl.value === 'custom' ? '' : 'none';
    const r = await api('POST', `nodes/${d.id}/camouflage/preview`, {template: tpl.value, html: ht.value}); $('#cprev').innerHTML = frame(r.html); });
  tpl.onchange = prev; ht.onchange = prev; $('#chtml').style.display = tpl.value === 'custom' ? '' : 'none';
  f.onsubmit = e => { e.preventDefault(); run(async () => {
    const r = await api('POST', `nodes/${d.id}/camouflage`, {enabled: true, template: tpl.value, html: ht.value, email: f.email.value});
    closeModal(); watchJob(r.job, 'маскировка'); }); };
  const off = $('#coff'); if (off) off.onclick = () => confirm('Выключить маскировку? Reality вернётся к сайту-донору из профиля.') && run(async () => {
    await api('POST', `nodes/${d.id}/camouflage`, {enabled: false}); closeModal(); toast('Маскировка выключена'); VIEWS.nodes(); });
};
ACTIONS.nAct = async d => { await api('POST', `nodes/${d.id}/action`, {action: d.x}); VIEWS.nodes(); };
ACTIONS.nodeEdit = async d => {
  const nd = d.id ? {} : ((await api('GET', 'settings').catch(() => ({}))).node_defaults || {});
  const n = d.id ? window._nodes.find(x => x.id == d.id) : {name: '', country: '', address: '', host: '', agent_port: nd.agent_port || 2222, ssh_port: nd.ssh_port || 22, ssh_user: nd.ssh_user || 'root', profile_id: null, inbound_tags: [], traffic_limit: 0, reset_day: 0, sort: 100, enabled: 1};
  const profiles = await api('GET', 'profiles');
  modal(`<h2>${d.id ? 'Нода ' + esc(n.name) : 'Новая нода'}</h2><form id="nf">
    <div class="row"><label style="flex:2">Название<input name="name" value="${esc(n.name)}" required></label>
    <label style="flex:1">Страна<input name="country" value="${esc(n.country)}" maxlength="2" placeholder="DE"></label></div>
    <label>Адрес для клиентов (домен)<input name="address" value="${esc(n.address)}" required placeholder="s4.layersync.online"></label>
    <label>IP для SSH и агента (пусто = как адрес)<input name="host" value="${esc(n.host === n.address ? '' : n.host)}"></label>
    <div class="row"><label style="flex:1">SSH порт<input name="ssh_port" type="number" value="${n.ssh_port}"></label>
    <label style="flex:1">SSH user<input name="ssh_user" value="${esc(n.ssh_user)}"></label>
    <label style="flex:1">Порт агента<input name="agent_port" type="number" value="${n.agent_port}"></label></div>
    <label>Профиль<select name="profile_id"><option value="">—</option>${profiles.map(p => `<option value="${p.id}" ${p.id === n.profile_id ? 'selected' : ''}>${esc(p.name)}</option>`).join('')}</select></label>
    <div id="nibs"></div>
    <div class="row"><label style="flex:1">Лимит трафика ноды, ГБ<input name="traffic_limit_gb" type="number" step="any" value="${Math.round(n.traffic_limit / GB)}"></label>
    <label style="flex:1">День сброса (0 = нет)<input name="reset_day" type="number" min="0" max="28" value="${n.reset_day}"></label>
    <label style="flex:1">Порядок<input name="sort" type="number" value="${n.sort}"></label></div>
    <div class="row"><button class="btn primary">Сохранить</button>${d.id ? `<button class="btn danger" data-a="nodeDel" data-id="${d.id}">Удалить</button>` : ''}</div></form>`);
  const sel = $('[name=profile_id]');
  const draw = () => { const p = profiles.find(x => x.id == sel.value);
    $('#nibs').innerHTML = p ? `<label>Инбаунды на этой ноде (ничего не отмечено = все)</label>${p.inbounds.map(i => `<label class="chk"><input type="checkbox" name="ib" value="${esc(i.tag)}" ${n.inbound_tags.includes(i.tag) ? 'checked' : ''}> ${esc(i.tag)} · ${esc(i.network)}/${esc(i.security)} :${i.port}</label>`).join('')}` : ''; };
  sel.onchange = draw; draw();
  $('#nf').onsubmit = e => { e.preventDefault(); run(async () => {
    const fd = new FormData(e.target); const f = Object.fromEntries(fd);
    const body = {...f, agent_port: +f.agent_port, ssh_port: +f.ssh_port, profile_id: f.profile_id ? +f.profile_id : null,
      inbound_tags: fd.getAll('ib'), traffic_limit_gb: +f.traffic_limit_gb, reset_day: +f.reset_day, sort: +f.sort, enabled: !!n.enabled};
    delete body.ib;
    await api(d.id ? 'PUT' : 'POST', d.id ? 'nodes/' + d.id : 'nodes', body);
    closeModal(); toast('Сохранено'); VIEWS.nodes();
  }); };
};
ACTIONS.nodeDel = async d => { if (!confirm('Удалить ноду из панели? Сервер не трогается.')) return; await api('DELETE', 'nodes/' + d.id); closeModal(); VIEWS.nodes(); };
ACTIONS.install = async d => {
  const k = await api('GET', 'sshkey');
  const nd = (await api('GET', 'settings').catch(() => ({}))).node_defaults || {};
  modal(`<h2>Установка агента BlackDemon</h2>
   <p class="mut">Поставит Xray + агент, закроет сервер фаерволом, остановит remnanode (если был). Ключи Reality и клиенты придут из панели.</p>
   ${k.panel_ip ? '' : '<p class="err">BD_PANEL_PUBLIC_IP не задан — порт агента будет открыт всем (защита только mTLS).</p>'}
   <form id="inf"><label>Пароль root (один раз, не сохраняется). Пусто — если ключ панели уже на сервере<input name="password" type="password" autocomplete="off"></label>
   <label>…или приватный ключ<textarea name="private_key" style="min-height:60px"></textarea></label>
   <label>Открыть порты (пусто = порты профиля)<input name="open_ports" placeholder="443,8443,2053" value="${esc(nd.open_ports || '')}"></label>
   <label>Новый SSH-порт (необязательно)<input name="new_ssh_port" type="number"></label>
   <label class="chk"><input type="checkbox" name="disable_password" ${nd.disable_password !== false ? 'checked' : ''}> Вход по SSH только по ключу</label>
   <label class="chk"><input type="checkbox" name="icmp_off" ${nd.icmp_off ? 'checked' : ''}> Не отвечать на ping</label>
   <button class="btn primary">Установить</button></form>
   <p class="mut" style="margin-top:12px">Ключ панели (можно заранее положить в ~/.ssh/authorized_keys):</p><pre class="log">${esc(k.pubkey)}</pre>`);
  $('#inf').onsubmit = e => { e.preventDefault(); run(async () => {
    const f = form(e.target);
    const r = await api('POST', `nodes/${d.id}/install`, {...f, new_ssh_port: f.new_ssh_port ? +f.new_ssh_port : null,
      disable_password: !!f.disable_password, icmp_off: !!f.icmp_off});
    watchJob(r.job, 'Установка агента', () => VIEWS.nodes());
  }); };
};

/* ---------------- протоколы (профили) ---------------- */
VIEWS.profiles = async () => {
  const [t, profiles] = await Promise.all([api('GET', 'templates'), api('GET', 'profiles')]);
  $('#view').innerHTML = `<div class="grid g2">
   <form class="card" id="tf"><h2>Новый профиль из шаблона</h2>
    <label>Шаблон<select name="template">${Object.entries(t.templates).map(([k, v]) => `<option value="${k}">${esc(v.title)}</option>`).join('')}</select></label>
    <p class="mut" id="tdesc"></p>
    <label>SNI (сайт-донор Reality)<input name="sni" list="snis" value="${esc(t.defaults.sni)}"><datalist id="snis">${t.sni.map(s => `<option value="${esc(s)}">`).join('')}</datalist></label>
    <div class="row"><label style="flex:1">Vision<input name="port_tcp" type="number" value="${t.defaults.port_tcp}"></label>
    <label style="flex:1">XHTTP<input name="port_xhttp" type="number" value="${t.defaults.port_xhttp}"></label>
    <label style="flex:1">XHTTP-UP<input name="port_up" type="number" value="${t.defaults.port_up}"></label></div>
    <label class="chk"><input type="checkbox" name="block_torrent" checked> Блокировать торренты</label>
    <label class="chk"><input type="checkbox" name="block_ru"> Нода не ходит на российские IP/домены</label>
    <button class="btn primary">Сгенерировать</button></form>
   <div class="card" id="tres"><h2>Результат</h2><p class="mut">Ключи Reality, shortId и пути XHTTP — новые при каждой генерации. Клиенты в профиль не пишутся: панель подставляет их сама.</p></div></div>
   <h2 style="margin-top:20px">Профили</h2>
   <div class="grid g2">${profiles.map(p => `<div class="card"><div class="row"><h3>${esc(p.name)}</h3><span class="sp"></span><span class="pill">нод: ${p.nodes}</span></div>
    <p class="mut" style="font-size:12px">${p.inbounds.map(i => `${esc(i.tag)} · ${esc(i.protocol)} ${esc(i.network)}/${esc(i.security)} :${i.port}`).join('<br>')}</p>
    <div class="row"><button class="btn sm" data-a="profEdit" data-id="${p.id}">Редактировать</button>
    ${p.nodes ? '' : `<button class="btn sm danger" data-a="profDel" data-id="${p.id}">Удалить</button>`}</div></div>`).join('') || '<p class="mut">Профилей нет.</p>'}</div>`;
  const desc = () => $('#tdesc').textContent = t.templates[$('[name=template]').value].desc;
  $('[name=template]').onchange = desc; desc();
  $('#tf').onsubmit = e => { e.preventDefault(); run(async () => {
    const f = form(e.target);
    const r = await api('POST', 'templates/build', {template: f.template, params: {sni: f.sni, port_tcp: +f.port_tcp,
      port_xhttp: +f.port_xhttp, port_up: +f.port_up, block_torrent: !!f.block_torrent, block_ru: !!f.block_ru}});
    $('#tres').innerHTML = `<h2>Результат</h2><p class="mut">Public key: <span class="mono">${esc(r.publicKey)}</span></p>
      <textarea id="cfgTxt" style="min-height:240px">${esc(JSON.stringify(r.config, null, 2))}</textarea>
      <label>Название<input id="pname" value="BD ${esc(t.templates[f.template].title)}"></label>
      <div class="row"><button class="btn primary" data-a="profSaveNew">Сохранить профиль</button><button class="btn" data-a="dl">Скачать JSON</button></div>`;
  }); };
};
ACTIONS.dl = () => download('blackdemon-profile.json', $('#cfgTxt').value);
ACTIONS.profSaveNew = async () => { await api('POST', 'profiles', {name: $('#pname').value, config: JSON.parse($('#cfgTxt').value)}); toast('Профиль сохранён'); VIEWS.profiles(); };
ACTIONS.profDel = async d => { if (!confirm('Удалить профиль?')) return; await api('DELETE', 'profiles/' + d.id); VIEWS.profiles(); };
ACTIONS.profEdit = async d => {
  const p = await api('GET', 'profiles/' + d.id);
  modal(`<h2>Профиль</h2><label>Название<input id="pen" value="${esc(p.name)}"></label>
   <textarea id="pv" style="min-height:50vh">${esc(JSON.stringify(p.config, null, 2))}</textarea>
   <div class="row" style="margin-top:10px"><button class="btn primary" data-a="profSave" data-id="${p.id}">Сохранить и применить</button></div>`);
};
ACTIONS.profSave = async d => {
  const cfg = JSON.parse($('#pv').value);
  if (!confirm('Сохранить? Если изменились инбаунды — Xray на нодах перезапустится, клиентам может понадобиться обновить подписку.')) return;
  await api('PUT', 'profiles/' + d.id, {name: $('#pen').value, config: cfg}); toast('Сохранено, применяется на нодах'); closeModal(); VIEWS.profiles();
};

/* ---------------- роутер / мобильная сеть ---------------- */
VIEWS.clients = async () => {
  const t = await api('GET', 'templates'); const o = t.clientDefaults;
  $('#view').innerHTML = `<div class="grid g2"><form class="card" id="cf"><h2>Конфиг для клиента</h2>
    <label>Клиент<input name="user" required placeholder="username / Telegram ID / UUID"></label>
    <label>Тип<select name="mode"><option value="router">Роутер (tproxy, вся сеть)</option><option value="mobile">Мобильная сеть (Xray JSON)</option></select></label>
    <label class="chk"><input type="checkbox" name="ru_direct" ${o.ru_direct ? 'checked' : ''}> РФ-сервисы напрямую</label>
    <label class="chk"><input type="checkbox" name="block_ads" ${o.block_ads ? 'checked' : ''}> Резать рекламу</label>
    <label class="chk"><input type="checkbox" name="block_quic" ${o.block_quic ? 'checked' : ''}> Без QUIC к зарубежным сайтам</label>
    <button class="btn primary">Собрать</button></form>
    <div class="card" id="cres"><h2>Как это работает</h2><ul class="mut">
      <li>Каждая нода × транспорт — отдельный выход, балансировщик <b>leastPing</b> сам выбирает лучший живой.</li>
      <li>Мобильный профиль первым пробует XHTTP — он устойчив к «заморозке» TCP на мобильных сетях.</li>
      <li>DNS: зарубежные через DoH в туннеле, российские — Яндекс DoH напрямую.</li>
      <li>Авто-ссылка <b>/router</b> или <b>/json</b> всегда отдаёт свежий конфиг с актуальными нодами.</li></ul></div></div>`;
  $('#cf').onsubmit = e => { e.preventDefault(); run(async () => {
    const f = form(e.target);
    const r = await api('POST', 'clients/build', {user: f.user, mode: f.mode,
      opts: {ru_direct: !!f.ru_direct, block_ads: !!f.block_ads, block_quic: !!f.block_quic}});
    window._client = r;
    $('#cres').innerHTML = `<h2>${esc(r.user.username)} · ${f.mode === 'router' ? 'роутер' : 'мобильный'}</h2>
     <div class="row"><button class="btn primary" data-a="cdl" data-m="${f.mode}">Скачать config.json</button>
     <button class="btn" data-a="cp" data-t="${esc(r.autoLink)}">Авто-ссылка ${f.mode === 'router' ? '/router' : '/json'}</button>
     <button class="btn" data-a="cp" data-t="${esc(r.subUrl)}">Подписка</button></div>
     <p class="mut" style="font-size:12px;margin-top:8px">${f.mode === 'router' ? 'Роутер BlackDemon: вставь ссылку подписки в мастере настройки — он сам соберёт такой конфиг. Для других роутеров на Xray — авто-ссылка /router.' : 'Приложение BlackDemon: ссылка подписки. Xray-клиенты (v2rayNG и др.) — авто-ссылка /json или ссылки ниже.'}</p>
     <p class="mut" style="margin-top:12px">Ссылки vless://</p><textarea style="min-height:120px">${esc(r.links.join('\n'))}</textarea><div id="cq"></div>`;
    qr($('#cq'), r.autoLink);
  }); };
};
ACTIONS.cdl = d => download(`blackdemon-${d.m}-${window._client.user.username}.json`, window._client.config);

/* ---------------- настройки ---------------- */
VIEWS.settings = async () => {
  const s = await api('GET', 'settings'); const o = s.client_opts, sv = s.service, nd = s.node_defaults, own = can('owner');
  const chk = (n, v, t) => `<label class="chk"><input type="checkbox" name="${n}" ${v ? 'checked' : ''}> ${t}</label>`;
  $('#view').innerHTML = `<div class="split">
   <form class="card" id="sfSvc"><h2>Сервис</h2>
    <div class="row"><label style="flex:1">Пробный период, дней<input name="trial_days" type="number" min="0" max="60" value="${sv.trial_days}"></label>
    <label style="flex:1">Устройств на подписку<input name="device_limit" type="number" min="0" max="50" value="${sv.device_limit}"></label></div>
    <div class="row"><label style="flex:1">Синхронизация нод, с<input name="sync_interval" type="number" min="5" max="600" value="${sv.sync_interval}"></label>
    <label style="flex:1">Обновление подписки в приложениях, ч<input name="sub_update_hours" type="number" min="1" max="24" value="${sv.sub_update_hours}"></label></div>
    ${chk('alerts_enabled', s.alerts_enabled, 'Алерты админам в Telegram (ноды, установка, перебор паролей)')}
    ${chk('reminders_enabled', s.reminders_enabled, 'Напоминания клиентам: за 3 дня, за сутки, истекла, кончился трафик')}
    <div class="row"><button class="btn primary">Сохранить</button><button class="btn" data-a="testAlert">Тест алерта</button></div>
    <p class="mut" style="font-size:12px">Применяется сразу — бот, кабинет и приложение подхватывают без перезапуска.</p></form>
   <form class="card" id="sfNode"><h2>Новые ноды — по умолчанию</h2>
    <div class="row"><label style="flex:1">Порт агента<input name="agent_port" type="number" value="${nd.agent_port}"></label>
    <label style="flex:1">SSH порт<input name="ssh_port" type="number" value="${nd.ssh_port}"></label>
    <label style="flex:1">SSH user<input name="ssh_user" value="${esc(nd.ssh_user)}"></label></div>
    <label>Открывать порты (пусто — порты профиля)<input name="open_ports" value="${esc(nd.open_ports || '')}" placeholder="443,8443,2053"></label>
    ${chk('disable_password', nd.disable_password, 'SSH только по ключу')}${chk('icmp_off', nd.icmp_off, 'Не отвечать на ping')}
    <h2 style="margin-top:14px">Конфиги /json и /router</h2>
    ${chk('ru_direct', o.ru_direct, 'РФ-сервисы напрямую')}${chk('block_ads', o.block_ads, 'Резать рекламу')}${chk('block_quic', o.block_quic, 'Без QUIC к зарубежным сайтам')}
    <button class="btn primary">Сохранить</button></form></div>
   <div class="card" style="margin-top:12px"><div class="row"><h2 style="margin:0">Ранги (тарифы)</h2><span class="sp"></span>${own ? '<button class="btn sm" data-a="planAdd">+ Ранг</button>' : ''}</div>
    <div class="tbl"><table id="plansT"><tr><th>Код</th><th>Название</th><th>Дней</th><th>⭐</th><th>₽</th><th></th></tr>
    ${s.plans.map(planRow).join('')}</table></div>
    ${own ? '<button class="btn primary" data-a="plansSave">Сохранить ранги</button>' : '<p class="mut">Менять ранги может владелец.</p>'}
    <p class="mut" style="font-size:12px">Бот, Mini App, кабинет и приложение покажут новые цены сразу. Файл: ${esc(s.plansFile)}</p></div>
   <div class="split" style="margin-top:12px"><div class="card"><h2>Домены</h2><table>
    ${Object.entries({panel: 'Панель', site: 'Сайт и кабинет', api: 'API', sub: 'Подписки', app: 'Обновления приложения', router: 'Обновления роутеров'}).map(([k, t]) => `<tr><td class="mut">${t}</td><td class="mono">${esc(s.domains[k])}</td></tr>`).join('')}</table>
    <p class="mut" style="font-size:12px">Меняются в .env (PANEL_URL, SITE_URL, API_URL, SUB_URL, APP_URL, ROUTER_URL) и Caddyfile.</p></div>
   <div class="card"><h2>Окружение (.env)</h2><table>
    ${Object.entries(s.env).map(([k, v]) => `<tr><td class="mut">${esc(k)}</td><td class="mono">${esc(Array.isArray(v) ? v.join(', ') || '—' : typeof v === 'boolean' ? (v ? '✔' : '✖ не настроено') : v || '—')}</td></tr>`).join('')}</table></div></div>`;
  $('#sfSvc').onsubmit = e => { e.preventDefault(); run(async () => { const f = form(e.target);
    await api('POST', 'settings', {service: {trial_days: +f.trial_days, device_limit: +f.device_limit, sync_interval: +f.sync_interval, sub_update_hours: +f.sub_update_hours},
      alerts_enabled: !!f.alerts_enabled, reminders_enabled: !!f.reminders_enabled}); toast('Сохранено'); }); };
  $('#sfNode').onsubmit = e => { e.preventDefault(); run(async () => { const f = form(e.target);
    await api('POST', 'settings', {node_defaults: {agent_port: +f.agent_port, ssh_port: +f.ssh_port, ssh_user: f.ssh_user, open_ports: f.open_ports,
      disable_password: !!f.disable_password, icmp_off: !!f.icmp_off}, client_opts: {ru_direct: !!f.ru_direct, block_ads: !!f.block_ads, block_quic: !!f.block_quic}});
    toast('Сохранено'); }); };
};
const planRow = p => `<tr><td><input data-k="code" value="${esc(p.code)}" style="min-width:70px"></td><td><input data-k="title" value="${esc(p.title)}" style="min-width:140px"></td>
  <td><input data-k="days" type="number" value="${p.days}" style="width:70px"></td><td><input data-k="stars" type="number" value="${p.stars}" style="width:80px"></td>
  <td><input data-k="rub" type="number" value="${p.rub || 0}" style="width:80px"></td><td><button class="btn sm ghost" data-a="planDel">×</button></td></tr>`;
ACTIONS.planAdd = () => $('#plansT').insertAdjacentHTML('beforeend', planRow({code: '', title: '', days: 30, stars: 100, rub: 0}));
ACTIONS.planDel = (_d, el) => el.closest('tr').remove();
ACTIONS.plansSave = async () => {
  const plans = [...document.querySelectorAll('#plansT tr')].slice(1).map(tr => Object.fromEntries([...tr.querySelectorAll('input')].map(i => [i.dataset.k, i.type === 'number' ? +i.value : i.value.trim()])));
  await api('POST', 'settings/plans', {plans}); toast('Ранги сохранены');
};

/* ---------------- сервер VDS ---------------- */
VIEWS.vds = async () => {
  const d = await api('GET', 'vds'); const y = d.system || {}, srv = d.server || {}, own = can('owner');
  const pct = (a, b) => b ? Math.round(a / b * 100) : 0;
  $('#view').innerHTML = `<div class="grid g4">
    ${stat('Нагрузка', y.load ? y.load[0].toFixed(2) : '—', `${y.cpus || '?'} CPU`)}
    ${stat('Память', y.memTotal ? pct(y.memTotal - y.memAvailable, y.memTotal) + '%' : '—', `из ${bytes(y.memTotal)}`)}
    ${stat('Диск свободно', bytes(y.diskFree), `из ${bytes(y.diskTotal)}`)}
    ${stat('Данные сервиса', bytes(y.dataBytes), `база ${bytes(y.dbBytes)} · аптайм ${y.uptime ? Math.floor(y.uptime / 86400) + ' дн.' : '—'}`)}</div>
  <div class="split" style="margin-top:12px">
  <div class="card"><div class="row"><h2 style="margin:0">Версия сервиса</h2><span class="sp"></span>
    ${srv.result ? (srv.result === 'ok' ? '<span class="pill ok">работает</span>' : '<span class="pill bad">ошибка</span>') : '<span class="pill warn">автообновление не запущено</span>'}</div>
    <div class="kv" style="margin-top:8px"><span>Коммит</span><span class="mono">${esc(srv.commit || '—')} · ${esc(srv.message || '')}</span>
      <span>Ветка</span><span>${esc(srv.branch || '—')} · <span class="mono">${esc(srv.remote || '—')}</span></span>
      <span>Последнее</span><span>${esc(srv.note || '—')} · ${dt(srv.at)}</span></div>
    ${own ? `<div class="row" style="margin-top:10px"><button class="btn sm primary" data-a="vdsAct" data-x="now">Проверить и обновить</button>
      ${srv.previous ? `<button class="btn sm danger" data-a="vdsAct" data-x="rollback" data-t="${esc(srv.previous)}">Откатить на ${esc(srv.previous.slice(0, 7))}</button>` : ''}</div>` : ''}
    <table style="margin-top:8px">${(srv.history || []).map(h => `<tr><td class="mono">${esc(h.commit)}</td><td class="mut" style="font-size:12px">${esc((h.date || '').slice(0, 16))}</td>
      <td style="font-size:13px">${esc(h.message)}</td><td>${own && h.commit !== srv.commit ? `<button class="btn sm ghost" data-a="vdsAct" data-x="rollback" data-t="${esc(h.commit)}">сюда</button>` : ''}</td></tr>`).join('')}</table>
    <p class="mut" style="font-size:12px">Новая версия: <span class="mono">git push vds platform</span> со своего компьютера — сервер обновится сам за ~10 секунд.</p></div>
  <div class="card"><h2>Службы</h2><table>${(srv.services || []).map(c => `<tr><td><b>${esc(c.name)}</b></td><td>${c.state === 'running' ? '<span class="pill ok">работает</span>' : `<span class="pill bad">${esc(c.state)}</span>`}</td>
      <td class="mut" style="font-size:12px">${esc(c.status)}</td><td>${own && ['web', 'bot', 'mtproxy', 'caddy'].includes(c.name) ? `<button class="btn sm" data-a="vdsAct" data-x="restart" data-t="${esc(c.name)}">⟳</button>` : ''}</td></tr>`).join('') || '<tr><td class="mut">нет данных — запусти контейнер updater</td></tr>'}</table>
    <p class="mut" style="font-size:12px">web — сайт, кабинет, API, подписки и панель; bot — Telegram-бот; mtproxy — прокси для Telegram; caddy — HTTPS.</p>
    ${own ? '<button class="btn sm" data-a="vdsAct" data-x="prune">Очистить старые образы Docker</button>' : ''}</div></div>
  <div class="card" style="margin-top:12px"><div class="row"><h2 style="margin:0">Резервные копии</h2><span class="sp"></span>
    ${own ? `<label class="chk" style="margin:0"><input type="checkbox" id="autoBk" ${d.auto_backup ? 'checked' : ''}> каждый день в 04:00</label><button class="btn sm primary" data-a="bkNew">Сделать сейчас</button>` : ''}</div>
    <table style="margin-top:8px">${d.backups.map(b => `<tr><td class="mono">${esc(b.name)}</td><td>${bytes(b.size)}</td><td class="mut">${dt(b.at)}</td>
      <td>${own ? `<a class="btn sm" href="api/vds/backup/${encodeURIComponent(b.name)}">Скачать</a> <button class="btn sm ghost" data-a="bkDel" data-n="${esc(b.name)}">×</button>` : ''}</td></tr>`).join('') || '<tr><td class="mut">копий пока нет</td></tr>'}</table>
    <p class="mut" style="font-size:12px">В копии: база (клиенты, ноды, оплаты, кабинеты), ключи панели (CA и SSH для нод), ранги, прокси. Храни её вне VDS — с ней сервис переезжает на новый сервер за 10 минут (INSTALL.md → «Восстановление»).</p></div>`;
  const ab = $('#autoBk'); if (ab) ab.onchange = () => run(() => api('POST', 'vds/auto-backup', {enabled: ab.checked}));
};
ACTIONS.vdsAct = async d => {
  const q = {rollback: `Откатить сервис на ${(d.t || '').slice(0, 7)}?`, restart: `Перезапустить ${d.t}?`, prune: 'Удалить старые образы Docker?'}[d.x];
  if (q && !confirm(q)) return;
  await api('POST', 'vds/action', {action: d.x, target: d.t || ''}); toast('Команда отправлена — выполнится в течение 10 секунд');
  setTimeout(() => VIEWS.vds().catch(() => {}), 12000);
};
ACTIONS.bkNew = async () => { const r = await api('POST', 'vds/backup'); toast('Готово: ' + r.name); VIEWS.vds(); };
ACTIONS.bkDel = async d => { if (!confirm('Удалить копию?')) return; await api('DELETE', 'vds/backup/' + encodeURIComponent(d.n)); VIEWS.vds(); };
ACTIONS.testAlert = async () => { const r = await api('POST', 'settings/test-alert'); toast(r.ok ? 'Отправлено' : 'Не отправилось — проверь BOT_TOKEN и ADMIN_IDS', !r.ok); };
ACTIONS.syncNow = async () => { await api('POST', 'sync'); toast('Конфиги отправлены на ноды'); };

/* ---------------- оплаты ---------------- */
VIEWS.payments = async () => {
  const d = await api('GET', 'payments');
  const m = x => `${x.rub} ₽ · ${x.stars} ⭐ · ${x.count} опл.`;
  $('#view').innerHTML = `<div class="grid g4">${stat('24 часа', d.d1.rub + ' ₽', d.d1.stars + ' ⭐')}${stat('7 дней', d.d7.rub + ' ₽', d.d7.stars + ' ⭐')}
    ${stat('30 дней', d.d30.rub + ' ₽', d.d30.stars + ' ⭐')}${stat('На балансах клиентов', d.balances + ' ₽')}</div>
   <div class="split" style="margin-top:12px"><div class="card tbl"><h2>Ранги</h2><table><tr><th>Код</th><th>Название</th><th>Дней</th><th>₽</th><th>⭐</th></tr>
    ${d.plans.map(p => `<tr><td class="mono">${esc(p.code)}</td><td>${esc(p.title)}</td><td>${p.days}</td><td>${p.rub || '—'}</td><td>${p.stars}</td></tr>`).join('')}</table>
    <p class="mut" style="font-size:12px">Тарифы — в data/plans.json на сервере (после правки: docker compose restart web bot).</p></div>
   <div class="card"><h2>За 30 дней по способам</h2><table>${d.d30.by.map(r => `<tr><td>${esc(r.method)}</td><td>${esc(r.kind)}</td><td>${r.c}</td><td>${r.s} ${r.currency === 'XTR' ? '⭐' : '₽'}</td></tr>`).join('') || '<tr><td class="mut">нет оплат</td></tr>'}</table></div></div>
   <h2 style="margin-top:20px">Последние оплаты</h2>
   <div class="card tbl"><table><tr><th>Когда</th><th>Клиент</th><th>Что</th><th>Сумма</th><th class="hide-m">Способ</th></tr>
   ${d.items.map(p => `<tr><td class="mut">${dt(p.created_at)}</td><td><a href="#" data-a="user" data-id="${p.panel_id}">${esc(p.username || p.login || p.panel_id)}</a></td>
     <td>${p.kind === 'plan' ? esc(p.plan) : 'пополнение'}</td><td>${p.amount} ${p.currency === 'XTR' ? '⭐' : '₽'}</td><td class="hide-m mut">${esc(p.method)}</td></tr>`).join('') || '<tr><td class="mut">пусто</td></tr>'}</table></div>`;
};

/* ---------------- релизы: свой сервис обновлений (без GitHub) ---------------- */
async function upload(path, fd) {
  const r = await fetch('api/' + path, {method: 'POST', credentials: 'same-origin', headers: {'X-BD-CSRF': '1'}, body: fd});
  const d = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(typeof d.detail === 'string' ? d.detail : 'Ошибка ' + r.status);
  return d;
}
const chPill = (v, st) => v == st.stable ? '<span class="pill ok">у всех</span>' : v == st.beta ? '<span class="pill warn">бета</span>' : '';
VIEWS.releases = async () => {
  const d = await api('GET', 'updates');
  const srv = d.server || {}, A = d.app, R = d.router, X = d.xray;
  const own = can('owner'), adm = can('admin');
  $('#view').innerHTML = `
  <p class="mut" style="margin:0 0 12px">Сервис обновлений на этом VDS: приложение — <b>${esc(d.urls.app)}</b>, прошивка — <b>${esc(d.urls.router)}</b>. Версия самого сервера — в разделе «Сервер VDS».</p>
  <div class="split">
  <div class="card"><h2>📱 Приложение</h2>
    <div class="kv"><span>У всех</span><span><b>${esc((A.versions.find(v => v.versionCode == A.stable) || {}).versionName || '—')}</b></span>
      <span>Бета</span><span>${esc((A.versions.find(v => v.versionCode == A.beta) || {}).versionName || '—')} · <a href="#" data-a="cp" data-t="${esc(d.urls.app)}/downloads/blackdemon-beta.apk">ссылка для теста</a></span></div>
    <table style="margin-top:8px">${A.versions.map(v => `<tr><td><b>${esc(v.versionName)}</b> <span class="mut">(${v.versionCode})</span> ${chPill(v.versionCode, A)}
      <div class="mut" style="font-size:11px">${dt(v.created_at)} · ${bytes(v.size)} · ${esc(v.changelog || '')}</div></td>
      <td>${adm && v.versionCode != A.stable ? `<button class="btn sm ${v.versionCode > A.stable ? 'primary' : 'danger'}" data-a="promote" data-k="app" data-v="${v.versionCode}">${v.versionCode > (A.stable || 0) ? 'Выпустить всем' : 'Откатить сюда'}</button>` : ''}</td></tr>`).join('') || '<tr><td class="mut">ещё нет версий</td></tr>'}</table>
    ${adm ? `<form id="upApp" style="margin-top:12px"><h3>Загрузить APK</h3>
      <label>Файл APK<input type="file" name="file" accept=".apk" required></label>
      <div class="row"><label style="flex:1">Версия<input name="version_name" placeholder="0.7.120b" required></label>
      <label style="flex:1">versionCode<input name="version_code" type="number" min="1" required></label></div>
      <label>Что нового<input name="changelog"></label>
      <div class="row"><label style="flex:1">Канал<select name="channel"><option value="beta">бета (сначала себе)</option><option value="stable">сразу всем</option></select></label>
      <label class="chk" style="flex:1"><input type="checkbox" name="mandatory" value="true"> обязательное</label></div>
      <button class="btn primary">Опубликовать</button><p class="mut" id="upAppSt" style="font-size:12px"></p></form>` : ''}</div>

  <div class="card"><h2>🛜 Прошивка роутера</h2>
    <div class="kv"><span>У всех</span><span><b>${esc(R.stable || '—')}</b></span><span>Бета</span><span>${esc(R.beta || '—')} · <span class="mono" style="font-size:11px">${esc(d.urls.router)}/beta.json</span></span></div>
    <table style="margin-top:8px">${R.builds.map(b => `<tr><td><b>сборка ${b.build}</b> ${chPill(b.build, R)}
      <div class="mut" style="font-size:11px">OpenWrt ${esc(b.openwrt || '—')} · Xray ${esc(b.xray || '—')} · ${Object.keys(b.variants || {}).join(', ')} · ${dt(b.created_at)}</div></td>
      <td>${adm && b.build != R.stable ? `<button class="btn sm ${b.build > (R.stable || 0) ? 'primary' : 'danger'}" data-a="promote" data-k="router" data-v="${b.build}">${b.build > (R.stable || 0) ? 'Выпустить всем' : 'Откатить сюда'}</button>` : ''}</td></tr>`).join('') || '<tr><td class="mut">ещё нет сборок</td></tr>'}</table>
    <h3 style="margin-top:10px">Сборки на роутерах клиентов</h3><table>${d.routerBuilds.map(([v, n]) => `<tr><td>сборка ${esc(v)}</td><td>${n} шт.</td><td>${String(v) === String(R.stable) ? '<span class="pill ok">свежая</span>' : '<span class="pill warn">ждёт</span>'}</td></tr>`).join('') || '<tr><td class="mut">нет данных</td></tr>'}</table>
    ${adm ? `<form id="upFw" style="margin-top:12px"><h3>Загрузить прошивку</h3>
      <label>router.json из сборки<input type="file" name="manifest" accept=".json" required></label>
      <label>Образы (все варианты из router.json)<input type="file" name="files" multiple required></label>
      <label>Канал<select name="channel"><option value="beta">бета (сначала свой роутер)</option><option value="stable">сразу всем</option></select></label>
      <button class="btn primary">Опубликовать</button><p class="mut" id="upFwSt" style="font-size:12px"></p></form>` : ''}</div></div>

  <div class="split" style="margin-top:12px">
  <div class="card"><h2>⚙ Ядро Xray для нод</h2>
    <p class="mut" style="font-size:12px">Ноды и сборка прошивки получают Xray только с этого VDS. Текущая: <b>${esc(X.current || 'нет')}</b></p>
    <table>${X.versions.map(v => `<tr><td><b>${esc(v.version)}</b> ${v.version === X.current ? '<span class="pill ok">текущая</span>' : ''}<div class="mut" style="font-size:11px">${v.arches.join(', ')}</div></td>
      <td>${adm && v.version !== X.current ? `<button class="btn sm" data-a="xrayCur" data-v="${esc(v.version)}">Сделать текущей</button>` : ''}</td></tr>`).join('') || '<tr><td class="mut">пусто — скачай или загрузи</td></tr>'}</table>
    ${adm ? `<div class="row" style="margin-top:10px"><input id="xv" value="latest" style="flex:1"><button class="btn sm" data-a="xrayFetch">Скачать на VDS</button></div>
      <form id="upX" style="margin-top:10px"><div class="row"><input type="file" name="file" accept=".zip" required style="flex:2">
      <input name="version" placeholder="v26.11.9" required style="flex:1"><select name="arch" style="flex:1"><option value="64">x86_64</option><option value="arm64-v8a">arm64</option></select></div>
      <button class="btn sm" style="margin-top:6px">Загрузить архив</button></form>
      <p class="mut" style="font-size:12px">После смены версии: «Ноды» → «Обновить Xray + geo».</p>` : ''}</div>
  <div class="card"><h2>🔑 Публикация скриптом</h2>
    <p class="mut" style="font-size:13px">${d.publish.token ? 'Ключ RELEASE_TOKEN задан.' : '<span class="err">RELEASE_TOKEN не задан в .env — публикация только из панели.</span>'}</p>
    <div class="kv"><span>Адрес</span><span class="mono"><a href="#" data-a="cp" data-t="${esc(d.publish.url)}">${esc(d.publish.url)}</a></span></div>
    <pre class="log">Windows:  .\\scripts\\publish.ps1 -Apk app.apk -Name 0.7.120b -Code 120
Linux:    bash scripts/publish_app.sh app.apk 0.7.120b 120 "Что нового"
Роутер:   bash scripts/publish_router.sh out/
Сборка APK на VDS: BD_VERSION_CODE=120 BD_VERSION_NAME=0.7.120b \\
          bash scripts/build_apk_docker.sh BlackDemonkvn_bot
Переменные: BD_RELEASE_URL=${esc(d.publish.url)}
            BD_RELEASE_TOKEN=&lt;RELEASE_TOKEN из .env&gt;</pre>
    <h3>Android у клиентов (30 дней)</h3><table>${d.androidVersions.map(([v, n]) => `<tr><td>Android ${esc(v)}</td><td>${n}</td></tr>`).join('') || '<tr><td class="mut">нет данных</td></tr>'}</table></div></div>`;
  const fApp = $('#upApp'); if (fApp) fApp.onsubmit = e => { e.preventDefault(); run(async () => {
    $('#upAppSt').textContent = 'Загрузка…'; const fd = new FormData(e.target); if (!fd.get('mandatory')) fd.set('mandatory', 'false');
    const m = await upload('updates/app', fd); toast(`Опубликовано: ${m.versionName}`); VIEWS.releases(); }).finally(() => { const x = $('#upAppSt'); if (x) x.textContent = ''; }); };
  const fFw = $('#upFw'); if (fFw) fFw.onsubmit = e => { e.preventDefault(); run(async () => {
    $('#upFwSt').textContent = 'Загрузка…'; const m = await upload('updates/router', new FormData(e.target)); toast(`Прошивка ${m.build} опубликована`); VIEWS.releases(); }); };
  const fX = $('#upX'); if (fX) fX.onsubmit = e => { e.preventDefault(); run(async () => { await upload('updates/xray/upload', new FormData(e.target)); toast('Xray загружен'); VIEWS.releases(); }); };
};
ACTIONS.promote = async d => {
  if (!confirm(d.k === 'app' ? `Выпустить версию ${d.v} всем клиентам?` : `Выпустить прошивку ${d.v} на все роутеры? Они обновятся ночью сами.`)) return;
  await api('POST', 'updates/promote', {kind: d.k, version: +d.v}); toast('Готово'); VIEWS.releases();
};
ACTIONS.xrayCur = async d => { await api('POST', 'updates/xray/current', {version: d.v}); VIEWS.releases(); };
ACTIONS.xrayFetch = async () => { const r = await api('POST', 'updates/xray/fetch', {version: $('#xv').value.trim() || 'latest'}); watchJob(r.job, 'Xray на VDS', () => VIEWS.releases()); };
ACTIONS.srvUpd = async d => {
  if (d.x === 'rollback' && !confirm(`Откатить сервер на ${d.c.slice(0, 7)}? Пересборка займёт пару минут.`)) return;
  await api('POST', 'updates/server', {action: d.x, commit: d.c || ''}); toast('Запрос отправлен — автообновление выполнит его в течение 10 секунд');
};

/* ---------------- уведомления ---------------- */
VIEWS.notices = async () => {
  const d = await api('GET', 'notices');
  $('#view').innerHTML = `<div class="split"><form class="card" id="nf"><h2>Уведомление в приложение</h2>
     <label>Заголовок<input name="title" required maxlength="120"></label>
     <label>Текст<textarea name="body" style="min-height:90px;font:14px var(--f)"></textarea></label>
     <label>Тип<select name="level"><option value="info">инфо</option><option value="ok">хорошая новость</option><option value="warn">важно</option><option value="update">обновление</option></select></label>
     <button class="btn primary">Отправить</button>
     <p class="mut" style="font-size:12px">Появится во вкладке уведомлений приложения. Рассылка в Telegram — командой /broadcast в боте.</p></form>
   <form class="card" id="af2"><h2>Объявление в подписке</h2>
     <label>Текст (пусто — убрать)<textarea name="text" maxlength="500" style="min-height:90px;font:14px var(--f)">${esc(d.announce)}</textarea></label>
     <button class="btn primary">Сохранить</button>
     <p class="mut" style="font-size:12px">Показывается в приложении BlackDemon, на роутере и в Happ/Hiddify; бот публикует его в новостях сообщества.</p></form></div>
   <h2 style="margin-top:20px">Отправленные</h2><div class="card tbl"><table>${d.items.map(n => `<tr><td class="mut">${dt(n.created_at)}</td><td><b>${esc(n.title)}</b><div class="mut" style="font-size:12px">${esc(n.body)}</div></td><td>${esc(n.level)}</td></tr>`).join('') || '<tr><td class="mut">пусто</td></tr>'}</table></div>`;
  $('#nf').onsubmit = e => { e.preventDefault(); run(async () => { await api('POST', 'notices', form(e.target)); toast('Отправлено'); VIEWS.notices(); }); };
  $('#af2').onsubmit = e => { e.preventDefault(); run(async () => { await api('POST', 'announce', form(e.target)); toast('Сохранено'); }); };
};

/* ---------------- переезд с Remnawave ---------------- */
VIEWS.import = async () => {
  const st = await api('GET', 'import/state');
  $('#view').innerHTML = `${st.ready ? `<div class="card" style="margin-bottom:12px"><span class="pill ok">сервис работает</span> клиентов в панели: ${st.users}</div>`
    : `<div class="card" style="margin-bottom:12px;border-color:var(--warn)"><b>Сервис ждёт переезда.</b> Пока клиенты не перенесены, бот не заводит новых клиентов
      (иначе их номера совпадут с переносимыми). Новая установка без Remnawave — <a href="#" data-a="fresh">запустить с нуля</a>.</div>`}
  <div class="grid g2"><form class="card" id="imf"><h2>Перенос из Remnawave</h2>
    <label>Адрес Remnawave<input name="url" value="https://srv-data-sync.pro" required></label>
    <label>API-токен Remnawave<input name="token" type="password" required autocomplete="off"></label>
    <label>Доп. заголовки, если панель за защитой («X-Api-Key: …; Cookie: k=v»)<input name="extra"></label>
    <label class="chk"><input type="checkbox" name="users" checked> Клиенты (id, сроки, трафик, Telegram ID, ссылки, лимит устройств)</label>
    <label class="chk"><input type="checkbox" name="devices" checked> Устройства клиентов (HWID)</label>
    <label class="chk"><input type="checkbox" name="nodes" checked> Ноды</label>
    <button class="btn primary">Перенести</button></form>
   <div class="card"><h2>План переезда без простоя</h2><ol class="mut">
    <li>Перенести данные (кнопка слева). Профили — с теми же ключами Reality, клиенты — с теми же id, UUID и ссылками: баланс, логины кабинета, оплаты и прокси в боте остаются привязанными.</li>
    <li>Ноды → у каждой «Изменить»: проверь домен для клиентов и IP. Затем «Установить агент» — remnanode остановится, вместо него встанет Xray под управлением панели. Простой ноды — меньше минуты.</li>
    <li>Перевести DNS <b>sub.layersync.online</b> и <b>srv-data-sync.pro</b> на этот VDS (Caddy уже настроен). Ссылки клиентов остаются прежними.</li>
    <li>Бот, кабинет, Mini App и приложение уже работают с панелью — настраивать их не нужно.</li>
    <li>Проверить пару клиентов и выключить Remnawave.</li></ol></div></div>`;
  $('#imf').onsubmit = e => { e.preventDefault(); run(async () => {
    const f = form(e.target);
    if (!confirm('Запустить перенос? Существующие записи с теми же UUID будут обновлены.')) return;
    const r = await api('POST', 'import/remnawave', {url: f.url, token: f.token, extra: f.extra, users: !!f.users, nodes: !!f.nodes, devices: !!f.devices});
    e.target.token.value = '';
    watchJob(r.job, 'Перенос из Remnawave');
  }); };
};

ACTIONS.fresh = async () => {
  if (!confirm('Запустить сервис без переезда? Делай это только на новой установке, где нет клиентов в Remnawave.')) return;
  await api('POST', 'import/start-fresh'); toast('Сервис запущен'); VIEWS.import();
};

/* ---------------- админы ---------------- */
VIEWS.admins = async () => {
  const list = await api('GET', 'admins');
  $('#view').innerHTML = `<div class="grid g2"><div class="card tbl"><table><tr><th>Логин</th><th>Роль</th><th>2FA</th><th class="hide-m">Вход</th><th></th></tr>
   ${list.map(a => `<tr><td>${esc(a.username)}</td><td>${esc(a.role)}</td><td>${a.totp_enabled ? '<span class="pill ok">вкл</span>' : '<span class="pill warn">нет</span>'}</td>
   <td class="hide-m mut">${dt(a.last_login)}</td><td class="row"><button class="btn sm" data-a="kick" data-id="${a.id}">Выкинуть</button>
   ${a.username !== ME.username ? `<button class="btn sm danger" data-a="delAdm" data-id="${a.id}">Удалить</button>` : ''}</td></tr>`).join('')}</table></div>
   <form class="card" id="af"><h2>Новый админ</h2><label>Логин<input name="username" required pattern="[A-Za-z0-9_.\\-]{3,32}"></label>
   <label>Пароль (10+ символов, буквы и цифры)<input name="password" type="password" required minlength="10" autocomplete="new-password"></label>
   <label>Роль<select name="role"><option value="support">support — клиенты: смотреть, создавать, продлевать</option><option value="admin" selected>admin — всё, кроме админов и переезда</option><option value="owner">owner — полный доступ</option></select></label>
   <button class="btn primary">Добавить</button></form></div>`;
  $('#af').onsubmit = e => { e.preventDefault(); run(async () => { await api('POST', 'admins', form(e.target)); toast('Добавлен'); VIEWS.admins(); }); };
};
ACTIONS.kick = async d => { await api('POST', `admins/${d.id}/kick`); toast('Сессии сброшены'); };
ACTIONS.delAdm = async d => { if (!confirm('Удалить админа?')) return; await api('DELETE', 'admins/' + d.id); VIEWS.admins(); };

/* ---------------- журнал ---------------- */
VIEWS.audit = async () => {
  const rows = await api('GET', 'audit');
  $('#view').innerHTML = `<div class="card tbl"><table><tr><th>Когда</th><th>Кто</th><th>Действие</th><th class="hide-m">Объект</th><th class="hide-m">IP</th></tr>
   ${rows.map(r => `<tr><td class="mut">${dt(r.ts)}</td><td>${esc(r.admin)}</td><td>${r.action === 'login_fail' ? '<span class="pill bad">login_fail</span>' : esc(r.action)}</td>
   <td class="hide-m mono">${esc(r.target)}</td><td class="hide-m mono">${esc(r.ip)}</td></tr>`).join('')}</table></div>`;
};

/* ---------------- аккаунт ---------------- */
VIEWS.account = async () => {
  const ses = await api('GET', 'sessions');
  $('#view').innerHTML = `<div class="grid g2"><form class="card" id="pf"><h2>Смена пароля</h2>
    <label>Текущий<input name="old" type="password" required autocomplete="current-password"></label>
    <label>Новый<input name="new" type="password" required minlength="10" autocomplete="new-password"></label>
    <button class="btn primary">Сменить</button></form>
   <div class="card" id="tfa"><h2>Двухфакторная защита</h2>
    ${ME.totp ? `<p><span class="pill ok">включена</span></p><form id="tfOff" class="row"><input name="code" placeholder="код" inputmode="numeric" maxlength="6" style="flex:1"><button class="btn danger">Отключить</button></form>`
      : `<p class="mut">Включи 2FA — это главная защита админки.</p><button class="btn primary" data-a="tfaSetup">Включить 2FA</button>`}</div>
   <div class="card tbl"><h2>Мои сессии</h2><table>${ses.map(s => `<tr><td class="mono">${esc(s.ip)}</td><td class="mut" style="font-size:11px">${esc(s.ua.slice(0, 60))}</td><td class="mut">${dt(s.created_at)}</td></tr>`).join('')}</table></div></div>`;
  $('#pf').onsubmit = e => { e.preventDefault(); run(async () => { await api('POST', 'me/password', form(e.target)); e.target.reset(); toast('Пароль изменён'); }); };
  const off = $('#tfOff'); if (off) off.onsubmit = e => { e.preventDefault(); run(async () => { await api('POST', 'me/2fa/disable', {code: e.target.code.value}); ME.totp = false; VIEWS.account(); }); };
};
ACTIONS.tfaSetup = async () => {
  const s = await api('GET', 'me/2fa/setup');
  $('#tfa').innerHTML = `<h2>Двухфакторная защита</h2><p class="mut">Отсканируй QR в Google Authenticator / Aegis или нажми ссылку на телефоне.</p>
   <div id="tqr"></div><p><a href="${esc(s.uri)}">Открыть в приложении</a></p><p class="mono">${esc(s.secret)}</p>
   <form id="tfOn" class="row"><input name="code" placeholder="6 цифр" inputmode="numeric" maxlength="6" style="flex:1"><button class="btn primary">Подтвердить</button></form>`;
  qr($('#tqr'), s.uri, 180);
  $('#tfOn').onsubmit = e => { e.preventDefault(); run(async () => { await api('POST', 'me/2fa/enable', {secret: s.secret, code: e.target.code.value}); ME.totp = true; toast('2FA включена'); VIEWS.account(); }); };
};

boot();
