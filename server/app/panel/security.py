"""Пароли (scrypt), TOTP 2FA, сессии, ограничение попыток входа, подписи ссылок."""
import base64
import hashlib
import hmac
import secrets
import struct
import time
from collections import defaultdict, deque
from urllib.parse import quote

from . import config

# ---------- пароли ----------
_N, _R, _P = 2 ** 14, 8, 1


def hash_password(pw: str) -> str:
    salt = secrets.token_bytes(16)
    h = hashlib.scrypt(pw.encode(), salt=salt, n=_N, r=_R, p=_P, dklen=32)
    return f"scrypt${_N}${_R}${_P}${salt.hex()}${h.hex()}"


def verify_password(pw: str, stored: str) -> bool:
    try:
        _, n, r, p, salt, h = stored.split("$")
        calc = hashlib.scrypt(pw.encode(), salt=bytes.fromhex(salt), n=int(n), r=int(r), p=int(p), dklen=32)
        return hmac.compare_digest(calc.hex(), h)
    except Exception:
        return False


def password_ok(pw: str) -> str | None:
    if len(pw) < 10:
        return "Пароль должен быть не короче 10 символов"
    if pw.isdigit() or pw.isalpha():
        return "Пароль должен содержать и буквы, и цифры"
    return None


# ---------- TOTP (RFC 6238) ----------
def totp_new_secret() -> str:
    return base64.b32encode(secrets.token_bytes(20)).decode().rstrip("=")


def _hotp(secret: str, counter: int) -> str:
    key = base64.b32decode(secret + "=" * (-len(secret) % 8), casefold=True)
    digest = hmac.new(key, struct.pack(">Q", counter), hashlib.sha1).digest()
    o = digest[-1] & 0x0F
    code = (struct.unpack(">I", digest[o:o + 4])[0] & 0x7FFFFFFF) % 1_000_000
    return f"{code:06d}"


def totp_verify(secret: str, code: str, window: int = 1) -> bool:
    code = (code or "").strip().replace(" ", "")
    if not code.isdigit() or len(code) != 6:
        return False
    t = int(time.time()) // 30
    return any(hmac.compare_digest(_hotp(secret, t + w), code) for w in range(-window, window + 1))


def totp_uri(secret: str, username: str) -> str:
    return f"otpauth://totp/{quote('BlackDemon Control:' + username)}?secret={secret}&issuer={quote('BlackDemon Control')}"


# ---------- подписи ----------
def sign(value: str, length: int = 64) -> str:
    return hmac.new(config.SECRET.encode(), value.encode(), hashlib.sha256).hexdigest()[:length]


def check_sign(value: str, sig: str, length: int = 64) -> bool:
    return hmac.compare_digest(sign(value, length), sig or "")


def cookie_for(session_id: str) -> str:
    return f"{session_id}.{sign('sess:' + session_id, 32)}"


def session_from_cookie(raw: str | None) -> str | None:
    if not raw or "." not in raw:
        return None
    sid, sig = raw.rsplit(".", 1)
    return sid if check_sign("sess:" + sid, sig, 32) else None


# ---------- ограничение попыток ----------
class RateLimiter:
    """Скользящее окно: не более `limit` событий за `window` секунд на ключ."""

    def __init__(self, limit: int, window: int):
        self.limit, self.window = limit, window
        self.hits: dict[str, deque] = defaultdict(deque)

    def blocked(self, key: str) -> bool:
        dq = self.hits[key]
        now = time.time()
        while dq and dq[0] < now - self.window:
            dq.popleft()
        return len(dq) >= self.limit

    def hit(self, key: str) -> None:
        self.hits[key].append(time.time())

    def reset(self, key: str) -> None:
        self.hits.pop(key, None)


login_limiter = RateLimiter(limit=5, window=900)      # 5 неудачных входов за 15 минут
public_limiter = RateLimiter(limit=300, window=60)    # подписки (мобильные операторы сажают много людей на один IP)
