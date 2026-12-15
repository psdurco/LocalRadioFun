#!/usr/bin/env bash
# Downloads a small MP3 test library for LRF — Local Radio Fun.
#
# Contents:
#   Eletronica/  SoundHelix — CC-BY 3.0 (Thomas Schürger, soundhelix.com)
#   Classico/    78 rpm recordings from the Internet Archive (edison-recordings)
#   Jazz/        78 rpm recordings from the Internet Archive (satyr78rpm)
#
# Usage: tools/fetch_test_music.sh [destination-folder]   (default: test-music)
# Then:  adb push test-music/. /sdcard/
set -euo pipefail

OUT="${1:-test-music}"
UA="LRF-LocalRadioFun/0.2 (https://github.com/psdurco/LocalRadioFun)"

dl() { # dl <url> <destination>
  local url="$1" dest="$2"
  if [ -s "$dest" ]; then
    echo "  ok (already there): $dest"
    return 0
  fi
  mkdir -p "$(dirname "$dest")"
  echo "  downloading: $dest"
  curl -fsSL --retry 3 --retry-delay 2 -A "$UA" --max-time 240 -o "$dest.part" "$url"
  mv "$dest.part" "$dest"
}

archive_url() { # archive_url <identifier> -> URL of the first .mp3 (>200 KB)
  curl -fsSL --retry 3 -A "$UA" --max-time 60 "https://archive.org/metadata/$1" | python3 -c '
import json, sys
j = json.load(sys.stdin)
mid = j["metadata"]["identifier"]
for f in j.get("files", []):
    n = f.get("name", "")
    try:
        size = int(f.get("size") or 0)
    except ValueError:
        size = 0
    if n.lower().endswith(".mp3") and size > 200000:
        print("https://archive.org/download/%s/%s" % (mid, n.replace(" ", "%20")))
        break
'
}

echo "==> Electronic (SoundHelix, CC-BY 3.0 — Thomas Schürger)"
for i in 1 2 3; do
  dl "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-$i.mp3" \
     "$OUT/Eletronica/Thomas Schurger - SoundHelix Song $i.mp3"
done

echo "==> Classical (78 rpm, Internet Archive)"
dl "$(archive_url edison-52396_01_18702)" \
   "$OUT/Classico/Alexander Drasein - Les Millions d Arlequin Serenade.mp3"
dl "$(archive_url edison-52421_01_18785)" \
   "$OUT/Classico/Murray Kellner Ensemble - The Roses Honeymoon.mp3"

echo "==> Jazz (78 rpm, Internet Archive)"
dl "$(archive_url 1-sidney-bechet-circle-seven-i-got-rhythm-cupol-4437-1949)" \
   "$OUT/Jazz/Sidney Bechet - I Got Rhythm.mp3"

echo
echo "Test library in: $OUT"
find "$OUT" -type f -name '*.mp3' -printf '  %s bytes  %p\n' | sort -k3
