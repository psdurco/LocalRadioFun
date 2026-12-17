#!/usr/bin/env bash
# LRF — Local Radio Fun — install/update a TV Box from an SD card
#
# Usage:
#   tools/tvbox_install_from_sd.sh <sd-mount-point> [tvbox-ip]
# Example:
#   tools/tvbox_install_from_sd.sh /media/$USER/SDCARD 192.0.2.50
#
# The script:
#   1) checks that the SD card is mounted and writable;
#   2) moves an old root-level genre library to the hidden
#      .lrf_legacy_playlist folder (the app ignores dot-folders) and copies the
#      new library (Musicas/ and Vinhetas/) to the card root;
#   3) copies the release APK (apk/LRF-v0.8.1-release.apk, or dist/ fallback) to
#      the card root and Download/, with a SHA-256 check;
#   4) if the TV Box ADB is reachable, installs the APK and triggers a rescan;
#      otherwise leaves the SD card ready to install from the file manager.
#
# Without ADB there is no silent APK install from an SD card on Android; the
# new music is ready for the app once it is installed.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [ "$#" -lt 1 ]; then
  echo "Usage: $0 <sd-mount-point> [tvbox-ip]" >&2
  exit 2
fi
SD="$1"
TVBOX_IP="${2:-}"
APK_NAME="${LRF_APK:-LRF-v0.8.1-release.apk}"
if [ -f "$ROOT_DIR/apk/$APK_NAME" ]; then
  APK_SRC="$ROOT_DIR/apk/$APK_NAME"
else
  APK_SRC="$ROOT_DIR/dist/$APK_NAME"
fi
MUSIC_SRC="${LRF_MUSIC_SRC:-$ROOT_DIR/playlist/Musicas}"
VINHETA_SRC="${LRF_VINHETA_SRC:-$ROOT_DIR/playlist/Vinhetas}"

echo "== LRF TV Box update =="
[ -f "$APK_SRC" ] || { echo "ERROR: APK not found: $APK_SRC" >&2; exit 1; }
[ -d "$MUSIC_SRC" ] || { echo "ERROR: library not found: $MUSIC_SRC" >&2; exit 1; }
mountpoint -q "$SD" || { echo "ERROR: $SD is not mounted" >&2; exit 1; }
touch "$SD/.lrf_write_test" 2>/dev/null || { echo "ERROR: cannot write to $SD" >&2; exit 1; }
rm -f "$SD/.lrf_write_test"

echo "-- 1) old library -> .lrf_legacy_playlist (hidden, ignored by the app)"
LEGACY_DIR="$SD/.lrf_legacy_playlist"
mkdir -p "$LEGACY_DIR"
OLD_DIRS=(Brega Classico Country Eletronica-Dance Forro Hip-Hop Jazz Latin MPB Pop \
          Pop-Internacional Rap-Funk Reggae Rock-Internacional Rock-Nacional \
          Samba-Pagode Sertanejo Soul-Funk-Disco)
for d in "${OLD_DIRS[@]}"; do
  if [ -d "$SD/$d" ]; then
    if [ -d "$LEGACY_DIR/$d" ]; then
      echo "   removing old duplicate $d from legacy folder"
      rm -rf "$LEGACY_DIR/$d"
    fi
    mv "$SD/$d" "$LEGACY_DIR/$d"
    echo "   moved: $d"
  fi
done

echo "-- 2) copying new library (Musicas/ and Vinhetas/) to the SD card"
rm -rf "$SD/Musicas" "$SD/Vinhetas"
cp -r "$MUSIC_SRC" "$SD/Musicas"
if [ -d "$VINHETA_SRC" ]; then cp -r "$VINHETA_SRC" "$SD/Vinhetas"; fi
N_MUS=$(find "$SD/Musicas" -type f -iname '*.mp3' | wc -l)
N_VIN=$(find "$SD/Vinhetas" -type f -iname '*.mp3' 2>/dev/null | wc -l)
echo "   Musicas: $N_MUS MP3 | Vinhetas: $N_VIN MP3"

