#!/usr/bin/env bash
# Packs a KernelSU module. Two kinds:
#  - standalone (default), for ROMs without the app: the APK as a privileged app in /product,
#    its JNI library, the privileged permission allowlist and the default runtime permission grant.
#    Usage: ./build-apk.sh && ./build-ksu-module.sh [path/to/DspHotwordTrigger.apk]
#  - overlay, for testing a new build on a ROM that already ships DspHotwordTrigger in
#    /system_ext: only the APK, mounted over the ROM's copy (the ROM's lib/arm64 link to
#    /system_ext/lib64/libsherpa-onnx-jni.so and its permission XMLs stay as they are). Build the
#    APK with the ROM tree (m DspHotwordTrigger), so it is signed with the ROM's platform key, and
#    don't add privileged permissions the ROM build doesn't have. Disable or remove the module to
#    go back to the ROM build.
#    Usage: ./build-ksu-module.sh --overlay-system-ext [path/to/DspHotwordTrigger.apk]
#    (default APK: $LINEAGE_TREE/out/target/product/$TARGET_DEVICE/system_ext/priv-app/...)
set -euo pipefail

SRC="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
KSU_DIR="$SRC/ksu-module"
VERSION="$(sed -n 's/^version=//p' "$KSU_DIR/module.prop")"

if [ "${1:-}" = "--overlay-system-ext" ]; then
    TREE="${LINEAGE_TREE:-/media/master/sources/lineage}"
    APK="${2:-$TREE/out/target/product/${TARGET_DEVICE:-peridot}/system_ext/priv-app/DspHotwordTrigger/DspHotwordTrigger.apk}"
    [ -f "$APK" ] || { echo "[!] APK not found: $APK (run m DspHotwordTrigger)" >&2; exit 1; }
    OUT_ZIP="$SRC/build/DspHotwordTrigger-overlay-$VERSION.zip"
    WORK="$(mktemp -d)"
    trap 'rm -rf "$WORK"' EXIT
    APP_DIR="$WORK/system/system_ext/priv-app/DspHotwordTrigger"
    mkdir -p "$APP_DIR" "$(dirname "$OUT_ZIP")"
    cp "$APK" "$APP_DIR/DspHotwordTrigger.apk"
    sed -e 's/^id=.*/id=dsp_hotword_trigger_dev/' \
        -e 's/^name=.*/name=DSP Hotword Trigger (test build overlay)/' \
        -e "s/^description=.*/description=Test build of DSP Hotword Trigger over the ROM's copy in \/system_ext. Disable or remove it to go back to the ROM build./" \
        "$KSU_DIR/module.prop" > "$WORK/module.prop"
    cp "$KSU_DIR/post-fs-data.sh" "$KSU_DIR/action.sh" "$WORK/"
    chmod 0755 "$WORK"/*.sh
    rm -f "$OUT_ZIP"
    (cd "$WORK" && zip -qr "$OUT_ZIP" .)
    echo "[+] $OUT_ZIP (APK $(sha256sum "$APK" | cut -c1-16)…)"
    sha256sum "$OUT_ZIP"
    exit 0
fi

APP_DIR="$KSU_DIR/system/product/priv-app/DspHotwordTrigger"
ETC_DIR="$KSU_DIR/system/product/etc"
OUT_ZIP="$SRC/build/DspHotwordTrigger-KSU-$VERSION.zip"
APK="${1:-$SRC/build/DspHotwordTrigger.apk}"

[ -f "$APK" ] || { echo "[!] APK not found: $APK (run ./build-apk.sh)" >&2; exit 1; }

rm -rf "$KSU_DIR/system"
mkdir -p "$APP_DIR/lib/arm64" "$ETC_DIR/permissions" "$ETC_DIR/default-permissions" \
    "$(dirname "$OUT_ZIP")"
cp "$APK" "$APP_DIR/DspHotwordTrigger.apk"
# System apps get their native libraries from lib/<arch> next to the APK.
cp "$SRC/prebuilts/sherpa-onnx/arm64-v8a/libsherpa-onnx-jni.so" "$APP_DIR/lib/arm64/"
cp "$SRC/privapp-permissions-dsphotword.xml" "$ETC_DIR/permissions/"
cp "$SRC/default-permissions-dsphotword.xml" "$ETC_DIR/default-permissions/"
chmod 0755 "$KSU_DIR"/*.sh

rm -f "$OUT_ZIP"
(cd "$KSU_DIR" && zip -qr "$OUT_ZIP" . -x '.apk.sha1')
echo "[+] $OUT_ZIP"
sha256sum "$OUT_ZIP"
