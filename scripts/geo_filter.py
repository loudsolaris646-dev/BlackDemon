#!/usr/bin/env python3
"""Оставляет в geoip.dat / geosite.dat (формат v2ray/Xray) только нужные категории.
   geo_filter.py <in.dat> <out.dat> CAT1,CAT2,...     (без списка — печатает категории и размеры)"""
import sys

def varint(b, i):
    r = s = 0
    while True:
        c = b[i]; i += 1
        r |= (c & 0x7F) << s; s += 7
        if c < 0x80: return r, i

def entries(b):
    i = 0
    while i < len(b):
        st = i
        key, i = varint(b, i)
        assert key >> 3 == 1 and key & 7 == 2, "неожиданный формат"
        ln, i = varint(b, i)
        body = b[i:i + ln]; i += ln
        k, j = varint(body, 0); n, j = varint(body, j)          # поле 1: country_code
        yield body[j:j + n].decode().upper(), b[st:i]

src = open(sys.argv[1], "rb").read()
if len(sys.argv) < 4:
    for name, raw in entries(src): print(name, len(raw))
    sys.exit()
want = {c.strip().upper() for c in sys.argv[3].split(",")}
out = [raw for name, raw in entries(src) if name in want]
got = {name for name, raw in entries(src) if name in want}
missing = want - got
if missing: sys.exit(f"нет категорий: {', '.join(sorted(missing))}")
open(sys.argv[2], "wb").write(b"".join(out))
print(sys.argv[2], sum(map(len, out)), "байт:", ", ".join(sorted(got)))
