#!/usr/bin/env bash
# Готовит нативные библиотеки клиента (один раз):
#   1. android/app/libs/libv2ray.aar               — ядро Xray-core (AndroidLibXrayLite)
#   2. android/app/src/main/jniLibs/<abi>/libhev-socks5-tunnel.so — tun2socks для нашего пакета
#
# Требуется: git, curl, Android NDK (ANDROID_NDK_HOME). Для сборки ядра из исходников — ещё Go 1.23+.
#   bash scripts/build_xray_libs.sh                 — скачать готовый libv2ray.aar + собрать hev
#   XRAY_FROM_SOURCE=1 bash scripts/build_xray_libs.sh  — собрать ядро из исходников (gomobile)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LIBS="$ROOT/android/app/libs"
JNI="$ROOT/android/app/src/main/jniLibs"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
say() { echo -e "\e[36m==>\e[0m $*"; }
die() { echo -e "\e[31m✘ $*\e[0m" >&2; exit 1; }
: "${ANDROID_NDK_HOME:?Укажите ANDROID_NDK_HOME (путь к NDK, например \$ANDROID_HOME/ndk/27.2.12479018)}"
[[ -x "$ANDROID_NDK_HOME/ndk-build" ]] || die "Не найден $ANDROID_NDK_HOME/ndk-build"
mkdir -p "$LIBS" "$JNI"

# ── 1. Ядро Xray-core ────────────────────────────────────────
if [[ -s "$LIBS/libv2ray.aar" && -z "${FORCE:-}" ]]; then
  say "libv2ray.aar уже есть (FORCE=1 — пересобрать)"
elif [[ -z "${XRAY_FROM_SOURCE:-}" ]]; then
  say "Скачивание libv2ray.aar (последний релиз AndroidLibXrayLite)"
  AUTH=(); [[ -n "${GH_TOKEN:-}" ]] && AUTH=(-H "Authorization: Bearer $GH_TOKEN")
  URL=$(curl -fsSL "${AUTH[@]}" https://api.github.com/repos/2dust/AndroidLibXrayLite/releases/latest \
        | grep -o '"browser_download_url": *"[^"]*libv2ray\.aar"' | head -1 | sed 's/.*"\(https[^"]*\)"/\1/' || true)
  if [[ -n "$URL" ]] && curl -fL --retry 3 -o "$LIBS/libv2ray.aar" "$URL"; then
    say "Скачано: $URL"
  else
    say "Скачать не удалось — собираю из исходников"; XRAY_FROM_SOURCE=1
  fi
fi
if [[ -n "${XRAY_FROM_SOURCE:-}" && ( ! -s "$LIBS/libv2ray.aar" || -n "${FORCE:-}" ) ]]; then
  command -v go >/dev/null || die "Нет Go 1.23+ (go.dev/dl)"
  : "${ANDROID_HOME:?Укажите ANDROID_HOME (путь к Android SDK)}"
  say "Сборка ядра Xray из исходников (5–15 минут)"
  git clone --depth 1 https://github.com/2dust/AndroidLibXrayLite "$WORK/xray"
  cd "$WORK/xray"
  go install golang.org/x/mobile/cmd/gomobile@latest
  go install golang.org/x/mobile/cmd/gobind@latest
  export PATH="$PATH:$(go env GOPATH)/bin"
  gomobile init
  go mod tidy -v
  gomobile bind -v -androidapi 21 -trimpath -ldflags='-s -w -buildid=' -o "$LIBS/libv2ray.aar" ./
fi
[[ -s "$LIBS/libv2ray.aar" ]] || die "libv2ray.aar не получен"

# ── 2. hev-socks5-tunnel под наш пакет ───────────────────────
say "Сборка hev-socks5-tunnel (tun2socks)"
# Версия закреплена: в новых снимках изменились JNI-сигнатуры (TProxyStartService → boolean)
HEV_REF="${HEV_REF:-2.9.3}"
git clone --recursive --depth 1 --branch "$HEV_REF" https://github.com/heiher/hev-socks5-tunnel "$WORK/jni/hev-socks5-tunnel"
echo 'include $(call all-subdir-makefiles)' > "$WORK/jni/Android.mk"
cd "$WORK"
"$ANDROID_NDK_HOME/ndk-build" \
  NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=jni/Android.mk \
  "APP_ABI=arm64-v8a armeabi-v7a x86_64" APP_PLATFORM=android-26 \
  NDK_LIBS_OUT="$WORK/libs" NDK_OUT="$WORK/obj" \
  "APP_CFLAGS=-O3 -DPKGNAME=online/blackdemon/app/vpn -DCLSNAME=TProxy" \
  "APP_LDFLAGS=-Wl,--build-id=none -Wl,--hash-style=gnu" -j"$(nproc 2>/dev/null || echo 4)"
for abi in arm64-v8a armeabi-v7a x86_64; do
  mkdir -p "$JNI/$abi"
  cp "$WORK/libs/$abi/libhev-socks5-tunnel.so" "$JNI/$abi/"
done

say "Готово:"
ls -la "$LIBS/libv2ray.aar"
find "$JNI" -name '*.so' -exec ls -la {} \;
