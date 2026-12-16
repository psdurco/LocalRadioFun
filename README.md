<div align="center">

<img src="docs/logo.svg" alt="LRF — Local Radio Fun" width="720">

# LRF — Local Radio Fun

**Your radio. Your home. Your playlist.**

An Android APK (TV Box or tablet) that turns a device connected to a low-power
FM transmitter into your own private radio station: the device is the
*launcher*, keeps your MP3 library in folders, plays it by itself and serves a
local web page where any phone on the same network queues songs by scanning a
QR Code.

[![Android](https://img.shields.io/badge/Android-5.0%2B-3DDC84?logo=android&logoColor=white)](#requirements)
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
buying a single Bluetooth or Wi-Fi speaker, without pairing, without depending
on the internet or on a streaming service.

**LRF was created to be a private, 100% indoor broadcast in very large
environments.** Plug an Android TV Box or tablet to a low-power FM transmitter
(this project has been used at **108.0 MHz**), pick any radio nearby, and your
playlist is on the air. Anyone in the house can add songs to the queue from
their own phone, just by reading a QR Code on the screen.

**Low power, indoors, legal:** LRF is meant for personal, non-commercial
broadcast inside a private property at the lowest power that covers the
intended area. Radio spectrum rules vary by country (Brazil, for example,
regulates low-power FM service; other countries require a licence). **You are
responsible for checking and following the legislation in force where you
live.** LRF does not amplify, transmit or bypass any legal limit: the
transmitter is a separate piece of hardware and its output is set by you. If
local rules do not allow even very low-power indoor FM broadcasting without a
licence, use the app as a local player and web playlist instead.

## What LRF does

1. On launch (or boot), the app asks for the required permissions and
   **turns off Bluetooth** on the device — the box sits next to the FM
   transmitter and nothing else should be pairing or cluttering the room.
2. When online and connected to a network (Wi-Fi or Ethernet cable), the
   screen shows a **QR Code** with the station address
   (`http://<device-ip>:8090`).
3. Reading the QR opens an **HTML5 + CSS3** page served by the APK itself on
   any phone/tablet on the same network:
   - shows what is playing and the playlist;
   - lets you browse the library folders (each folder is a genre, an artist,
     an album…) and **search** across every folder and subfolder;
   - adds the chosen songs to the queue with one tap.
4. The playlist plays **in order** and songs are **never removed** from it by
   the web page; each song leaves the queue when it starts playing, making
   room for the next one. A **skip button** (`>>` icon) on the web page jumps
   to the next song: it plays the queue head, or — when the queue is empty —
   picks a random MP3, appends it to the playlist (`DJ LRFun`) and starts it.
5. The next song is **opened and pre-loaded 10 seconds before** the current one
   ends (two alternating players), so the transition is seamless (measured:
   1–2 ms).
6. **Empty queue?** LRF becomes a radio: 10 seconds before the current song
   ends it picks a random MP3 from the library (never repeating the current
   song), appends it to the playlist as `DJ LRFun` and pre-loads it like any
   other queue item, so there is no gap between random picks either.
7. **Optional time announcement**: when enabled on the web page (every
   10/15/30/60 minutes), LRF speaks the local time **over** the music (the
   music is ducked and faded, the voice has fade-in/out and +10 dB boost). The
   voice is **not** added to the playlist; it is synthesized with the device
   `TextToSpeech` in the Android language (pt/en) and saved as
   `files/time/HHMM_<lang>.wav` (private storage, outside the library, never
   deleted and reused). After each announcement the next slot is generated in
   the background. Time and language come from the device timezone/locale
   (e.g. `America/Sao_Paulo` + `pt-BR` → "São 11 horas e 7 minutos" for
   23:07; midnight and noon are "meia-noite" / "meio-dia"). Requires a TTS
   engine on the device; without one the page shows "No speech engine on this
   device".
8. Only **`.MP3`** files. The file name is the title — *artist and song*. The
   folder hierarchy is the library navigation.
9. The library can live on **internal storage, an SD card or an external
   SSD/USB drive**.
10. **Follows the device language**: the app screen and the web page are
   available in English and Portuguese (the app uses the Android system
   language; the web page uses the browser language).
11. **Cable-only option**: LRF works on Ethernet and can turn Wi-Fi off
    (Android 9 and older) or ignore it completely, so the device stays on the
    network cable alone. Android 10+ does not let regular apps toggle Wi-Fi —
    there the screen marks "Wi-Fi on (manual)" and the setup script can
    disable it over adb (`svc wifi disable`, see below). This option lives on
    the app screen only — the web page has no network settings.
12. **DJ name**: the web page has a **Name** field (saved in the phone's
    browser and required before adding a song). The chosen name travels with
    the song and is shown everywhere the title appears — TV screen, web page
    and playlist — as `<song> - DJ <name>`. Songs picked at random by the
    radio itself show `DJ LRFun`.

## Screenshots

| TV / device screen | Phone / tablet web page |
|---|---|
| ![Main screen](docs/screenshots/03-main-tv.png) | ![Web interface](docs/screenshots/04-web-desktop.png) |

<table>
<tr>
<td><img src="docs/screenshots/01-permission.png" width="420" alt="Permission overlay"></td>
<td><img src="docs/screenshots/02-permission-dialog.png" width="420" alt="Android permission dialog"></td>
</tr>
<tr>
<td><img src="docs/screenshots/05-web-mobile.png" width="240" alt="Web interface on a phone"></td>
<td>Flow: <b>permissions → on the air → QR Code → playlist and search on the phone</b></td>
</tr>
</table>

## How it works

```
┌────────────────────────── LRF APK (pure Java, no AndroidX) ──────────────────────────────┐
│                                                                                           │
│  MainActivity (launcher)                    RadioService (foreground, START_STICKY)       │
│   ├─ logo, status, "now playing"             ├─ PlaybackEngine                             │
│   ├─ QR Code (ZXing) of the URL              │   ├─ current MediaPlayer                    │
│   └─ permission flow                         │   ├─ next MediaPlayer (pre-load 10 s ahead) │
│                                              │   └─ FIFO queue + random pick               │
│  BootReceiver (BOOT_COMPLETED)               ├─ Library (MP3 index per folder)             │
│   └─ starts the service + screen             ├─ HttpServer (raw ServerSocket, :8090)       │
│                                              ├─ BluetoothOff (off at start)                │
│                                              └─ NetUtil (LAN IP)                           │
└──────────────────────────────────────────────┬────────────────────────────────────────────┘
                                               │ HTTP (LAN, home use, no authentication)
                         phone/tablet ─────────┘
                         GET /  → HTML5+CSS3+JS (assets)
                         JSON API: /api/state, /api/browse, /api/search, POST /api/add, POST /api/rescan
```

### Technical decisions

- **Pure Java, no AndroidX**: ~0.6 MB APK, runs on old TV Boxes
  (minSdk 21 / Android 5.0). Only dependency: `com.google.zxing:core`
  (QR Code). Build: AGP 8.9.2 + Gradle 8.11.1, compileSdk 35, targetSdk 30.
- **Gap-less playback**: `PlaybackEngine` keeps two `MediaPlayer`s; when 10 s or
  less remain (`PRELOAD_MS = 10000`), the next file is opened with
  `prepare()`; on `onCompletion` the prepared player is promoted and the old
  one released. If the queue is empty at that moment, a random track
  (excluding the current one) is appended to the queue (`Entry.auto`, `DJ
  LRFun`), so it is pre-loaded from the queue head and promoted on completion
  exactly like a queued song — no gap between random picks. Diagnostic logs:
  `sorteio adicionado a playlist`, `preload`, `troca (preload)` and
  `troca executada em N ms`.
- **Immutable queue + skip**: `POST /api/add` is the only way to add songs;
  there is no remove endpoint. The current song leaves the queue (FIFO) when
  it starts; `POST /api/skip` (web `>>` button) skips the current song and
  starts the queue head, or — if the queue is empty — picks a random track
  (excluding the current), appends it to the queue (`DJ LRFun`) and starts it.
  Each queue entry stores the DJ name (`PlaybackEngine.Entry`), so the chooser
  travels with the song through pre-load and promotion; random picks use
  `DJ LRFun`.
- **Time announcement** (`TimeAnnouncer`): `TextToSpeech.synthesizeToFile`
  (system engine, Android `Locale`) writes `files/time/HHMM_<lang>.wav`; the
  next slot is generated as soon as the last announcement finishes. At the
  slot boundary the voice `MediaPlayer` (with `LoudnessEnhancer` +10 dB and
  fade-in/out) plays while `PlaybackEngine.setDucked(true)` fades the music to
  8% and back afterwards. Config: `POST /api/time` (`enabled`, `interval`
  1–120 min), persisted in `SharedPreferences`, reported in `/api/state`
  (`time` object). Old generated files are purged once per audio revision
  (`time_audio_rev`).
- **Two library sources**:
  - `allfiles` — with `MANAGE_EXTERNAL_STORAGE` (Android 11+ "all files
    access"), walks `File` roots: internal storage (`/storage/emulated/0`) plus
    external volumes (`/storage/XXXX-XXXX`, SSD/USB, `getExternalFilesDirs`).
  - `mediastore` — with only `READ_EXTERNAL_STORAGE` (Android ≤ 12) or
    `READ_MEDIA_AUDIO` (13+): queries the audio `MediaStore` and plays through
    `content://`, which works under *scoped storage* and on **Android TV**,
    where the "all files access" screen does not exist (the app detects it and
    falls back to the media permission dialog).
- **Real launcher**: `MainActivity` has `MAIN+HOME+DEFAULT` and
  `MAIN+LAUNCHER+DEFAULT` filters; `BootReceiver` starts the service at boot
  and brings the screen to front. On AOSP TV Boxes just pick LRF as home. On
  Android TV / Google TV the stock launcher insists on staying; see
  [Installing on a TV Box / tablet](#installing-on-a-tv-box--tablet).
- **Languages**: `values/` (English) and `values-pt/` (Portuguese) resource
  qualifiers follow the Android system language; `app.js` picks `pt`/`en`
  from `navigator.language` for the web page.
- **Network**: `NetUtil` prefers Ethernet over Wi-Fi when both are up; with
  "cable only" enabled it ignores Wi-Fi interfaces (and tries to turn Wi-Fi
  off on Android ≤ 9). `WifiOff` reports `blocked` on Android 10+ where
  `WifiManager.setWifiEnabled()` is not allowed for apps.
- **Bluetooth**: `BluetoothManager.adapter.disable()` at service start and a
  receiver that turns it off again if it is re-enabled. Requests
  `BLUETOOTH_CONNECT` on Android 12+. With no Bluetooth hardware the screen
  shows "Sem BT".
- **Security**: library ids (`rootId/relative/path.mp3`) are only resolved if
  they exist in the scan index; `/api/add` rejects unknown ids and `..`.
  Nothing is ever deleted. The LAN page has no password (home use, as
  intended).

## Download

Builds are published in the [Releases](../../releases) section.

- The **production release APK is signed with the project's release key**
  (the key and its password are not in the repository — see
  [Signing](#signing)).
- The emulator test build, when referenced in `docs/TESTING.md`, was signed
  with a local debug key.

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
password safe: Android only accepts an update signed with the same key.

## Installing on a TV Box / tablet

### 1. Permissions (the app asks on first run)

| Permission | Why | How it is requested |
|---|---|---|
| Files access (`MANAGE_EXTERNAL_STORAGE`) or media (`READ_EXTERNAL_STORAGE` / `READ_MEDIA_AUDIO`) | read the MP3 library (internal, SD, SSD) | "all files access" screen (Android 11+) or media permission dialog (Android TV / Android 13+) |
| Bluetooth (`BLUETOOTH_CONNECT` on Android 12+) | turn Bluetooth off at start | system dialog |
| Notifications (Android 13+) | foreground service notification | optional, asked together with Bluetooth |
| Wi-Fi state (`CHANGE_WIFI_STATE`) | turn Wi-Fi off for cable-only mode | normal permission (granted at install) |

`RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `INTERNET` and
`ACCESS_NETWORK_STATE` are normal permissions granted at install time.

### 2. Music library

```
<Storage>/                (or SD card / USB SSD)
├── Eletronica/Thomas Schurger - SoundHelix Song 1.mp3
├── Classico/Alexander Drasein - Les Millions d Arlequin Serenade.mp3
└── Jazz/Sidney Bechet - I Got Rhythm.mp3
```

- Folders are genres (or artists, or albums) — the same folders appear in the
  web page.
- The library is re-indexed automatically: every 60 s, when a volume is
  mounted, or from the **↻ Atualizar** button in the web page
  (`POST /api/rescan`).

### 3. Making LRF the launcher (home) and starting it at boot

```bash
# installs, grants permissions, sets as home and (Android 12+) grants the HOME role
tools/tvbox_setup.sh dist/LRF-v0.3.0-release.apk
# on Android 10+ add --wifi-off to also run `adb shell svc wifi disable`
tools/tvbox_setup.sh dist/LRF-v0.6.0-release.apk --wifi-off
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
home even with the role granted. On these devices, disable the Google launcher
(reversible) so LRF takes its place:

```bash
adb shell pm disable-user --user 0 com.google.android.tvlauncher
# to undo: adb shell pm enable com.google.android.tvlauncher
```

With the Google launcher disabled (or on an AOSP TV Box choosing LRF as home),
the LRF screen comes up by itself after boot and the HOME button returns to it.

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
uses the device's own LAN address (e.g. `http://192.0.2.10:8090` — a
documentation address, RFC 5737).

## Web interface (phone/tablet)

Card order on the page: **Add music** first, **Now playing** second and the
**Playlist** last. Network settings (Wi-Fi off / cable only) are not on the
page — they are configured on the app screen; the `/api/wifi` endpoint stays
available for scripts.

- **Add music** (first card): **Name** field (required to add a song;
  remembered in the browser via `localStorage`), folder browsing (with MP3
  counts per folder and subfolder) and **search** by folder or song name.
  `+ Adicionar` appends the song to the end of the queue with the DJ name
  (`<song> - DJ <name>`); the queue is shown everywhere with the DJ name.
- **Now playing**: title (with DJ name), folder/genre, progress bar and time;
  the **skip button** (icon-only, `>>` / `skip_next` SVG served by the APK from
  `/icons/skip-next.svg`) jumps to the next song; below it, the optional
  **time announcement** row (`Announce time` checkbox + interval select
  10/15/30/60 min + next announcement time).
- **Playlist** (last card): no removal; shows the upcoming songs (🔒 "each song
  leaves the queue as it starts · >> skips the current one").
- **↻ Atualizar** re-indexes the library.
- Fluid/responsive layout (CSS `clamp()`, single column below 880 px, tested
  from 320 px to 1920 px wide), dark theme, no external libraries
  (everything is served by the APK).
- Footer with the author's name and links.

### HTTP API

| Method | Route | Description |
|---|---|---|
| GET | `/` | HTML5+CSS3 page |
| GET | `/app.css`, `/app.js`, `/logo.png` | static assets |
| GET | `/icons/skip-next.svg` | offline icon for the skip button (`image/svg+xml`; 404 for unknown names) |
| GET | `/api/state` | now playing, queue, library, network, Bluetooth, `time` object |
| GET | `/api/browse?path=` | folders and tracks of a path (`""` = roots) |
| GET | `/api/search?q=` | folders and tracks matching the query (accent/case insensitive) |
| POST | `/api/add` `{"id":"...","dj":"name"}` | append track to the end of the queue (`dj` is required, max 24 chars; error `dj_required` when missing) |
| POST | `/api/rescan` | re-index the library |
| POST | `/api/wifi` `{"onlyCable":true}` | cable-only mode: ignores Wi-Fi (and tries to turn it off where allowed) |
| POST | `/api/skip` | skip the current song (queue head, or random appended to the queue when empty) |
| POST | `/api/time` `{"enabled":true,"interval":10}` | enable/disable the time announcement and set the interval (1–120 min) |

There is no remove route: songs are never deleted from the queue (only the
current song can be skipped).
`/api/state` also reports `net.interface`, `net.type` (`wifi`/`ethernet`) and a
`wifi` object (`enabled`, `onlyCable`, `canToggle`), plus the `time` object
(`enabled`, `interval`, `next`, `nextReady`, `last`, `ttsReady`,
`ttsUnavailable`, `zone`, `locale`, `dir`); `current` and every `queue` item carry a `dj` field
(`"LRFun"` for random picks).

Examples (documentation address, RFC 5737):

```bash
curl http://192.0.2.10:8090/api/state
curl "http://192.0.2.10:8090/api/browse?path=internal/Jazz"
curl "http://192.0.2.10:8090/api/search?q=bechet"
curl -X POST -H 'Content-Type: application/json' \
     -d '{"id":"internal/Jazz/Sidney Bechet - I Got Rhythm.mp3","dj":"psdurco"}' \
     http://192.0.2.10:8090/api/add
```

### `public_url.txt` (development hook)

Optional override for the QR URL (useful with emulators):
`--es public_url http://...` on the activity writes
`Android/data/br.com.psdurco.localradiofun/files/public_url.txt`; the
`RadioService` then uses that value in the QR Code and `/api/state`. In normal
use the file does not exist and the QR uses `http://<device-ip>:8090`.

## Test library

`tools/fetch_test_music.sh` downloads a small, real test library into
`test-music/` (outside git):

| Folder | Track | Source / licence |
|---|---|---|
| `Eletronica/` | Thomas Schurger - SoundHelix Song 1..3 | [SoundHelix](https://www.soundhelix.com/) — CC-BY 3.0 (Thomas Schürger) |
| `Classico/` | Alexander Drasein - Les Millions d Arlequin Serenade; Murray Kellner Ensemble - The Roses Honeymoon | Internet Archive, 78 rpm (`edison-recordings` collection) |
| `Jazz/` | Sidney Bechet - I Got Rhythm | Internet Archive, 78 rpm (`satyr78rpm` collection) |

```bash
tools/fetch_test_music.sh
adb push test-music/. /sdcard/     # creates /sdcard/Eletronica, /sdcard/Classico, /sdcard/Jazz
```

## Testing evidence

See [`docs/TESTING.md`](docs/TESTING.md) for the recorded tests on an Android
TV 11 (API 30) emulator: permissions flow, MediaStore indexing, FIFO queue,
pre-load timing (9.5–10 s), 1–2 ms player switch, random mode, skip button,
time announcement over the music, HTTP API, web interface, launcher role and
boot behaviour.

## Repository layout

```
app/src/main/java/br/com/psdurco/localradiofun/
  MainActivity.java      launcher screen: QR, status, now playing, permissions
  RadioService.java      foreground service: orchestrates everything, API impl.
  PlaybackEngine.java    two MediaPlayers, FIFO queue, 10 s pre-load, random pick, skip, duck
  TimeAnnouncer.java     optional spoken time (TTS WAV files, duck + fades)
  Library.java           MP3 index (allfiles | MediaStore), search, JSON
  HttpServer.java        HTTP server (ServerSocket) + routing
  QrUtil.java            QR Code (ZXing)
  NetUtil.java           LAN IP
  BluetoothOff.java      turns Bluetooth off
  BootReceiver.java      BOOT_COMPLETED
  Track.java             track model
app/src/main/assets/web/ index.html, app.css, app.js, logo.png, icons/skip-next.svg
app/src/main/res/        layout, styles, icons, TV banner
docs/                    SVG/PNG logo, banner, screenshots, TESTING.md
tools/                   fetch_test_music.sh, lan_bridge.py, tvbox_setup.sh
```

`web/icons/skip-next.svg` is the Google Material Design icon `skip_next`
(Apache License 2.0), recolored to the LRF theme; it is served offline by the
APK (`GET /icons/skip-next.svg`).

## Requirements

- Android 5.0+ (API 21). Tested on Android TV 11 (API 30).
- A modern browser on the visiting phone/tablet (HTML5 + CSS3 + fetch).
- A local Wi-Fi/Ethernet network shared by the radio device and the phone
  scanning the QR Code.
- Optional: a low-power FM transmitter connected to the device's audio output
  (LRF plays on the normal media stream).

## Limitations and notes

- No authentication/password: the page is for the home network (by design).
- The app never deletes or moves files; it only reads MP3s and queues them.
- "Launcher" on Android TV requires disabling the Google launcher (above); on
  AOSP TV Boxes or tablets the system asks/selects LRF as home.
- SD/SSD detection uses `getExternalFilesDirs` + `/storage/*` and the
  `MediaStore`; the volume shows up in the roots list of the web page.
- No MP3 file is committed to the repository: the test library is
  downloaded by script (`tools/fetch_test_music.sh`) and personal playlists
  live in the ignored `playlist/` folder (`*.mp3` is in `.gitignore`).
- The app follows the Android system language and the web page follows the
  browser language (English and Portuguese built in).
- On Android 10+ apps cannot turn Wi-Fi off (platform restriction): the
  "Cable only" option then ignores Wi-Fi and the setup script disables the
  radio over adb (`svc wifi disable`). On Android 9 and older the app turns
  Wi-Fi off by itself (and again if it is re-enabled).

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
