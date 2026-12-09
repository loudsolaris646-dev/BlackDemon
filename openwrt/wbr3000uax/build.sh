#!/bin/bash
# Сборка прошивки BlackDemon Router для Cudy WBR3000UAX v1 через официальный OpenWrt ImageBuilder.
# Роутер поддерживается OpenWrt начиная с ветки 25.12 (mediatek/filogic, MT7981B), пакеты — в формате apk.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${OUT:-$HERE/out}
TARGET=${TARGET:-mediatek/filogic}
# Два варианта разметки: заводской загрузчик (после промежуточной прошивки Cudy) и ubootmod (OpenWrt U-Boot).
# Какой стоит на роутере, видно в «Система → Обзор» или по ошибке sysupgrade («Device cudy,wbr3000uax-v1-ubootmod …»).
PROFILES=${PROFILES:-${PROFILE:-cudy_wbr3000uax-v1 cudy_wbr3000uax-v1-ubootmod}}
PROFILE=${PROFILES%% *}
# Ядро Xray — с VDS BlackDemon (arm64 для MT7981B; для предпросмотра в QEMU — 64)
XRAY_ARCH=${XRAY_ARCH:-arm64-v8a}
XRAY_VER=${XRAY_VER:-latest}
NAME=${NAME:-WBR3000UAX}
# Номер сборки: по нему роутер понимает, что на router.blackdemon.online есть прошивка новее
BUILD=${BUILD_ID:-$(date -u +%Y%m%d%H)}
mkdir -p "$OUT" work && cd work

# Последний стабильный OpenWrt 25.12.x
V=${OPENWRT_VERSION:-$(curl -fsSL https://downloads.openwrt.org/releases/ | grep -oE '25\.12\.[0-9]+(/|")' | tr -d '/"' | sort -uV | tail -1)}
echo "OpenWrt $V"
IB=openwrt-imagebuilder-$V-${TARGET/\//-}.Linux-x86_64
[ -d "$IB" ] || curl -fsSL "https://downloads.openwrt.org/releases/$V/targets/$TARGET/$IB.tar.zst" | tar --zstd -x
cd "$IB"

# Профиль роутера в этой версии ImageBuilder (страховка от переименования)
if [ "$PROFILE" != generic ]; then
	make info > ../ib-info.txt
	grep -iE '^[a-z0-9_.-]*wbr3000[a-z0-9_.-]*:$' ../ib-info.txt || true
	for P in $PROFILES; do
		grep -qE "^$P:$" ../ib-info.txt || { echo "::error::Профиль $P не найден в OpenWrt $V"; exit 1; }
	done
fi

# Файлы прошивки + ядро Xray + российские списки маршрутизации (те же, что в приложении)
rm -rf files && cp -a "$HERE/files" files
rm -rf xray-dl && mkdir xray-dl
# Ядро Xray — с нашего VDS (то же, что получают ноды; «Релизы» → «Ядро Xray») или локальный архив XRAY_ZIP
if [ -n "${XRAY_ZIP:-}" ]; then
	cp "$XRAY_ZIP" xray-dl/x.zip
elif [ -n "${BD_RELEASE_URL:-}" ] && [ -n "${BD_RELEASE_TOKEN:-}" ]; then
	curl -fsSL --retry 3 -H "Authorization: Bearer $BD_RELEASE_TOKEN" -D xray-dl/h -o xray-dl/x.zip "$BD_RELEASE_URL/xray/$XRAY_ARCH"
	XRAY_VER=$(awk -F': ' 'tolower($1)=="x-xray-version"{print $2}' xray-dl/h | tr -d '\r')
else
	echo "Нужно ядро Xray: задай BD_RELEASE_URL/BD_RELEASE_TOKEN (берётся с VDS) или XRAY_ZIP=путь к Xray-linux-$XRAY_ARCH.zip"; exit 1
fi
unzip -oq xray-dl/x.zip -d xray-dl
install -Dm755 xray-dl/xray files/usr/bin/xray
XRAY_REAL=$(file xray-dl/xray | head -c 200); echo "Xray: $XRAY_REAL"
mkdir -p files/usr/share/xray
cp "$HERE/../../android/app/src/main/assets/geo/geoip.dat" "$HERE/../../android/app/src/main/assets/geo/geosite.dat" files/usr/share/xray/
XRAY_VERSION=$(xray-dl/xray version 2>/dev/null | awk 'NR==1{print "v"$2}'); XRAY_VERSION=${XRAY_VERSION:-$XRAY_VER}

# Обновления — только с router.blackdemon.online: «Attended Sysupgrade» и owut (сервер sysupgrade.openwrt.org) убираем
PKGS="luci luci-ssl luci-theme-bootstrap luci-i18n-base-ru luci-i18n-firewall-ru luci-i18n-package-manager-ru \
 curl jq ucode kmod-nft-tproxy kmod-nft-socket ip-full coreutils-base64 bind-dig ca-bundle \
 -luci-app-attendedsysupgrade -luci-i18n-attendedsysupgrade-ru -attendedsysupgrade-common -owut"
# предпросмотр в QEMU (x86): тот же интерфейс, другая платформа
if [ "$PROFILE" = generic ]; then
	make image PROFILE=generic PACKAGES="$PKGS" FILES=files EXTRA_IMAGE_NAME=blackdemon
	cp bin/targets/$TARGET/*generic-squashfs-combined.img.gz "$OUT/preview-x86.img.gz"; exit 0
fi

echo '{}' > "$OUT/variants.json"
for P in $PROFILES; do
	case "$P" in *ubootmod*) VAR="ubootmod" ;; *) VAR="stock" ;; esac
	# версия и вариант внутри прошивки — по ним роутер ищет обновление для себя
	printf 'BUILD=%s\nVARIANT=%s\nOPENWRT=%s\n' "$BUILD" "$VAR" "$V" > files/etc/blackdemon_release
	make image PROFILE="$P" PACKAGES="$PKGS" FILES=files EXTRA_IMAGE_NAME=blackdemon
	# файлы именно этого профиля: у заводского варианта в имени нет «-ubootmod»
	for f in bin/targets/$TARGET/*-"$P"-squashfs-sysupgrade.*; do
		[ -f "$f" ] || continue
		ext="${f##*.}"
		n="BlackDemon-Router-$NAME-$VAR-$V-sysupgrade.$ext"
		cp "$f" "$OUT/$n"
		jq --arg v "$VAR" --arg f "$n" --arg s "$(sha256sum "$OUT/$n" | cut -d' ' -f1)" --argjson z "$(stat -c %s "$OUT/$n")" \
			'.[$v] = {file: $f, sha256: $s, size: $z}' "$OUT/variants.json" > "$OUT/v.tmp" && mv "$OUT/v.tmp" "$OUT/variants.json"
	done
	ls "$OUT"/BlackDemon-Router-$NAME-$VAR-* >/dev/null || { echo "::error::нет sysupgrade для $P"; ls bin/targets/$TARGET; exit 1; }
done
# манифест для сервера обновлений router.blackdemon.online
jq --argjson b "$BUILD" --arg o "$V" --arg x "$XRAY_VERSION" '{build: $b, openwrt: $o, xray: $x, variants: .}' \
	"$OUT/variants.json" > "$OUT/router.json" && rm -f "$OUT/variants.json"
cat "$OUT/router.json"
cd "$OUT" && sha256sum BlackDemon-* > sha256sums.txt && cat sha256sums.txt
echo "openwrt=$V" > "$OUT/versions.txt"; echo "xray=$XRAY_VERSION" >> "$OUT/versions.txt"
