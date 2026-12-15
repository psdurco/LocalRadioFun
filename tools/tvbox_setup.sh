#!/usr/bin/env bash
# Sets up a TV Box / tablet for LRF through adb:
#   - installs the APK (if provided)
#   - grants file access and media permission
#   - makes LRF the launcher (HOME)
#   - on Android TV, explains the extra step to disable the Google launcher
#
# Usage: tools/tvbox_setup.sh [path-to-apk] [--wifi-off]
#   --wifi-off also runs `adb shell svc wifi disable` (cable-only setups;
#   needed on Android 10+, where apps cannot toggle Wi-Fi themselves).
set -euo pipefail

PKG="br.com.psdurco.localradiofun"
APK="${1:-}"
WIFI_OFF=0
for arg in "$@"; do
  case "$arg" in
    --wifi-off) WIFI_OFF=1 ;;
  esac
done
if [ "$APK" = "--wifi-off" ]; then APK=""; fi

if ! command -v adb >/dev/null 2>&1; then
  echo "adb not found in PATH" >&2
  exit 1
fi

if [ -n "$APK" ]; then
  if [ ! -f "$APK" ]; then
    echo "APK not found: $APK" >&2
    exit 1
  fi
  echo "==> installing $APK"
  adb install -r "$APK"
fi

echo "==> granting permissions"
adb shell pm grant "$PKG" android.permission.READ_EXTERNAL_STORAGE 2>/dev/null || true
adb shell pm grant "$PKG" android.permission.BLUETOOTH_CONNECT 2>/dev/null || true
adb shell appops set "$PKG" MANAGE_EXTERNAL_STORAGE allow 2>/dev/null || true

echo "==> setting LRF as HOME"
adb shell cmd package set-home-activity "$PKG/.MainActivity" 2>/dev/null || true
adb shell cmd role add-role-holder android.app.role.HOME "$PKG" 2>/dev/null || true

if adb shell pm list packages 2>/dev/null | grep -q 'com\.google\.android\.tvlauncher'; then
  echo
  echo "Android TV detected: the Google launcher stays as HOME even with the role granted."
  echo "To let LRF take its place (reversible), run:"
  echo "    adb shell pm disable-user --user 0 com.google.android.tvlauncher"
  echo "    # to undo: adb shell pm enable com.google.android.tvlauncher"
fi

if [ "$WIFI_OFF" = "1" ]; then
  echo "==> turning Wi-Fi off (cable only)"
  adb shell svc wifi disable 2>/dev/null || true
fi

echo "==> opening LRF"
adb shell am start -n "$PKG/.MainActivity" >/dev/null 2>&1 || true
echo "Done."
