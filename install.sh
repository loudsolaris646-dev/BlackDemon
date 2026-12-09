#!/usr/bin/env bash
# BlackDemon — установка на чистый VDS одной командой: sudo bash install.sh  (подробно — INSTALL.md)
exec bash "$(cd "$(dirname "$0")" && pwd)/server/install.sh" "$@"
