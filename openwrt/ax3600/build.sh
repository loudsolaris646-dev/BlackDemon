#!/bin/bash
# Сборка прошивки BlackDemon Router для Xiaomi AX3600 через официальный OpenWrt ImageBuilder.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${OUT:-$HERE/out}
TARGET=${TARGET:-qualcommax/ipq807x}
PROFILE=${PROFILE:-xiaomi_ax3600}
SB_ARCH=${SB_ARCH:-arm64}
SB_VER=${SB_VER:-1.12.25}
mkdir -p "$OUT" work && cd work

# Последний стабильный OpenWrt 24.10.x
V=${OPENWRT_VERSION:-$(curl -fsSL https://downloads.openwrt.org/releases/ | grep -oE '24\.10\.[0-9]+(/|")' | tr -d '/"' | sort -uV | tail -1)}
echo "OpenWrt $V"
IB=openwrt-imagebuilder-$V-${TARGET/\//-}.Linux-x86_64
[ -d "$IB" ] || curl -fsSL "https://downloads.openwrt.org/releases/$V/targets/$TARGET/$IB.tar.zst" | tar --zstd -x
cd "$IB"

# Podkop (без изменений) — последние пакеты для OpenWrt 24.10 (ipk)
mkdir -p packages
AUTH=(); [ -n "${GITHUB_TOKEN:-}" ] && AUTH=(-H "Authorization: Bearer $GITHUB_TOKEN")
curl -fsSL "${AUTH[@]}" https://api.github.com/repos/itdoginfo/podkop/releases/latest > podkop.json
PODKOP_VER=$(jq -r .tag_name podkop.json)
jq -r '.assets[] | select(.name|endswith(".ipk")) | .browser_download_url' podkop.json | while read -r u; do
	curl -fsSL -o "packages/$(basename "$u")" "$u"
done
ls -la packages
EXTRA=""
for n in podkop luci-app-podkop luci-i18n-podkop-ru; do
	ls packages/ | grep -qE "^${n}[-_]v?[0-9]" && EXTRA="$EXTRA $n"
done
echo "Podkop $PODKOP_VER: $EXTRA"

# Файлы прошивки + sing-box $SB_VER (Podkop требует ≥ 1.12; в ленте OpenWrt может быть старее)
rm -rf files && cp -a "$HERE/files" files
curl -fsSL "https://github.com/SagerNet/sing-box/releases/download/v$SB_VER/sing-box-$SB_VER-linux-$SB_ARCH.tar.gz" | tar -xz
install -Dm755 "sing-box-$SB_VER-linux-$SB_ARCH/sing-box" files/usr/bin/sing-box

PKGS="luci luci-ssl luci-theme-bootstrap luci-i18n-base-ru luci-i18n-firewall-ru luci-i18n-package-manager-ru \
 sing-box curl jq kmod-nft-tproxy coreutils-base64 bind-dig ca-bundle $EXTRA"
make image PROFILE="$PROFILE" PACKAGES="$PKGS" FILES=files EXTRA_IMAGE_NAME=blackdemon

# Результат: понятные имена
cd "bin/targets/$TARGET"
# предпросмотр в QEMU (x86): тот же интерфейс, другая платформа
if [ "$PROFILE" = generic ]; then cp *generic-squashfs-combined.img.gz "$OUT/preview-x86.img.gz"; exit 0; fi
for f in *"$PROFILE"*; do
	case "$f" in
		*sysupgrade*) n="BlackDemon-Router-AX3600-$V-sysupgrade.bin" ;;
		*initramfs-factory.ubi) n="BlackDemon-Router-AX3600-$V-factory.ubi" ;;
		*initramfs*) n="BlackDemon-Router-AX3600-$V-initramfs.itb" ;;
		*) continue ;;
	esac
	cp "$f" "$OUT/$n"
done
cd "$OUT" && sha256sum BlackDemon-* > sha256sums.txt && cat sha256sums.txt
echo "openwrt=$V" > "$OUT/versions.txt"; echo "podkop=$PODKOP_VER" >> "$OUT/versions.txt"; echo "sing_box=$SB_VER" >> "$OUT/versions.txt"
