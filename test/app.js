const connect = document.getElementById('connect');
const cta = document.getElementById('cta');
const badge = document.getElementById('badge');
const title = document.getElementById('stateTitle');
const sub = document.getElementById('stateSub');
const speed = document.getElementById('speed');
const ping = document.getElementById('ping');
const server = document.getElementById('server');

let on = false;

function render() {
  connect.classList.toggle('on', on);
  connect.classList.toggle('off', !on);
  cta.classList.toggle('on', on);
  badge.classList.toggle('on', on);

  badge.textContent = on ? 'Защищено' : 'Не защищено';
  title.textContent = on ? 'Подключено' : 'Не защищено';
  sub.textContent = on ? 'Amsterdam • NL-03' : 'Нажмите, чтобы подключиться';
  speed.textContent = on ? '940' : '—';
  ping.textContent = on ? '8' : '—';
  server.textContent = on ? 'Амстердам, Нидерланды' : 'Автовыбор';
  cta.textContent = on ? 'ОТКЛЮЧИТЬ' : 'ПОДКЛЮЧИТЬСЯ';
}

function toggle() {
  on = !on;
  render();
  if (navigator.vibrate) navigator.vibrate(12);
}

connect.addEventListener('click', toggle);
cta.addEventListener('click', toggle);
render();