echo "-- 3) copying release APK to the SD card"
cp -f "$APK_SRC" "$SD/$APK_NAME"
mkdir -p "$SD/Download"
cp -f "$APK_SRC" "$SD/Download/$APK_NAME"
SHA_LOCAL="$(sha256sum "$APK_SRC" | awk '{print $1}')"
SHA_SD="$(sha256sum "$SD/$APK_NAME" | awk '{print $1}')"
[ "$SHA_LOCAL" = "$SHA_SD" ] || { echo "ERROR: sha256 mismatch on SD card" >&2; exit 1; }
echo "   APK: $APK_NAME ($(stat -c%s "$SD/$APK_NAME") bytes, sha256 ${SHA_SD:0:12}...)"

cat > "$SD/LRF-README.txt" <<TXT
LRF — Local Radio Fun — update guide
====================================
1) Insert this SD card into the TV Box. When the file manager opens, install
   $APK_NAME from the card root (or from Download/).
2) The new library is already in Musicas/ and Vinhetas/.
   The old music is kept hidden in .lrf_legacy_playlist (the app ignores
   dot-folders).
3) After installing, open LRF Settings > Android Conf to reach the Android
   settings; the Settings dialog also has the Developer mode and Fix IP tools.
TXT

echo "-- 4) trying to install over ADB (${TVBOX_IP:-not set}:5555)"
INSTALLED=0
ADB_BIN="${ADB:-}"
if [ -z "$ADB_BIN" ]; then
  if command -v adb >/dev/null 2>&1; then
    ADB_BIN="$(command -v adb)"
  elif [ -x "$HOME/Android/Sdk/platform-tools/adb" ]; then
    ADB_BIN="$HOME/Android/Sdk/platform-tools/adb"
  elif [ -n "${ANDROID_HOME:-}" ] && [ -x "$ANDROID_HOME/platform-tools/adb" ]; then
    ADB_BIN="$ANDROID_HOME/platform-tools/adb"
  fi
fi
if [ -n "$TVBOX_IP" ] && [ -n "$ADB_BIN" ] && [ -x "$ADB_BIN" ]; then
  "$ADB_BIN" connect "$TVBOX_IP:5555" >/dev/null 2>&1 || true
  STATE="$("$ADB_BIN" -s "$TVBOX_IP:5555" get-state 2>/dev/null || true)"
  if [ "$STATE" = "device" ]; then
    echo "   ADB online — installing..."
    "$ADB_BIN" -s "$TVBOX_IP:5555" install -r "$APK_SRC"
    # keep the same folders in internal storage when /sdcard exists
    "$ADB_BIN" -s "$TVBOX_IP:5555" shell 'if [ -d /sdcard ]; then rm -rf /sdcard/Musicas /sdcard/Vinhetas; fi' || true
    "$ADB_BIN" -s "$TVBOX_IP:5555" push "$MUSIC_SRC" /sdcard/ >/dev/null 2>&1 || true
    if [ -d "$VINHETA_SRC" ]; then
      "$ADB_BIN" -s "$TVBOX_IP:5555" push "$VINHETA_SRC" /sdcard/ >/dev/null 2>&1 || true
    fi
    "$ADB_BIN" -s "$TVBOX_IP:5555" shell content call --method scan_volume --uri content://media --arg external_primary >/dev/null 2>&1 || true
    curl -s -m 5 -X POST "http://$TVBOX_IP:8090/api/rescan" >/dev/null 2>&1 || true
    INSTALLED=1
    echo "   install and copy over ADB finished."
  else
    echo "   ADB unavailable at $TVBOX_IP:5555 (state: ${STATE:-no connection})."
  fi
elif [ -z "$TVBOX_IP" ]; then
  echo "   no TV Box IP given; skipping ADB install."
fi

sync
if [ "$INSTALLED" = "1" ]; then
  echo "== DONE: LRF installed on the TV Box and new library copied =="
else
  cat <<EOF
== SD CARD READY (without ADB) ==
The card contains:
  - $APK_NAME (root and Download/) -> install it from the TV Box file manager
  - Musicas/ ($N_MUS MP3) and Vinhetas/ ($N_VIN MP3) -> read by LRF
  - old music hidden in .lrf_legacy_playlist
Eject the SD card safely and insert it into the TV Box.
EOF
fi
