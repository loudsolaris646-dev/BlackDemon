"""Маскировка ноды под собственный сайт (self-steal Reality).

Без маскировки посторонний (сканер, ТСПУ, «активный зонд»), открывший ноду, видит чужой сайт-донор
(dl.google.com и т.п.): домен не совпадает с IP — это заметно. С маскировкой на ноде работает НАСТОЯЩИЙ сайт
её домена (s1.layersync.online) с сертификатом Let's Encrypt:
  • всё, что не является клиентом VPN, Reality передаёт этому сайту (127.0.0.1:CAMO_PORT, nginx);
  • SNI клиентов = домен ноды, сертификат = домен ноды, IP = IP ноды — всё сходится;
  • http://домен и https://домен в браузере показывают обычный сайт.
У каждой ноды свой сайт: шаблон + уникальные цвета, тексты и детали (одинаковые сайты на разных IP — тоже примета).
"""
import copy
import hashlib
import html
import random
import time

CAMO_PORT = 9443            # nginx с TLS только на 127.0.0.1 — снаружи недоступен, туда ведёт Reality
COMPAT_DAYS = 3             # первые дни нода принимает и старый SNI — клиенты успевают обновить подписку
WEBROOT = "/var/www/bd-site"

TEMPLATES = {
    "cloud": "Облачная синхронизация файлов (подходит к домену layersync)",
    "status": "Статус-страница узла CDN / хостинга",
    "studio": "Сайт студии разработки",
    "custom": "Свой HTML",
}


def is_domain(addr: str) -> bool:
    import ipaddress
    addr = (addr or "").strip()
    try:
        ipaddress.ip_address(addr)
        return False
    except ValueError:
        return "." in addr and all(p and len(p) < 64 for p in addr.split("."))


def _rng(node: dict) -> random.Random:
    return random.Random(int(hashlib.sha256(f"{node.get('uuid')}:{node.get('address')}".encode()).hexdigest()[:12], 16))


def _brand(domain: str) -> str:
    base = domain.split(".")[-2] if domain.count(".") >= 1 else domain
    return base[:1].upper() + base[1:]


def site_files(node: dict, template: str, custom_html: str = "") -> dict[str, bytes]:
    """Файлы сайта ноды: index.html, 404.html, robots.txt, favicon.svg."""
    domain = node["address"]
    r = _rng(node)
    hue = r.randint(0, 359)
    accent = f"hsl({hue} 70% 45%)"
    brand = html.escape(_brand(domain))
    year = time.gmtime().tm_year
    region = html.escape(node.get("name") or "")
    if template == "custom" and custom_html.strip():
        index = custom_html
    elif template == "status":
        uptime = f"{r.uniform(99.90, 99.999):.3f}"
        rows = "".join(f"<tr><td>{n}</td><td class=ok>Operational</td></tr>" for n in
                       r.sample(["Edge cache", "Origin shield", "DNS", "Object storage", "TLS termination",
                                 "Image optimizer", "Purge API", "Log delivery"], 5))
        index = f"""<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{brand} edge · {html.escape(domain)}</title><link rel="icon" href="/favicon.svg"><style>
body{{font:15px/1.5 system-ui,sans-serif;margin:0;background:#f6f7f9;color:#1b1f24}}main{{max-width:760px;margin:48px auto;padding:0 20px}}
h1{{font-size:22px}}.b{{display:inline-block;padding:4px 10px;border-radius:99px;background:{accent};color:#fff;font-size:13px}}
table{{width:100%;border-collapse:collapse;background:#fff;border-radius:10px;overflow:hidden;margin-top:18px}}td{{padding:12px 16px;border-bottom:1px solid #eee}}
.ok{{color:#1a7f37;text-align:right}}footer{{color:#777;font-size:13px;margin-top:28px}}</style></head><body><main>
<span class="b">All systems operational</span><h1>{brand} edge node {html.escape(domain)}</h1>
<p>Uptime (90 days): <b>{uptime}%</b></p><table>{rows}</table>
<footer>© {year} {brand} · Network status page</footer></main></body></html>"""
    elif template == "studio":
        services = r.sample(["Веб-разработка", "Мобильные приложения", "UX/UI дизайн", "DevOps и облака",
                             "Интеграции и API", "Поддержка сайтов"], 3)
        cards = "".join(f"<div class=c><h3>{s}</h3><p>Проекты под ключ: от идеи до запуска и сопровождения.</p></div>" for s in services)
        index = f"""<!doctype html><html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{brand} — студия разработки</title><link rel="icon" href="/favicon.svg"><style>
body{{font:16px/1.6 system-ui,sans-serif;margin:0;color:#111}}header{{padding:80px 24px;text-align:center;background:linear-gradient(135deg,{accent},hsl({(hue + 40) % 360} 60% 35%));color:#fff}}
h1{{font-size:clamp(30px,5vw,48px);margin:0 0 10px}}.g{{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:18px;max-width:960px;margin:40px auto;padding:0 20px}}
.c{{padding:22px;border:1px solid #eee;border-radius:14px}}footer{{text-align:center;color:#777;padding:30px;font-size:14px}}</style></head><body>
<header><h1>{brand}</h1><p>Цифровые продукты для бизнеса</p></header><div class="g">{cards}</div>
<footer>© {year} {brand} · {html.escape(domain)}</footer></body></html>"""
    else:  # cloud
        gb = r.choice([10, 15, 20])
        index = f"""<!doctype html><html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{brand} — синхронизация файлов</title><meta name="description" content="Синхронизация и резервные копии файлов между устройствами">
<link rel="icon" href="/favicon.svg"><style>
body{{font:16px/1.6 system-ui,sans-serif;margin:0;color:#14161a;background:#fff}}nav{{display:flex;justify-content:space-between;align-items:center;max-width:1040px;margin:0 auto;padding:22px}}
.logo{{font-weight:700;font-size:20px;color:{accent}}}main{{max-width:1040px;margin:0 auto;padding:40px 22px}}h1{{font-size:clamp(30px,5vw,50px);line-height:1.1;margin:0 0 14px}}
.lead{{color:#555;font-size:19px;max-width:560px}}.btn{{display:inline-block;margin-top:20px;padding:12px 22px;border-radius:10px;background:{accent};color:#fff;text-decoration:none}}
.f{{display:grid;grid-template-columns:repeat(auto-fit,minmax(230px,1fr));gap:18px;margin-top:56px}}.f div{{padding:20px;border-radius:14px;background:#f5f6f8}}
footer{{max-width:1040px;margin:40px auto;padding:22px;color:#888;font-size:14px;border-top:1px solid #eee}}</style></head><body>
<nav><span class="logo">{brand}</span><span>Войти</span></nav><main><h1>Ваши файлы — на всех устройствах</h1>
<p class="lead">{brand} синхронизирует документы, фото и проекты между компьютером и телефоном. {gb} ГБ бесплатно.</p>
<a class="btn" href="#">Начать бесплатно</a>
<div class="f"><div><b>Синхронизация</b><br>Изменения появляются на всех устройствах за секунды.</div>
<div><b>История версий</b><br>Вернуть любой файл к состоянию 30 дней назад.</div>
<div><b>Шифрование</b><br>Данные шифруются при передаче и хранении.</div></div></main>
<footer>© {year} {brand} · {html.escape(domain)}{(' · ' + region) if region else ''}</footer></body></html>"""
    letter = html.escape(_brand(domain)[:1])
    fav = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32"><rect width="32" height="32" rx="8" fill="{accent}"/>'
           f'<text x="16" y="22" font-size="18" text-anchor="middle" fill="#fff" font-family="sans-serif">{letter}</text></svg>')
    page404 = (f'<!doctype html><html><head><meta charset="utf-8"><title>404 Not Found</title></head><body '
               f'style="font-family:sans-serif;text-align:center;padding:80px"><h1>404</h1><p>Page not found</p>'
               f'<p><a href="/">{brand}</a></p></body></html>')
    return {"index.html": index.encode(), "404.html": page404.encode(), "favicon.svg": fav.encode(),
            "robots.txt": b"User-agent: *\nAllow: /\n"}


