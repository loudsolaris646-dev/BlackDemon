"""Мини-HTTP-клиент на стандартной библиотеке (без внешних зависимостей), асинхронный через поток."""
import json
import urllib.error
import urllib.request

import anyio


class HttpError(Exception):
    def __init__(self, status: int, body: str):
        super().__init__(f"HTTP {status}: {body[:300]}")
        self.status = status
        self.body = body


def request_sync(method: str, url: str, *, json_body=None, data: bytes | None = None, headers: dict | None = None,
                 timeout: float = 20) -> tuple[int, bytes, dict]:
    h = {"User-Agent": "BlackDemon-Server/1.0", **(headers or {})}
    body = data
    if json_body is not None:
        body = json.dumps(json_body).encode()
        h["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=body, method=method, headers=h)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.read(), dict(r.headers)
    except urllib.error.HTTPError as e:
        return e.code, e.read() or b"", dict(e.headers or {})


async def request(method: str, url: str, **kw) -> tuple[int, bytes, dict]:
    return await anyio.to_thread.run_sync(lambda: request_sync(method, url, **kw))


async def get_json(url: str, headers: dict | None = None, timeout: float = 20):
    code, body, _ = await request("GET", url, headers=headers, timeout=timeout)
    if code >= 400:
        raise HttpError(code, body.decode(errors="replace"))
    return json.loads(body or b"null")
