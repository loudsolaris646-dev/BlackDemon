# Telegram-прокси (MTProto, режим Fake TLS) — alexbers/mtprotoproxy, закреплённая версия.
FROM python:3.12-slim
ARG MTP_REF=bd5b03cd998eee5e916c5fcea8519d6d2c331d4d
RUN apt-get update && apt-get install -y --no-install-recommends git ca-certificates \
 && git clone https://github.com/alexbers/mtprotoproxy /mtp && cd /mtp && git checkout -q "$MTP_REF" \
 && rm -rf /mtp/.git && apt-get purge -y git && apt-get autoremove -y && rm -rf /var/lib/apt/lists/* \
 && pip install --no-cache-dir cryptography uvloop
COPY run.py /run.py
WORKDIR /mtp
CMD ["python", "-u", "/run.py"]