def nginx_conf(domain: str, tls: bool, cert: str | None = None, key: str | None = None, port: int = CAMO_PORT,
               webroot: str = WEBROOT, http_port: int = 80) -> str:
    """nginx ноды: :80 — сайт и проверка Let's Encrypt; 127.0.0.1:port — тот же сайт по TLS 1.3 + HTTP/2 (сюда ведёт Reality)."""
    cert = cert or f"/etc/letsencrypt/live/{domain}/fullchain.pem"
    key = key or f"/etc/letsencrypt/live/{domain}/privkey.pem"
    site = f"""    root {webroot};
    index index.html;
    error_page 404 /404.html;
    server_tokens off;
    add_header X-Content-Type-Options nosniff always;
    location / {{ try_files $uri $uri/ =404; }}
    location /.well-known/acme-challenge/ {{ default_type text/plain; }}
"""
    out = f"""# BlackDemon: сайт ноды {domain} (маскировка). Создано панелью — вручную не править.
server {{
    listen {http_port} default_server;
    listen [::]:{http_port} default_server;
    server_name {domain};
{site}}}
"""
    if tls:
        out += f"""server {{
    listen 127.0.0.1:{port} ssl http2 default_server;
    server_name {domain};
    ssl_certificate {cert};
    ssl_certificate_key {key};
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_session_cache shared:bdsite:10m;
    add_header Strict-Transport-Security "max-age=31536000" always;
{site}}}
"""
    return out


def apply_reality(node: dict, ib: dict) -> dict:
    """Инбаунд с Reality → для ноды с маскировкой: цель — свой сайт, SNI — домен ноды."""
    if not node.get("camouflage"):
        return ib
    ss = ib.get("streamSettings") or {}
    rs = ss.get("realitySettings")
    if ss.get("security") != "reality" or not rs:
        return ib
    ib = copy.deepcopy(ib)
    rs = ib["streamSettings"]["realitySettings"]
    old = list(rs.get("serverNames") or [])
    names = [node["address"]]
    since = node.get("camo_since") or 0
    if time.time() - since < COMPAT_DAYS * 86400:
        names += [n for n in old if n and n != node["address"]]   # переходный период для старых подписок
    rs["serverNames"] = names
    key = "target" if "target" in rs else "dest"
    rs[key] = f"127.0.0.1:{CAMO_PORT}"
    rs["xver"] = 0
    return ib
