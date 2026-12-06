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
SB_ARCH=${SB_ARCH:-arm64}
SB_VER=${SB_VER:-1.12.25}
NAME=${NAME:-WBR3000UAX}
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

# Podkop (без изменений) — последние пакеты для OpenWrt 25.12 (apk)
mkdir -p packages
AUTH=(); [ -n "${GITHUB_TOKEN:-}" ] && AUTH=(-H "Authorization: Bearer $GITHUB_TOKEN")
curl -fsSL "${AUTH[@]}" https://api.github.com/repos/itdoginfo/podkop/releases/latest > podkop.json
PODKOP_VER=$(jq -r .tag_name podkop.json)
jq -r '.assets[] | select(.name|endswith(".apk")) | .browser_download_url' podkop.json | while read -r u; do
	curl -fsSL -o "packages/$(basename "$u")" "$u"
done
# Имя файла пакета должно совпадать с «имя-версия» внутри него (иначе apk не найдёт его по индексу):
# переименовываем по метаданным; не смогли прочитать — перевод Podkop не ставим, остальное ставим
APKBIN=staging_dir/host/bin/apk
for f in packages/*podkop*.apk; do
	n=$("$APKBIN" adbdump "$f" 2>/dev/null | awk '/^  name: /{print $2; exit}')
	v=$("$APKBIN" adbdump "$f" 2>/dev/null | awk '/^  version: /{print $2; exit}')
	if [ -n "$n" ] && [ -n "$v" ]; then
		[ "$f" = "packages/$n-$v.apk" ] || mv -v "$f" "packages/$n-$v.apk"
	elif echo "$f" | grep -q i18n; then
		echo "::warning::не удалось прочитать $f — перевод Podkop пропущен"; rm -f "$f"
	fi
done
ls -la packages
EXTRA=""
for n in podkop luci-app-podkop luci-i18n-podkop-ru; do
	ls packages/ | grep -qE "^${n}[-_]v?[0-9]" && EXTRA="$EXTRA $n"
done
[ -n "$EXTRA" ] || { echo "::error::В релизе Podkop $PODKOP_VER нет пакетов .apk"; exit 1; }
echo "Podkop $PODKOP_VER: $EXTRA"

# Файлы прошивки + sing-box $SB_VER (Podkop требует ≥ 1.12; в ленте OpenWrt может быть старее)
rm -rf files && cp -a "$HERE/files" files
curl -fsSL "https://github.com/SagerNet/sing-box/releases/download/v$SB_VER/sing-box-$SB_VER-linux-$SB_ARCH.tar.gz" | tar -xz
install -Dm755 "sing-box-$SB_VER-linux-$SB_ARCH/sing-box" files/usr/bin/sing-box

PKGS="luci luci-ssl luci-theme-bootstrap luci-i18n-base-ru luci-i18n-firewall-ru luci-i18n-package-manager-ru \
 sing-box curl jq kmod-nft-tproxy coreutils-base64 bind-dig ca-bundle $EXTRA"
# предпросмотр в QEMU (x86): тот же интерфейс, другая платформа
if [ "$PROFILE" = generic ]; then
	make image PROFILE=generic PACKAGES="$PKGS" FILES=files EXTRA_IMAGE_NAME=blackdemon
	cp bin/targets/$TARGET/*generic-squashfs-combined.img.gz "$OUT/preview-x86.img.gz"; exit 0
fi

for P in $PROFILES; do
	make image PROFILE="$P" PACKAGES="$PKGS" FILES=files EXTRA_IMAGE_NAME=blackdemon
	case "$P" in *ubootmod*) VAR="ubootmod" ;; *) VAR="stock" ;; esac
	# файлы именно этого профиля: у заводского варианта в имени нет «-ubootmod»
	for f in bin/targets/$TARGET/*-"$P"-squashfs-sysupgrade.*; do
		[ -f "$f" ] || continue
		ext="${f##*.}"
		cp "$f" "$OUT/BlackDemon-Router-$NAME-$VAR-$V-sysupgrade.$ext"
	done
	ls "$OUT"/BlackDemon-Router-$NAME-$VAR-* >/dev/null || { echo "::error::нет sysupgrade для $P"; ls bin/targets/$TARGET; exit 1; }
done
cd "$OUT" && sha256sum BlackDemon-* > sha256sums.txt && cat sha256sums.txt
echo "openwrt=$V" > "$OUT/versions.txt"; echo "podkop=$PODKOP_VER" >> "$OUT/versions.txt"; echo "sing_box=$SB_VER" >> "$OUT/versions.txt"
