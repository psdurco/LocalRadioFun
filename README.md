<div align="center">

<img src="docs/logo.svg" alt="LRF — Local Radio Fun" width="720">

# LRF — Local Radio Fun

**Your radio. Your home. Your playlist.**

A complete private radio station in a single Android APK (TV Box or tablet):
launcher, playlist engine, local HTTP server, multilingual web client, DJ
mode with scheduled playlists, spoken time announcements, volume normalizer,
one-click developer mode and one-click static IP — designed for a device
connected to a low-power FM transmitter.

[![Android](https://img.shields.io/badge/Android-5.0%2B-3DDC84?logo=android&logoColor=white)](#requirements)
[![Version](https://img.shields.io/badge/version-0.12.0-FFB020)](#download)
[![APK size](https://img.shields.io/badge/APK-~0.6%20MB-FFB020)](#download)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![Author](https://img.shields.io/badge/author-Paulo%20S.%20Durço-FFB020)](https://github.com/psdurco)

</div>

---

## Why LRF exists

Some spaces are too large for smart speakers: a big house, a farm, a
warehouse, an office, a workshop. You want **your** music playing everywhere,
on **any** FM radio — the old stereo in the living room, the kitchen radio, the
portable radio on the table, the car radio parked in the garage — without
buying Bluetooth or Wi-Fi speakers, without pairing, without depending on the
internet or on a streaming service.

**LRF is a private, 100% indoor broadcast for large environments.** Plug an
Android TV Box or tablet to a low-power FM transmitter (this project has been
used at **108.0 MHz**), pick any radio nearby and your station is on the air.
Anyone in the house can manage the queue, the schedule and the spoken time
from their own phone by reading the QR Code on the TV screen.

**Low power, indoors, legal:** LRF is meant for personal, non-commercial
broadcast inside a private property at the lowest power that covers the
intended area. Radio spectrum rules vary by country. **You are responsible for
checking and following the legislation in force where you live.** LRF does not
amplify, transmit or bypass any legal limit: the transmitter is a separate
piece of hardware and its output is set by you. If local rules do not allow
even very low-power indoor FM broadcasting without a licence, use LRF as a
local player and web playlist instead.

## What LRF does

1. **Launcher and boot service** — installs as an Android launcher (TV Box or
   tablet), starts at boot, asks for the required permissions and **turns off
   Bluetooth** so the device next to the transmitter stays clean.
2. **QR Code on the TV** — when online, the screen shows the station address
   (`http://<device-ip>:8090`) as a QR Code. When login is enabled, the QR
   also carries the user and password so the phone opens the client already
   authenticated.
3. **Multilingual by design** — the APK follows the Android system language
   and the HTML client follows the browser language (English and Portuguese
   built in). Project documentation is kept in English.
4. **MP3 library on any volume** — indexes `.mp3` files recursively on
   internal storage, SD card and external SSD/USB; the folder hierarchy is the
   library navigation (genres, artists, albums, `Musicas`, `Vinhetas`, effects
   — any folder name works).
5. **Web client served by the APK** — HTML5 + CSS3 + JavaScript, no external
   libraries, fully offline. Card order: **Add music**, **Now playing**,
   **Playlist**; plus the **DJ** tab when DJ mode is enabled. The footer shows
   the app version (`v0.13.1`) together with the project credits.
6. **Dj name and queue** — the visitor types a name (saved in the browser);
   every queued song carries the DJ name (`<song> - DJ <name>`). Songs are
   appended to the FIFO queue; the playlist has **no removal** (each song
   leaves the queue when it starts). Random picks show `DJ LRFun`.
7. **Gap-less playback** — two `MediaPlayer`s: **30 seconds** before the end,
   if the queue is empty a random MP3 (never repeating the current one) is
   inserted into the playlist (`DJ LRFun`); **10 seconds** before the end the
   next file (header/index) is opened and prepared; **1 second** before the
   end the prepared track starts playing with a **crossfade** (fade-in on the
   new track, fade-out on the current one), keeping the loudness
   normalization. On completion the prepared player is promoted (measured
   player switch: 1–2 ms) — no silence between songs, jingles or effects.
8. **Random mode without repeats** — with an empty queue, the random pick is
   inserted into the playlist 30 seconds before the end, so the playlist always
   shows the next song before it starts (web client shows a `sorteio` /
   `random pick` badge and a toast). The draw uses an **in-memory list (shuffle
   bag)** built from the eligible songs: the library folder when one is
   configured, otherwise the whole library. Each pick is **removed from the
   list**, so every song plays before any song repeats; when only one song is
   left there is no draw — that last song is queued and the list is rebuilt
   from the folder, starting a full library cycle. The list is built at app
   start and rebuilt on demand (**Refresh library** on the web DJ tab /
   `POST /api/rescan`), **without interrupting playback**. A **skip** (`>>`)
   button on the web jumps to the next song or starts a random pick when the
   queue is empty. The random draw can be **restricted to one library folder**
   (web DJ tab → **Music folder (random pick)**, `POST /api/settings
   {"musicFolder":...}`): jingles, effects and any other folder stay out of
   the draw, while search, DJ mode and manual **+ Add** keep using the whole
   library.
9. **Persistent playlists and playback resume** — DJ playlists are stored in
   the app's private storage; the current song, its position and the queue are
   checkpointed continuously. After an APK restart or a TV Box/Android reboot,
   LRF resumes the last song and queue/list from where it stopped, without
   duplicating scheduled items.
10. **DJ mode (scheduled playlists)** — create, edit, delete, export and
    import named playlists with a daily **start time only** (`HH:MM`): the
    playlist is punctual (it fires at the scheduled minute, to the second),
    interrupts whatever is playing (including another scheduled playlist) by
    inserting its songs into the queue, and ends when its own songs finish.
    When no playlist is scheduled, the radio follows random mode. The web DJ
    tab also holds the **Radio, voice, jingles and volume** card: device
    volume slider, spoken-time controls, the folder/file pickers (music
    folder for the random pick, jingles folder, hour files folder, time
    jingle — all using the same folder-browsing layout as the playlist
    search) and the morning/afternoon/evening jingle pickers.
    The playlist editor lists the library **folders** (music, jingles,
    effects), supports search, and a selected track becomes **disabled
    ("Added")** so it cannot be repeated in the same playlist; removing it
    makes it selectable again.
11. **Spoken time** — optional announcements every 1–120 minutes (presets
    10/15/30/60 min), configured in the web **DJ mode** tab (checkbox,
    interval, hour files folder, jingles folder, **Time jingle (beep)**, the
    morning/afternoon/evening greeting jingles and the **Jingle after the
    time** toggle). **Chain**: (1) the **Time jingle (beep)** (e.g.
    `Vinhetas/Hora Certa/Hora certa.mp3`) → (2) the **greeting jingle** of
    the period, when configured → (3) the **hour** and → (4) when **Jingle
    after the time** is on, a **random jingle from the jingles folder** drawn
    **while the hour is being spoken** and already prepared so it starts right
    after the hour with no gap (toggle off: nothing after the hour).
    **Hour files first**: a configured hour files folder with
    `HH_MM.wav`/`HH_MM.mp3` plays that file and **no TTS is used** — the
    complete pack has **192 files** (`HH_00` … e.g. `00_00.wav`
    "Meia-noite!", `14_00.wav` "Duas horas!", plus `HH_10`, `HH_15`,
    `HH_20`, `HH_30`, `HH_40`, `HH_45`, `HH_50` "<Hora> e <minutos>
    minutos!"), covering **every slot of the 10/15/30/60-minute presets**;
    missing files fall back to the device TTS (initialized on demand),
    following the device timezone and locale. The announcement is
    mixed on top of the music: **music ducked to 15%**, **hour file / TTS /
    jingles at 80%**, with fades; beep, greeting and hour are **pre-loaded in
    their own players** (15 s before the slot and again as soon as the
    previous announcement ends), so the radio never goes silent. Requires a
    local TTS engine only when hour files are missing (eSpeak NG works
    offline; setup below).
12. **Uniform loudness** — `VolumeNormalizer` measures the RMS level of each
    MP3/WAV and brings music, jingles and TTS voice to the same target
    (-16 dBFS), using pre-gain and `LoudnessEnhancer` when a boost is needed.
13. **Device volume from the phone** — a volume slider in the web **DJ mode**
    tab controls the Android media volume of the radio device through
    `AudioManager`; also exposed as `POST /api/volume`.
14. **Optional login** — enabled in the APK Settings: fixed users `Local`,
    `Radio` or `Fun` with a random 8-character letter+digit token. `/api/*`
    requires HTTP Basic auth; the page itself stays public to show the login
    overlay; the QR Code embeds the credentials (`?u=...&p=...`).
15. **TV settings and tools** — a **Settings** button next to the QR Code
    opens: Login, Spoken-time greeting jingles, DJ mode, **Android Conf**
    (opens Android settings even when LRF is the launcher), **Developer mode**
    (one click: Developer options, USB debugging and ADB over network on port
    5555, persisted and re-applied at boot) and **Fix IP** (shows the current
    IP and saves that current IPv4/prefix/gateway/DNS as a static IP for
    Ethernet and Wi-Fi; falls back to DHCP when not possible).
16. **Remote/mouse navigation** — focus ring on buttons and dialog controls,
    D-pad arrows/OK and mouse/touch work on the TV screen.
17. **Cable-only / Wi-Fi options** — works on Ethernet or Wi-Fi; a
    "Cable only" checkbox ignores Wi-Fi (and turns it off where Android allows
    it). On Android 10+ the Wi-Fi radio toggle is restricted by the platform;
    the APK reports it and the setup script can disable Wi-Fi over adb.

## Screenshots

| TV / device main screen | Web client (desktop) |
|---|---|
| ![Main screen](docs/screenshots/03-main-tv.png) | ![Web interface](docs/screenshots/04-web-desktop.png) |

| DJ mode: playlists, radio, voice, jingles and volume | DJ playlist editor (start only, folders, Added) |
|---|---|
| ![DJ mode](docs/screenshots/08-web-dj.png) | ![DJ playlist editor](docs/screenshots/09-web-dj-editor.png) |

| Folder/file picker (same flow as the playlist search) |
|---|
| ![Folder picker](docs/screenshots/10-web-folder-picker.png) |

| Settings (login, jingles, DJ mode) | Settings tools (developer mode, Fix IP) |
|---|---|
| ![Settings](docs/screenshots/06-settings.png) | ![Settings tools](docs/screenshots/07-settings-tools.png) |

| Web client (phone) | Permission overlay |
|---|---|
| ![Mobile web](docs/screenshots/05-web-mobile.png) | ![Permission overlay](docs/screenshots/01-permission.png) |

| Android permission dialog |
|---|
| ![Permission dialog](docs/screenshots/02-permission-dialog.png) |

## How it works

```
┌────────────────────────── LRF APK (pure Java, no AndroidX) ───────────────────────────────┐
│                                                                                            │
│  MainActivity (launcher + settings)          RadioService (foreground, START_STICKY)       │
│   ├─ logo, status, now playing, queue         ├─ PlaybackEngine                             │
│   ├─ QR Code (ZXing) with URL/credentials     │   ├─ current MediaPlayer                    │
│   ├─ Settings dialog: login, jingles, DJ,     │   ├─ next MediaPlayer (pre-load 10 s ahead) │
│   │  Android Conf, Developer mode, Fix IP     │   ├─ FIFO queue + random pick + snapshot    │
│   └─ D-pad / mouse focus navigation           │   └─ VolumeNormalizer + ducking             │
│                                               ├─ Library (MP3 index, browse/search)        │
│  BootReceiver (BOOT_COMPLETED)                ├─ DjManager (scheduled playlists)           │
│   └─ starts the service + screen              ├─ TimeAnnouncer (spokens slots + jingles)   │
│                                               ├─ HttpServer (ServerSocket :8090 + auth)    │
│  DevMode / NetworkFixer (root helpers)        ├─ BluetoothOff / WifiOff / NetUtil          │
│   ├─ developer mode + ADB over network        └─ public_url.txt override (dev/testing)      │
│   └─ static IP (Ethernet + Wi-Fi)                                                          │
└──────────────────────────────────────────────┬─────────────────────────────────────────────┘
                                               │ HTTP (LAN; optional Basic auth on /api/*)
                         phone/tablet ─────────┘
                         GET /  → HTML5+CSS3+JS client (assets, en/pt by browser language)
                         JSON API: state, browse, search, add, skip, volume, time, DJ playlists
```

### Technical decisions

- **Pure Java, no AndroidX**: ~0.6 MB APK, runs on old TV Boxes (minSdk 21 /
  Android 5.0). Only dependency: `com.google.zxing:core` (QR Code). Build:
  AGP 8.9.2 + Gradle 8.11.1, JDK 17, compileSdk 35, targetSdk 30.
- **Gap-less playback**: `PlaybackEngine` keeps two `MediaPlayer`s:
  - `REFILL_LEAD_MS = 30000`: with 30 s or less remaining, if the queue is
    empty a random track (excluding the current one) is appended to the
    playlist (`Entry.auto`, `DJ LRFun`);
  - `PRELOAD_MS = 10000`: with 10 s or less remaining the next file is opened
    with `prepare()` (header/index read) and left ready;
  - `CROSSFADE_LEAD_MS = 1000`: with 1 s remaining the next track starts
    (`fade-in` 300 ms) while the current one fades out (900 ms), with the
    normalizer gain applied to both players; on `onCompletion` the prepared
    player is promoted and the old one released. Diagnostic logs:
    `sorteio adicionado a playlist`, `preload`, `crossfade`,
    `troca (preload)`, `troca executada em N ms`.
- **Random draw without repeats (shuffle bag)**: `PlaybackEngine` keeps an
  in-memory list of the eligible songs (the configured music folder, or the
  whole library when none is set). Each `pickRandom` takes one song out of the
  list and removes it, so all songs play before any repeat; when only one song
  is left it is used without drawing and the list is rebuilt from the library
  (full cycle). The list is built at start (`lista em memoria montada
  (inicio)`), rebuilt when the eligible total changes (library re-scan) or on
  demand (`refreshRandomBag()` — `POST /api/rescan` / web **Refresh library**),
  and the remaining count is exposed as `randomRemaining` in `/api/state`
  (diagnostic logs: `sorteio: ... (restam N de M na lista em memoria)`,
  `sorteio: ultima faixa da lista em memoria ... remontando a lista`). The
  same bag logic applies to the **after-hour jingles** in `TimeAnnouncer`
  (`jingleBag`, `afterRemaining`, rebuilt from the jingles folder when the
  last drawable jingle is drawn).
- **Queue and skip**: `POST /api/add` is the only way to add songs from the
  radio page; there is no remove endpoint. The current song leaves the queue
  (FIFO) when it starts; `POST /api/skip` (web `>>` button) skips the current
  song and starts the queue head, or — if the queue is empty — picks a random
  track (excluding the current), appends it to the queue (`DJ LRFun`) and
  starts it. Each queue entry stores the DJ name.
- **Playback snapshot**: `playback_state.json` in the app's private files
  directory stores the current track id, DJ, position (ms) and queue (id, DJ,
  auto), checkpointed every 2 s and on start/pause/resume/queue changes. On
  start the snapshot is restored after the library scan; the saved position is
  applied with `seekTo` and the queue is restored in order. Missing files are
  skipped gracefully.
- **DJ manager**: playlists are stored in `dj_playlists.json` (private app
  storage) with name, start (`HH:MM`), a per-day `fired` marker and items.
  Each start is scheduled at the exact millisecond (`Handler.postDelayed`);
  a 15 s ticker is the fallback and detects playlists restored from the
  snapshot. When a playlist fires it removes queued auto/planned items,
  prepends its songs to the queue and advances immediately (interrupting the
  current track, including another playlist); the playlist ends with its last
  song. Import/export use plain text; save/import deduplicate by library id.
  `.txt` with `nome:`/`name:`, `inicio:`/`start:` and one track per line
  (legacy `fim:`/`end:` lines are ignored).
- **Time announcer**: hour source is an **hour files folder**: `HH_MM.wav` or
  `HH_MM.mp3` (e.g. `00_00.wav` "Meia-noite!", `14_00.wav`, `18_10.wav`
  "Seis horas e dez minutos!") is loaded and played when present, in its own
  pre-loaded `MediaPlayer`; **no TTS is initialized or used** in that case.
  The complete pack has 192 files (`:00`, `:10`, `:15`, `:20`, `:30`, `:40`,
  `:45`, `:50` for all 24 hours) covering every slot of the 10/15/30/60 min
  presets. Only when the file for the slot is
  missing LRF falls back to `TextToSpeech.synthesizeToFile` (system engine,
  device locale/timezone), which writes small WAV slots under `files/time/`
  and reuses them. Greeting by period of day; pitch/rate vary gently by period
  and slot; in Portuguese uses Brazilian 12-hour spoken style ("São 11 horas e
  7 minutos"). Chain: **Time jingle (beep)** (e.g. `Hora certa.mp3`) → greeting
  jingle per period (morning 5–11, afternoon 12–17, evening 18–4), when set →
  hour file/TTS → when **Jingle after the time** is on, a random jingle from
  the jingles folder. **Everything is pre-loaded before the announcement
  starts** (the jingle after is drawn at pre-load; normalizer gains are
  measured in a background thread), and each part starts **1 s before the end
  of the current one** (crossfade: fade-out on the current, 300 ms fade-in on
  the next; short hour files keep 350 ms solo) — no gaps between beep,
  greeting, hour and jingle. **Except for the hour itself**: transitions to or
  from the hour part (WAV/MP3 hour file or TTS) have **no crossfade** — the
  previous part ends completely before the hour starts and the hour plays to
  its very end before the jingle after begins, so the spoken time is never cut
  or overlapped. The music duck (15%) is released as soon as the
  last part begins its fade-out, so the music comes back while the jingle
  fades out. Parts run normalized at **80% volume**; `PlaybackEngine.setDucked`
  drops the music to **15%**. Graceful fallback when no TTS engine/language
  exists (`ttsUnavailable` in `/api/state`, only relevant when no hour file is
  present).
- **Volume normalizer**: `VolumeNormalizer` measures RMS dBFS (three 4 s
  windows via `MediaExtractor`/`MediaCodec` for MP3, direct PCM read for WAV),
  targets -16 dBFS and caches results by id+size. Attenuation goes into
  `MediaPlayer` volume; boost uses `LoudnessEnhancer` (up to +12 dB). Applied
  to current/prepared songs and to TTS/jingles.
- **Two library sources**: `allfiles` (with `MANAGE_EXTERNAL_STORAGE`, walks
  `File` roots internal + `/storage/*` volumes) and `mediastore` (with
  `READ_EXTERNAL_STORAGE` / `READ_MEDIA_AUDIO`, queries audio `MediaStore` and
  plays `content://` URIs). Android TV lacks the "all files access" screen, so
  the app detects it and falls back to the media permission dialog.
- **Security**: library ids (`rootId/relative/path.mp3`) are resolved only if
  they exist in the scanned index; `..` and unknown ids are rejected; nothing
  is deleted. Login is optional and only protects `/api/*` with Basic auth.
- **Launcher and boot**: `MAIN + HOME + DEFAULT`, `MAIN + LAUNCHER + DEFAULT`
  and `LEANBACK_LAUNCHER` filters; `BootReceiver` starts the service and the
  activity at boot. On devices whose stock launcher insists on staying, see
  the setup section below. On rooted boxes whose firmware resets HOME at every
  boot, `RadioService` re-applies the LRF HOME role at start (via `su`).
- **Developer mode / Fix IP helpers**: `DevMode` runs root shell commands or
  falls back to `Settings.Global` with `WRITE_SECURE_SETTINGS`; `NetworkFixer`
  collects current IPv4/prefix/gateway/DNS via `ConnectivityManager` and writes
  `EthernetConfigStore`/`WifiConfigStore` formats under root, never touching
  the network when it cannot write (DHCP stays in charge).
- **Languages**: `values/` (English default) and `values-pt/` (Portuguese)
  follow the Android system language; `app.js` picks `pt`/`en` from
  `navigator.language` for the web client.

## Download

Ready-to-use APKs are committed in this repository:

- [`apk/LRF-v0.12.0-release.apk`](apk/LRF-v0.12.0-release.apk) — release build,
  signed with the project release key.
- [`apk/LRF-v0.12.0-debug.apk`](apk/LRF-v0.12.0-debug.apk) — debug build for
  tests and sideload experiments.
- [`apk/SHA256SUMS`](apk/SHA256SUMS) — checksums of both APKs.

Older builds are available in the [Releases](../../releases) section.

Build it yourself:

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/Android/Sdk
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # needs keystore.properties (see Signing)
```

### Signing

`keystore.properties` at the project root (outside git, already ignored):

```properties
storeFile=keystore/lrf-release.jks
storePassword=...
keyAlias=lrf
keyPassword=...
```

Without this file the release build is unsigned. Keep the keystore and its
password safe: Android only accepts an update signed with the same key. The
keystore and passwords are **not** committed.

## Installing on a TV Box / tablet

### 1. Permissions (the app asks on first run)

| Permission | Why | How it is requested |
|---|---|---|
| Files access (`MANAGE_EXTERNAL_STORAGE`) or media (`READ_EXTERNAL_STORAGE` / `READ_MEDIA_AUDIO`) | read the MP3 library (internal, SD, SSD) | "all files access" screen (Android 11+) or media permission dialog (Android TV / Android 13+) |
| Bluetooth (`BLUETOOTH_CONNECT` on Android 12+) | turn Bluetooth off at start | system dialog |
| Notifications (Android 13+) | foreground service notification | optional, asked together with Bluetooth |
| Wi-Fi state (`CHANGE_WIFI_STATE`) | cable-only mode / Wi-Fi status | normal permission at install |

`RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`,
`FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `INTERNET`, `ACCESS_NETWORK_STATE` and
`WRITE_SECURE_SETTINGS` (used only by the Settings tools when granted) are
declared in the manifest.

### 2. Music library

```
<Storage>/                (internal, SD card or external SSD/USB — any name)
├── Musicas/
│   ├── Anos 80/a-ha - Take on Me.mp3
│   ├── Anos 90/Cyndi Lauper - Time After Time.mp3
│   └── MPB/Amor I Love You - Marisa Monte.mp3
└── Vinhetas/
    ├── Bom dia.mp3
    ├── Boa tarde.mp3
    ├── Boa noite.mp3
    └── Neutras/Vinheta neutra 1.mp3
```

- Only **`.MP3`** files are indexed. File name = title/artist information
  shown on the screen and web client.
- Folders are genres, artists, albums, jingles or effects — the same folders
  appear in the folder browser of the web client and of the DJ playlist editor.
- Library is re-indexed automatically (every 60 s, on volume mount) or with
  the **Refresh** button (`POST /api/rescan`).
- Personal music/playlists are **not** part of the Git repository: `*.mp3`,
  `playlist/` and `test-music/` are ignored.

### 3. Making LRF the launcher and starting at boot

```bash
# installs, grants permissions, sets as home and (Android 12+) grants the HOME role
tools/tvbox_setup.sh apk/LRF-v0.12.0-release.apk
# on Android 10+ add --wifi-off to also run `adb shell svc wifi disable`
tools/tvbox_setup.sh apk/LRF-v0.12.0-release.apk --wifi-off
```

The script runs:

```bash
adb install -r <apk>
adb shell appops set  br.com.psdurco.localradiofun MANAGE_EXTERNAL_STORAGE allow   # optional
adb shell pm grant    br.com.psdurco.localradiofun android.permission.READ_EXTERNAL_STORAGE
adb shell cmd package set-home-activity br.com.psdurco.localradiofun/.MainActivity
adb shell cmd role add-role-holder android.app.role.HOME br.com.psdurco.localradiofun
```

**Android TV / Google TV:** the Google launcher keeps priority and stays as
home even with the role granted. On these devices, disable the stock launcher
(reversible) so LRF takes its place, without uninstalling any app:

```bash
adb shell pm disable-user --user 0 com.google.android.tvlauncher
# to undo: adb shell pm enable com.google.android.tvlauncher
```

**Rooted TV boxes whose firmware resets HOME at every boot:** keep all stock
APKs installed; LRF started at boot re-applies its HOME role from
`RadioService` (via `su`). If the firmware has an autorun package setting
(e.g. `persist.autorun.app`), pointing it to
`br.com.psdurco.localradiofun` also makes the TV Box open LRF on boot instead
of another app. The **Android Conf** button in LRF Settings guarantees access
to Android settings even when LRF is the home screen.

**Installing from an SD card without ADB:** `tools/tvbox_install_from_sd.sh`
prepares a mounted SD card with the latest release APK, `Musicas/` and
`Vinhetas/`, hiding an old library under `.lrf_legacy_playlist`; if ADB is
reachable it installs and rescans automatically.

### 4. Testing on an emulator (NAT traversal)

The Android emulator sits behind a NAT and its guest address is not reachable
from the LAN. For a phone on the same network to open the page during emulator
tests, forward the port and bridge it on the host:

```bash
adb forward tcp:8090 tcp:8090
python3 tools/lan_bridge.py 8089 8090 &     # 0.0.0.0:8089 -> 127.0.0.1:8090 (host)
# make the on-screen QR point to the host address (development hook):
adb shell am force-stop br.com.psdurco.localradiofun
adb shell am start -n br.com.psdurco.localradiofun/.MainActivity \
  --es public_url http://<HOST-LAN-IP>:8089
```

If the host firewall (`ufw`) is enabled, allow the port:
`sudo ufw allow 8089/tcp`. On a real device none of this is needed: the QR
uses the device's own LAN address (documentation examples use RFC 5737
`192.0.2.x` addresses, never real/emulator IPs).

## Web client (phone/tablet)

The client is served entirely by the APK. It detects the browser language
(`pt`/`en`), stores the DJ name in `localStorage`, and shows a dark responsive
layout tested from 320 px to 1920 px wide (single column below 880 px).

- **Add music** (first card): Name field (required, remembered), folder
  browsing with MP3 counts per folder, **search** by folder or song name, and
  `+ Add` to append to the queue with the DJ name. The library shows every root
  volume found by the APK.
- **Now playing**: title with DJ, folder/genre, progress bar/time and the skip
  `>>` button.
- **Playlist**: upcoming queue (no removal; each song leaves the queue when it
  starts).
- **DJ** tab (shown when DJ mode is enabled): scheduled playlists, the
  **Radio, voice, jingles and volume** card (spoken time checkbox + interval,
  **Jingle after the time** toggle, device volume slider, and the
  folder/file pickers — music folder for the random pick, jingles folder, hour
  files folder and time jingle — plus the good morning / good afternoon /
  good evening jingle pickers), playlist editor and import. Every picker uses
  the **same folder-browsing flow as the playlist search** (breadcrumbs,
  folder rows with MP3/WAV counts, song rows, search box, **Use this folder**
  and **Clear**).
- **Refresh** re-indexes the library. Footer shows the app version (e.g.
  `· v0.12.0`) together with the author links.

### DJ mode — how to use

1. On the TV, open **Settings** and make sure **Enable DJ mode** is checked
   (enabled by default). The **DJ mode** tab appears on the web client, and
   the track search is extended to every library folder (music, jingles,
   effects). With DJ mode off, search is restricted to `Musicas`/`Music` when
   that folder exists.
2. **Refresh the library (new MP3 files)** — after copying songs to the SD
   card / USB drive, tap **Refresh library** at the top of the **DJ mode** tab:
   the app re-indexes the storage, rebuilds the random lists (songs and
   jingles) and **keeps playing** without interruption (same as
   `POST /api/rescan`). The button shows the library size and how many songs
   are left in the current draw cycle.
3. On the phone, open the **DJ mode** tab and tap **+ New playlist**. Give it a
   name and a **Start** time (`HH:MM`, daily). There is no end time: the
   playlist ends when its own songs finish. At the scheduled minute the
   playlist is punctual — it enters the queue, interrupts the program in
   progress (even another scheduled playlist) and plays its songs in order.
4. **Folders (music & jingles)**: browse from Library → Internal storage (or
   SD/USB) → `Musicas` / `Vinhetas` → subfolders; the breadcrumb navigates
   back. The track list also has **Search song**.
5. Tap **+ Add** on a track. It is appended to **Playlist songs** and its
   button changes to **Added** (disabled) in both the folder list and search
   results — the same track cannot be selected twice. **Remove** takes it out
   of the playlist and makes it selectable again.
6. **Save playlist** stores it; if the current minute is the start time, the
   playlist is queued immediately. **Queue now** on an existing playlist
   enqueues it on demand. **Edit**, **Delete**, **Export** (plain text) and
   **Import** (paste text or choose a `.txt` file) are available on the
   playlist list.
7. When the playlist's songs finish, the station returns to random mode (or
   to the next queued item) automatically. Playlists persist in the app's
   private storage; the active queue and track position are restored after an
   APK restart or a TV Box reboot.

Plain-text format for import/export:

```
nome: Friday Night Rock
inicio: 18:00
a-ha - Take on Me.mp3
Alphaville - Forever Young.mp3
```

(`name:` and `start:` are also accepted; legacy `fim:`/`end:` lines are
ignored — each following non-empty line is matched against the library by
path, file name or title.)

### Spoken time — how to use and TTS setup

1. On the web client **DJ mode** tab → **Radio, voice, jingles and volume**,
   enable **Announce time** and pick an interval (10/15/30/60 min); scripts can
   use `POST /api/time {"enabled":true,"interval":10}` (1–120 min).
2. **Hour files folder** (optional): choose a library folder containing
   `HH_MM.wav` or `HH_MM.mp3` files (24-hour clock, e.g. `14_00.wav` for 14:00;
   WAV has preference over MP3). When the file for the slot exists it is played
   and **the TTS engine is not initialized/used**. Only when the file is
   missing LRF falls back to the device TTS. The picker accepts folders that
   only contain `.wav` files (the folder row shows `0 MP3 · N WAV`).
   **Complete pack for all intervals**: 192 files — every hour at `:00`
   (`00_00.wav` "Meia-noite!", `01_00.wav` "Uma hora!", `12_00.wav`
   "Meio-dia!", …) plus `:10`, `:15`, `:20`, `:30`, `:40`, `:45` and `:50`
   (`<Hora> e <minutos> minutos!`, e.g. `18_10.wav` "Seis horas e dez
   minutos!", `00_15.wav` "Meia-noite e quinze minutos!"). This covers every
   slot of the **10, 15, 30 and 60 min** presets, so with the pack installed
   the announcements never use TTS.
3. In the same card set the **Jingles folder** (library folder, subfolders
   included, e.g. `Vinhetas`), choose the **Time jingle (beep)** (e.g.
   `Vinhetas/Hora Certa/Hora certa.mp3` — it plays first, before the greeting
   and the hour) and one MP3 per period — **Good morning**, **Good afternoon**,
   **Good evening**. With a greeting jingle set, the hour voice/file plays
   right after it; without a greeting jingle the TTS speaks a greeting plus
   the hours ("Good evening! The time is 6:07 PM!" / "Boa noite! São 6 horas e
   7 minutos!").
4. **Jingle after the time**: with the toggle on, the app draws a **random
   jingle from the jingles folder** (never repeating the beep or the greeting
   jingle) and **pre-loads it before the announcement starts**, so it enters
   right after the hour with no gap (a 1 s crossfade). With the toggle off,
   nothing plays after the hour.
5. **Mix levels and timing**: the announcement runs on top of the music with
   fades — **music at 15%** and **hour file / TTS / jingles at 80%** (plus the
   loudness normalizer). Everything (beep, greeting, hour, jingle after) is
   drawn, gain-measured (in a background thread) and prepared in its own
   `MediaPlayer` **15 s before the slot and again right after the previous
   announcement ends**, so nothing blocks playback at the slot. Each part
   starts **1 s before the end of the current one** (short hour files keep at
   least 350 ms solo), with fade-out of the current and fade-in of the next;
   the music duck is released as soon as the last part starts its fade-out.
   The greeting jingle options also exist on the TV under **Settings → Spoken
   time — greeting jingles**.
6. **TTS engine dependency** (only when no hour file exists): Android needs a
   Text-to-Speech engine installed. Many TV boxes ship without one (LRF shows
   "No speech engine on this device" / `ttsUnavailable: true`). Install
   **eSpeak NG** (F-Droid package `com.reecedunn.espeak`, 1.52.0, works offline
   on ARM/x86) and set it as the default engine:
   - On the TV: **Settings → Android Conf → Accessibility → Text-to-speech
     output** → choose **eSpeak NG** as preferred engine; open the eSpeak NG
     app once so it extracts its voice data. In eSpeak NG settings →
     **Voice variant**, choose `Female` and one of the variants (Variant 3 =
     `f3`, a higher, delicate female voice — recommended for a lively radio
     hour announcement).
   - Over adb: `adb shell settings put secure tts_default_synth
     com.reecedunn.espeak` (and grant
     `android.permission.WRITE_SECURE_SETTINGS` to LRF if you want the
     Settings button to run without root).
7. At the slot boundary LRF plays the chain (Time jingle beep → greeting
   jingle → hour file / TTS → jingle after the time when enabled) over the
   ducked music and immediately pre-loads the next slot. `POST /api/state`
   reports the `time` object: `enabled`,
   `interval`, `next`, `nextReady`, `nextSource` (`folder` / `tts_cache` /
   `tts`), `nextFile`, `last`, `ttsReady`, `ttsUnavailable`, `zone`, `locale`,
   `dir`, `jingleFolder`, `hourFolder`, `hourFiles`, `jingleAfter`,
   `jingleHora`, `afterCandidates`, `vinhetas`.

### TV Settings — how to use

Open **Settings** (button under the QR Code; reachable with mouse or D-pad:
focus ring → OK/Enter). The dialog is scrollable and works with the remote:

- **Login (user and password)** — enable login, pick/see the user (`Local`,
  `Radio`, `Fun`), generate a new random 8-character password. The QR Code
  updates with `?u=...&p=...`; the web client shows a login overlay when needed.
- **Spoken time — greeting jingles** — choose one MP3 per period.
- **DJ mode** — toggle the DJ tab and the extended folder search (default on).
- **Android Conf** — opens the Android settings app (useful because LRF is the
  launcher and hides the normal settings icon).
- **Enable developer mode (USB + network ADB)** — one click enables Developer
  options, USB debugging, stay-awake, `mtp,adb` USB and ADB over network on
  port 5555; restarts `adbd`; shows a toast/status with the active network
  (interface, SSID when readable and IP). The setting is remembered and
  re-applied automatically when the service starts at boot. Requires root
  (`su`) or `WRITE_SECURE_SETTINGS`; otherwise it shows a clear error toast.
- **Fix IP** — displays **Current IP** right below the button (Ethernet/Wi-Fi
  and IP). One click reads the current IPv4/prefix/gateway/DNS from
  `ConnectivityManager` and saves them as persistent static configuration:
  - Ethernet: `/data/misc/ethernet/ipconfig.txt` (IpConfigStore v3, keys `0`
    and `eth0`);
  - Wi-Fi: the `<IpConfiguration>` block of the connected network in
    `WifiConfigStore.xml`.
  When the device is already static it confirms the active static IPs; when
  changing from DHCP it reports that a restart is needed to apply. If writing
  is not possible (no root / no permission / no active IPv4), it leaves the
  interface untouched and reports that DHCP is kept. Requires root in the
  current implementation.

### Remote control and mouse on the TV

- Focusable buttons show a white focus ring (`button_amber.xml` /
  `button_ghost.xml`); the Settings button starts focused and `onKeyDown`
  recovers focus after touch/mouse mode.
- D-pad arrows move between dialog controls (the `ScrollView` follows the
  focused control), OK/Enter activates buttons/checkboxes/spinners; Back
  closes the dialog. Mouse click/tap works everywhere.

## HTTP API

All routes are served by `HttpServer` (raw `ServerSocket`, port 8090 with
fallback 8090–8099). When login is enabled, `/api/*` requires HTTP Basic auth
(`401` + `WWW-Authenticate: Basic realm="LRF"`); static files (`/`, `/app.js`,
`/app.css`, `/logo.png`, `/icons/...`) stay public so the login overlay can
load.

| Method | Route | Description |
|---|---|---|
| GET | `/` | HTML5 + CSS3 + JS client |
| GET | `/app.css`, `/app.js`, `/logo.png` | static assets |
| GET | `/icons/skip-next.svg` | offline skip icon (`image/svg+xml`; 404 otherwise) |
| GET | `/api/state` | now playing, queue, library, net, wifi, auth, dj, volume, time, musicFolder, randomPool, randomRemaining |
| GET | `/api/browse?path=` | folders and tracks of a path (`""` = roots); folders also carry `wav` (count of `.wav` files) |
| GET | `/api/search?q=` | folders and tracks matching query (accent/case insensitive) |
| POST | `/api/add` `{"id":"...","dj":"name"}` | append track to the queue (`dj` required, ≤24 chars) |
| POST | `/api/rescan` | re-index the library and rebuild the in-memory shuffle lists (songs and jingles) without stopping playback |
| POST | `/api/wifi` `{"onlyCable":true}` | cable-only mode: ignore Wi-Fi (and disable where allowed) |
| POST | `/api/skip` | skip current song (queue head or random appended) |
| POST | `/api/time` `{"enabled":true,"interval":10}` | spoken time: switch, interval (1–120 min), `jingleFolder`, `hourFolder`, `jingleAfter` (bool), `jingleHora` (track id), `vinhetas` (`dia`/`tarde`/`noite`) |
| POST | `/api/settings` `{"musicFolder":"internal/Musicas"}` | folder used by the random pick (`""` = whole library; errors `bad_folder`) |
| POST | `/api/volume` `{"level":12}` | Android media volume (`0..max`) |
| POST | `/api/playnow` `{"dj":"..."}` | play a random track immediately, then resume normal programming (`dj` optional) |
| GET | `/api/dj/list` | list DJ playlists |
| POST | `/api/dj/save` | create/update playlist (`name`, `start`, `end`, `items`) |
| POST | `/api/dj/delete` `{"id":"..."}` | delete playlist |
| POST | `/api/dj/import` `{"text":"..."}` | import plain-text playlist, resolve tracks and queue if in window |
| POST | `/api/dj/export` `{"id":"..."}` | export playlist as plain text |
| POST | `/api/dj/enqueue` `{"id":"..."}` | queue a playlist now |

There is no remove route for the live queue: songs are never deleted from the
queue (only the current song can be skipped). `/api/state` includes `net`
(`interface`, `type`, `ip`, `url`), `wifi` (`enabled`, `onlyCable`,
`canToggle`), `auth`, `dj` (`enabled`), `volume` (`level`, `max`), `time`
(see above), `musicFolder`, `randomPool` (number of tracks eligible for the
random draw), `randomRemaining` (tracks still left in the in-memory draw list;
`-1` before it is built), `version`, `current` and `queue` entries with `id`, `title`,
`folder`, `folderName`, `position`, `duration`, `dj`. The `time` object also
carries `afterRemaining` (jingles left in the after-hour draw list).

Examples (documentation address, RFC 5737):

```bash
curl http://192.0.2.10:8090/api/state
curl "http://192.0.2.10:8090/api/browse?path=internal/Musicas/Anos%2080"
curl "http://192.0.2.10:8090/api/search?q=forever"
curl -X POST -H 'Content-Type: application/json' \
     -d '{"id":"internal/Musicas/Anos 80/a-ha - Take on Me.mp3","dj":"psdurco"}' \
     http://192.0.2.10:8090/api/add
```

### `public_url.txt` (development hook)

Optional override for the QR URL (useful with emulators):
`--es public_url http://...` on the activity writes
`Android/data/br.com.psdurco.localradiofun/files/public_url.txt`; the
`RadioService` then uses that value in the QR Code, `/api/state` and the
Settings IP line. In normal use the file does not exist and the QR uses
`http://<device-ip>:8090`.

## Test library

`tools/fetch_test_music.sh` downloads a small, real test library into
`test-music/` (outside git):

| Folder | Track | Source / licence |
|---|---|---|
| `Eletronica/` | Thomas Schurger - SoundHelix Song 1..3 | [SoundHelix](https://www.soundhelix.com/) — CC-BY 3.0 (Thomas Schürger) |
| `Classico/` | Alexander Drasein - Les Millions d Arlequin Serenade; Murray Kellner Ensemble - The Roses Honeymoon | Internet Archive, 78 rpm (`edison-recordings`) |
| `Jazz/` | Sidney Bechet - I Got Rhythm | Internet Archive, 78 rpm (`satyr78rpm`) |

```bash
tools/fetch_test_music.sh
adb push test-music/. /sdcard/     # creates /sdcard/Eletronica, /sdcard/Classico, /sdcard/Jazz
```

## Testing evidence

See [`docs/TESTING.md`](docs/TESTING.md) for recorded tests on an Android TV
11 (API 30) emulator and on a real rooted TV Box: permissions flow, MediaStore
and all-files indexing, FIFO queue, 10 s pre-load timing, 1–2 ms player
switch, random mode, skip, spoken time over ducked music (hour files and TTS
fallback), jingles before and after the hour, volume normalizer, random-pick
music folder, folder/file pickers, web client / DJ playlists / folder browser
with Added disabled, login auth, D-pad/mouse focus, Android Conf, developer
mode, Fix IP (RFC 5737 examples), playlist/queue persistence and playback
resume after a full reboot.

## Repository layout

```
apk/                     committed release and debug APKs + SHA256SUMS
app/src/main/java/br/com/psdurco/localradiofun/
  MainActivity.java      launcher screen: QR, status, settings dialog, D-pad focus
  RadioService.java      foreground service: orchestrates everything, API impl.
  PlaybackEngine.java    two MediaPlayers, FIFO queue, 10 s pre-load, random, skip, snapshot/resume, duck
  TimeAnnouncer.java     spoken time: HH_MM hour files or TTS fallback, jingles before/after, pre-load, duck + fades
  DjManager.java         scheduled playlists, import/export, ticker, persistence
  VolumeNormalizer.java  RMS measurement, pre-gain + LoudnessEnhancer
  DevMode.java           one-click developer mode + HOME re-apply helpers
  NetworkFixer.java      Fix IP: static Ethernet/Wi-Fi config with DHCP fallback
  Library.java           MP3 index (allfiles | MediaStore), browse/search JSON
  HttpServer.java        HTTP server (ServerSocket) + routing + Basic auth
  QrUtil.java            QR Code (ZXing)
  NetUtil.java           LAN IP / interface selection
  BluetoothOff.java      turns Bluetooth off
  WifiOff.java           cable-only / Wi-Fi off helpers
  BootReceiver.java      BOOT_COMPLETED
  Track.java             track model
app/src/main/assets/web/ index.html, app.css, app.js, logo.png, icons/skip-next.svg
app/src/main/res/        layouts, styles, strings (EN + PT), icons, TV banner
docs/                    SVG/PNG logo, banner, screenshots, TESTING.md
tools/                   fetch_test_music.sh, lan_bridge.py, tvbox_setup.sh, tvbox_install_from_sd.sh
```

`web/icons/skip-next.svg` is the Google Material Design icon `skip_next`
(Apache License 2.0), recolored to the LRF theme; it is served offline by the
APK (`GET /icons/skip-next.svg`).

## Requirements

- Android 5.0+ (API 21). Tested on Android TV 11 (API 30) emulator and a
  rooted Android TV Box.
- A modern browser on the visiting phone/tablet (HTML5 + CSS3 + fetch).
- A local Wi-Fi/Ethernet network shared by the radio device and the phone
  scanning the QR Code.
- Optional: a low-power FM transmitter connected to the device's audio output
  (LRF plays on the normal media stream).
- Optional: eSpeak NG (or another local TTS engine) for spoken time.
- Root (`su`) or `WRITE_SECURE_SETTINGS` for the one-click **Developer mode**
  and **Fix IP** buttons (without it the app stays on DHCP and shows a warning).

## Limitations and notes

- MP3 only (`.mp3`); other formats are ignored by the library.
- The app never deletes or moves files; it only reads the library and queues
  songs. The live queue has no removal (only skip).
- `Fix IP` saves static config for the current addresses; when switching from
  DHCP a reboot is required to apply it. If the box has no root/permission,
  it keeps DHCP. Reserve the chosen IPs on your router to avoid conflicts.
- `Developer mode` needs root or `WRITE_SECURE_SETTINGS`; it restarts `adbd`
  (network ADB drops for 2–3 s) and is re-applied at boot by LRF.
- Spoken time needs a TTS engine on the device; the APK does not bundle voice
  models. eSpeak NG is the recommended offline engine; voice quality depends
  on the engine and its voice variant.
- Launcher behaviour varies by firmware. On Android TV the stock Google
  launcher may need to be disabled (reversible); on some rooted TV boxes the
  firmware resets HOME at boot and LRF re-applies its role from the service.
- Playlists and playback state live in the app's private storage; they survive
  app restarts and device reboots. No MP3 file is committed to the repository:
  `*.mp3`, `playlist/` and `test-music/` are gitignored.
- The app follows the Android system language and the web client follows the
  browser language (English and Portuguese built in; project docs in English).
- On Android 10+ apps cannot turn Wi-Fi off (platform restriction): the
  "Cable only" option ignores Wi-Fi and the setup script can disable the radio
  over adb (`svc wifi disable`). On Android 9 and older the app turns Wi-Fi off
  by itself (and again if it is re-enabled).

## Legal notice

LRF is a personal, indoor, low-power broadcast tool. It does not transmit by
itself: any RF output comes from a separate transmitter hardware that you
connect and configure. You are responsible for complying with the radio
regulations of your country and for keeping the transmission within the
allowed power and frequency limits for private, non-commercial use.

## Author

**LRF — Local Radio Fun** · Paulo S. Durço

- GitHub: [github.com/psdurco](https://github.com/psdurco)
- LinkedIn: [linkedin.com/in/psdurco](https://linkedin.com/in/psdurco)

## Licence

[MIT](LICENSE) — © Paulo S. Durço
