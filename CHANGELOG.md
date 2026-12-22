# Changelog — LRF — Local Radio Fun

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and the project uses [SemVer](https://semver.org/).

## [0.13.1] — 2026-12-22

### Fixed
- The after-hour jingle list (`afterRemaining`) is now rebuilt as soon as the
  first library scan sees the jingles folder (`TimeAnnouncer.onLibraryUpdated()`
  on every re-index that changes the folder/total), instead of showing `0`
  until the next pre-load; an in-progress cycle is preserved when the total does
  not change. Bumped to versionCode 18 / versionName 0.13.1.

## [0.13.0] — 2026-12-22

### Added
- **Random draw without repeats (shuffle bag)** — at app start (or on an
  external command) the app builds an in-memory list of the eligible songs
  (the configured music folder with its subfolders, or the whole library when
  none is set). Each random pick is **removed from the list**, so every song
  plays before any song repeats; when only one song is left there is no draw —
  that last song is queued and the list is rebuilt from the folder, starting a
  full library cycle. Logs: `sorteio: lista em memoria montada (...)`,
  `sorteio: ... (restam N de M na lista em memoria)`, `sorteio: ultima faixa
  da lista em memoria ... remontando a lista`.
- **Same shuffle bag for the after-hour jingles** (`TimeAnnouncer`): each draw
  takes a jingle out of the in-memory list; when the last drawable jingle is
  drawn the list is rebuilt from the jingles folder. Rebuilt when the jingles
  folder or the library changes.
- **Refresh library button on the web DJ tab** — re-indexes the storage and
  rebuilds both in-memory lists (songs and jingles) **without stopping
  playback** (`POST /api/rescan`); the button shows the library size and the
  songs left in the current draw cycle.
- `/api/state` now exposes `randomRemaining` (songs left in the draw list) and
  `time.afterRemaining` (jingles left in the after-hour draw list); the web
  folder/jingle labels show the remaining count (i18n 165/165 pt/en).

### Changed
- **The 1 s crossfade is not applied to the hour part** (WAV/MP3 hour file or
  on-the-fly TTS): transitions to or from the hour wait for the previous part
  to finish completely and the hour plays to its very end before the jingle
  after starts, so the spoken time is never cut or overlapped. The other
  transitions (beep → greeting, jingle → music) keep the 1 s crossfade.
- `PlaybackEngine.randomRemaining()`, `refreshRandomBag()`;
  `TimeAnnouncer.refreshJinglePool()`; time schedule rebuilds the jingle list
  when the jingles folder is changed. New logs: `hora: lista de vinhetas em
  memoria montada (...)`, `hora: vinheta sorteada da lista em memoria: ...
  (restam N de M)`, `hora: ultima vinheta da lista em memoria: ...`.
- Bumped to versionCode 17 / versionName 0.13.0.

## [0.12.0] — 2026-12-19

### Fixed
- **No silent gaps in the spoken-time announcement.** Three causes were found
  in the recorded logs and fixed:
  - the after-hour jingle used to be drawn and prepared when the hour started
    — on the TV Box its loudness-normalizer measurement took up to 2.4 s on
    the main thread, freezing the start of the hour right after the greeting.
    Now the after-hour jingle is **drawn at pre-load time**, and all normalizer
    measurements run **in a background thread** during pre-load; the players
    are prepared 15 s before the slot (and right after the previous
    announcement), so nothing blocks playback at the slot;
  - **1 s crossfade between parts**: the next part (beep → greeting → hour →
    jingle after) starts **when 1 s of the current part remains**
    (`CROSSFADE_LEAD_MS = 1000`; parts shorter than 1.35 s keep at least
    350 ms solo), with fade-out of the current part over the lead and fade-in
    (300 ms max) of the next one — same idea as the music crossfade;
  - **duck release moved earlier**: the music (at 15% during the announcement)
    starts fading back to 100% **as soon as the last part begins its
    fade-out**, instead of after it ends, removing the ~0.5 s quiet hole heard
    after the last jingle; the next slot is prepared 700 ms after the end (the
    duck ramp runs first).
- Web hint "Jingle after the time" updated (drawn and pre-loaded before the
  announcement starts; enters after the hour in a crossfade).
- Screenshots refreshed for v0.12.0; bumped to versionCode 16 /
  versionName 0.12.0.

## [0.11.0] — 2026-12-19

### Added
- **192 pre-recorded hour files** covering every slot of the 10, 15, 30 and
  60-minute presets: `HH_00.wav` ("Meia-noite!", "Uma hora!", "Duas horas!",
  …, "Meio-dia!", …, "Onze horas!") plus `HH_10`, `HH_15`, `HH_20`, `HH_30`,
  `HH_40`, `HH_45`, `HH_50` (`<Hora> e <minutos> minutos!`, e.g. `18_10.wav`
  "Seis horas e dez minutos!", `00_15.wav` "Meia-noite e quinze minutos!") —
  12-hour Brazilian style, voice only, no greeting — generated with the local
  XTTS-v2 female voice and verified with whisper.cpp; stored outside git under
  `playlist/Vinhetas/Hora Certa/` next to the `Hora certa.mp3` beep.
- **Spoken time chain reordered (v0.11.0)**: the **Time jingle (beep)**
  (`jingleHora`, e.g. `Vinhetas/Hora Certa/Hora certa.mp3`) plays **first**,
  then the **greeting jingle** of the period (good morning / good afternoon /
  good evening, when configured), then the **hour** (hour file or TTS) and,
  when **Jingle after the time** is on, a **jingle drawn from the jingles
  folder while the hour is being spoken** and prepared on its own
  `MediaPlayer` (measured 4–6 ms to prepare) so it starts right after the hour
  with no gap. With the toggle off, nothing plays after the hour.
- Web client labels/hints updated: **Time jingle (beep)** ("plays first:
  beep/signal of the hour, before the greeting and the spoken time"),
  "Jingle after the time" hint, hour folder hint (ex.: `00_00.wav`
  "midnight"); i18n parity 155/155.

### Changed
- `TimeAnnouncer` plan model now has explicit stages (beep → greeting → hour
  → after-jingle), each pre-loaded 15 s before the slot; when no greeting
  jingle is set, the TTS phrase carries the greeting and the hour still
  follows the beep; when the hour exists in the hour folder no TTS is used.
- Screenshots regenerated for v0.11.0 in English.
- Bumped to versionCode 15 / versionName 0.11.0; APK artifacts under `apk/`.

## [0.10.0] — 2026-12-19

### Added
- **Random-pick music folder** (`POST /api/settings {"musicFolder": ...}`, web
  DJ tab → **Music folder (random pick)**): the random draw (30 s refill,
  skip, playnow) only picks MP3s under the configured library folder
  (subfolders included); jingles, effects and any other folder stay out of the
  draw. Search, DJ mode and manual **+ Add** keep using the whole library.
  `/api/state` reports `musicFolder` and `randomPool`; invalid folders return
  `bad_folder`.
- **Spoken time — hour files first** (`POST /api/time {"hourFolder": ...}`):
  when the configured folder contains `HH_MM.wav` or `HH_MM.mp3` (e.g.
  `14_00.wav`) for the slot, that file is played and the TTS engine is **not**
  initialized or used; missing files fall back to the device TTS, now created
  on demand only (nothing is synthesized while hour files exist).
- **Jingle after the time** (`jingleAfter` toggle + fixed `jingleHora` /
  **Time jingle** field): with the toggle on, a random jingle from the jingles
  folder plays after the hour (never repeating the greeting jingle that just
  played); with the toggle off, the fixed Time jingle plays, if set.
- **Announcement mix and pre-load**: music ducked to **15%**, hour file / TTS
  / jingles at **80%** with fades; greeting jingle, hour and after jingle are
  prepared in their own `MediaPlayer`s **15 s before the slot** and again
  **right after the previous announcement ends** (next slot ready in advance,
  no silent gap).
- **Web client**:
  - new folder/file picker overlay with the same flow as the playlist search
    (breadcrumbs, folder rows with MP3/WAV counts, song rows, search box, Use
    this folder / Clear) used for the music folder, jingles folder, hour files
    folder and time jingle;
  - footer shows the app version (`· v0.10.0`);
  - spoken-time info now shows the source (`Next announcement: 15:45 · file
    15_45.wav` / `· TTS voice`); i18n pt-BR/en parity 155/155.
- New screenshot `docs/screenshots/10-web-folder-picker.png`; the other web and
  TV screenshots were regenerated for v0.10.0 in English.
- Bumped to versionCode 14 / versionName 0.10.0; APK artifacts under `apk/`.

### Changed
- `PlaybackEngine.DUCK_GAIN` 8% → 15%, with a `duck ligado/desligado` log line.
- `Library` indexes folders containing `.wav` files separately (`wavCounts`)
  so folders with only `HH_MM.wav` hour files are visible in the browser and
  accepted as hour folder (`/api/browse` folders carry `wav`); `.wav` files
  are not added to the library index or the random draw.
- Web DJ tab card renamed to **Radio, voice, jingles and volume**; the
  jingles folder free-text field was replaced by the picker.
- `TimeAnnouncer` refactored: per-slot plan with pre-loaded parts, hour file
  lookup (`HH_MM.wav` preferred over `HH_MM.mp3`), lazy TTS initialization,
  lazy next-slot TTS generation, `nextSource`/`nextFile` in `/api/state`'s
  `time` object.

## [0.9.1] — 2026-12-18

### Changed
- **Web client — DJ mode tab**:
  - the **device volume slider** and the **spoken-time controls** (Announce
    time checkbox, 10/15/30/60 min interval, next announcement) moved from the
    Radio tab (Now playing card) to the DJ mode tab, inside the new
    **Voice, jingles and volume** card;
  - new **Jingles folder** field (free text with library-folder suggestions
    from `/api/browse`, saved through `POST /api/time {"jingleFolder": ...}`,
    normalized by the server);
  - new jingle pickers for **Good morning / Good afternoon / Good evening**
    (`vinhetas.dia/tarde/noite`), listed from the configured folder via
    `/api/time` and saved per period;
  - playlist editor has only the **Start** time (`HH:MM`); the end time field
    was removed (a playlist ends when its songs finish). Playlist rows show
    only the start time; import placeholder and hints updated.
- **Scheduling confirmed/verified**: playlists are punctual (exact-millisecond
  scheduled fire; 15 s ticker fallback), interrupt the current playback and
  any other running playlist by inserting their songs into the queue front,
  and return to random mode when their songs end. Import ignores legacy
  `fim:`/`end:` lines; export writes only `inicio:`.
- i18n pt-BR/en updated (key parity 118/118); bumped to versionCode 13 /
  versionName 0.9.1; APK artifacts under `apk/`.
- Docs screenshots regenerated in English for v0.9.1: `03-main-tv.png`
  (TV, v0.9.1), `04-web-desktop.png` and `05-web-mobile.png` (Radio tab
  without volume/time), `08-web-dj.png` (DJ tab with playlists and the new
  Voice, jingles and volume card) and new `09-web-dj-editor.png` (playlist
  editor with Start only and Added tracks).

## [0.9.0] — 2026-12-18

### Changed
- **Playlist never empty (30 s rule)**: with `REFILL_LEAD_MS = 30000`, 30 s
  before the current track ends LRF checks the queue; if it is empty a random
  MP3 (never repeating the current one) is drawn and inserted into the
  playlist (`Entry.auto`, `DJ LRFun`). Short tracks (<= 30 s) get their
  refill as soon as they start.
- **Crossfade (1 s before the end)**: with `PRELOAD_MS = 10000` the next file
  (header/index) is opened and prepared 10 s before the end; with
  `CROSSFADE_LEAD_MS = 1000` (scheduled precisely, no 500 ms tick jitter) the
  next track starts with a 300 ms fade-in while the current one fades out in
  900 ms. On `onCompletion` the already-playing player is promoted (1–2 ms)
  and the old one released. Loudness normalization (`VolumeNormalizer`) is
  applied to both players during the overlap, now also with per-player fade
  gains; `setDucked` keeps working. Failed pre-loaded tracks recover the
  current track volume and drop the slot; `playnow`/`skip` discard an already
  started pre-loaded track. Logs: `crossfade: ... faltando N ms`.
- **Web client feedback for random picks**: `/api/state` marks queue entries
  with `auto`, and the Playlist card shows a `sorteio` / `random pick` badge
  plus a toast (`Sorteio adicionado à playlist: <title> - DJ LRFun`) whenever
  the radio inserts a random pick. Added user songs keep their DJ name and no
  badge. New i18n keys in pt-BR and en with full parity (106 keys).
- Bumped to versionCode 12 / versionName 0.9.0; APK artifacts under `apk/`.

## [0.8.1] — 2026-12-17

### Added
- **Settings tools dialog** (scrollable, D-pad/mouse friendly):
  - **Enable developer mode (USB + network ADB)**: one click turns on
    Developer options, USB debugging, stay-awake, USB `mtp,adb` and ADB over
    network on port 5555, restarts `adbd`, and shows the active network
    (Ethernet/Wi-Fi and IP). The choice is stored and re-applied by the
    service at boot; works with `su` or `WRITE_SECURE_SETTINGS`.
  - **Fix IP**: shows **Current IP** (Ethernet/Wi-Fi, IP). Reads the current
    IPv4/prefix/gateway/DNS and saves static configuration for Ethernet
    (`/data/misc/ethernet/ipconfig.txt`, IpConfigStore v3) and for the
    connected Wi-Fi network (`WifiConfigStore.xml` `IpConfiguration`). Reports
    when a restart is required; if the device lacks root/permission/active
    IPv4 it leaves the interface untouched and keeps DHCP.
  - **Android Conf** button (opens Android settings even when LRF is HOME).
- **D-pad/remote and mouse navigation**: focus ring drawables
  (`button_amber.xml`, `button_ghost.xml`), initial focus on the Settings
  button, focus recovery on key events and automatic scroll to the focused
  control; `onWindowFocusChanged` restores focus.
- **DJ playlist folder browser**: the create/edit playlist editor lists the
  library roots and folders (breadcrumb + MP3 counts) for music and jingles,
  keeping the text search. Tracks already in the playlist show a disabled
  **Added** button in both the folder list and search results; removing the
  track makes it selectable again. Server-side save/import now also
  deduplicate items by library id.
- **Playback snapshot and resume**: `PlaybackEngine` checkpoints the current
  track id/DJ/position (ms) and queue to `files/playback_state.json` every 2 s
  and on state changes. On app start after the library scan it restores the
  queue, opens the saved track, seeks to the saved position and continues
  where it stopped. `DjManager` detects an active restored playlist and does
  not enqueue it twice.
- **Launcher/boot hardening**: added `LEANBACK_LAUNCHER` category; on rooted
  TV boxes whose firmware resets HOME on each boot, the service re-applies
  the LRF HOME role (`set-home-activity` + HOME role) via `su`; the app can
  also be set as the firmware autorun package without uninstalling or
  disabling other APKs. `DevMode`/`NetworkFixer` helper classes added.
- **Documentation**: README rewritten as an English guide (concept, features,
  screenshots, how-tos for web client, DJ mode, spoken time/TTS setup,
  settings, developer mode, Fix IP, API, build/signing); CHANGELOG and
  TESTING updated; new screenshots for main screen, settings, settings tools
  and DJ editor; committed `apk/LRF-v0.8.1-release.apk`,
  `apk/LRF-v0.8.1-debug.apk` and `apk/SHA256SUMS` (playlists/MP3s remain
  gitignored).

### Changed
- Current IP text shows a single clean IP per primary interface (no duplicated
  address when Wi-Fi is the active network).
- `TimeAnnouncer`/eSpeak deployment: documentation recommends eSpeak NG with
  the female variant `f3` (higher, delicate voice) for lively hour
  announcements.

### Verified
- Android TV 11 (API 30) emulator, en-US/pt-BR: DJ folder browser/Added
  disabled and re-enabled after removal; Fix IP without root shows "Could not
  fix the IP; keeping DHCP." and leaves the network working; playback snapshot
  resumed the same track at the saved position after app restart and after a
  full emulator reboot, with the queue restored once and the playlist
  persisted; LRF opened as HOME and the service started on boot.
- Rooted TV Box (Android 10/API 29, armv7): static Ethernet and Wi-Fi
  configuration persisted across reboot; developer mode persisted and ADB
  network returned at boot; eSpeak NG with variant f3 generated the spoken
  hour with median fundamental frequency ~232 Hz (previous male voice
  ~97–112 Hz); 228-track library playing with the final release APK.

## [0.8.0] — 2026-12-16

### Added
- **Settings dialog on the launcher screen** (button under the QR Code):
  - **Login (user and password)**: fixed users `Local`, `Radio`, `Fun` and a
    random 8-character alphanumeric token (`SecureRandom`); QR Code includes
    `?u=...&p=...` when enabled; `/api/*` requires HTTP Basic auth
    (`401` + `WWW-Authenticate`), static HTML/CSS/JS stay public and the web
    client shows a login overlay; password can be regenerated.
  - **Spoken-time greeting jingles**: choose an MP3 jingle for morning,
    afternoon and evening; with a jingle, the voice speaks only the hours;
    without it, the voice speaks a greeting plus the hours. Periods: 5–11,
    12–17, 18–4. Audio revision bumped to 5.
  - **DJ mode toggle** (enabled by default): shows the **DJ** tab on the web
    client and extends track search to all library folders (jingles, effects);
    off: search restricted to `Musicas`/`Music` when present.
- **DJ mode**: `DjManager` with named playlists scheduled by daily start/end
  windows (`HH:MM`, overnight supported), items, per-window fired marker and
  a 15 s ticker; web DJ tab to create/edit/delete/queue-now/export/import
  playlists (plain text `.txt`); outside scheduled windows random mode takes
  over; playlists persisted in app private storage (`dj_playlists.json`).
- **Device volume control**: `AudioManager` media volume exposed as
  `/api/state.volume`, `POST /api/volume {"level":n}` and a volume slider on
  the web client (visible when DJ mode is enabled).
- **"Play now" API**: `POST /api/playnow` plays a random track immediately and
  returns to queue/random programming (the temporary web button was removed at
  the user's request; the endpoint remains).
- **Volume normalizer**: `VolumeNormalizer` measures RMS dBFS of MP3/WAV
  (3 × 4 s windows), targets -16 dBFS and caches results by track id+size;
  attenuation uses player gain, boost uses `LoudnessEnhancer` (up to +12 dB);
  applied to music, prepared tracks, jingles and TTS voice.
- **Full i18n parity**: English/Portuguese strings for the APK (all settings
  labels and messages) and for the web client (tabs, DJ editor, login,
  volume, time, etc.).

### Verified
- Emulator Android TV 11: login disabled → 200; enabled → 401 without
  credentials / 200 with `Fun` user and token; QR credentials auto-login;
  time with jingles generates `_h.wav` hours-only slots; DJ playlists enqueue
  inside window and random resumes outside; volume slider changes device
  media volume; normalizer measured different tracks and applied corrections;
  language switched between en-US and pt-BR with matching UI.

## [0.7.2] — 2026-12-15

### Changed
- Time announcement is more lively: the phrase includes a greeting for the
  time of day with exclamation ("Bom dia! São 11 horas e 7 minutos!" /
  "Good evening! The time is 11:07 PM!") and the synthesis carries
  `pitch`/`rate` TTS parameters varied subtly by period of day and by slot
  (no AI/model added to the APK; the voice comes from the device TTS engine).
- TTS language selection now tries fallbacks (e.g. `pt_BR` → `pt_PT` → `pt`)
  and logs the chosen locale.
- Audio revision bumped to 4 (`time_audio_rev`): old WAVs are purged once and
  regenerated with the new phrasing.
- Version 0.7.2 (versionCode 9); README and TESTING updated.

### Verified
- Hightv UP+ (Android 10, armv7) with eSpeak NG 1.52.0 installed as TTS
  engine: `TTS pronto (com.reecedunn.espeak)`, locale `pt_BR` accepted,
  `2341_pt.wav` (154,604 B, pitch=1.05, rate=1.02, "Boa noite! São 11 horas e
  41 minutos!") generated ahead; announced at 23:41 for 3,504 ms over the
  ducked music and the next slot `2342_pt.wav` (167,492 B, pitch=1.09,
  rate=1.04, "Boa noite! São 11 horas e 42 minutos!") generated right after.
- Emulator (Google TTS): old WAVs purged (8), `2350_pt.wav` generated with
  the new phrase and parameters; release 0.7.2 installed on emulator and TV
  Box; time disabled with interval 10 at the end.

## [0.7.1] — 2026-12-15

### Changed
- Time announcement now follows the **device timezone and locale**
  (`TimeZone.getDefault()` / `Locale.getDefault()`): the time spoken and the
  file slot are computed in local time; `/api/state` `time` reports `zone`
  and `locale`, and the log shows `[America/Sao_Paulo, pt-BR]`.
- Portuguese phrase uses the Brazilian **12-hour spoken style**: 23:07 →
  "São 11 horas e 7 minutos" (TTS reads "onze horas e sete minutos"); 00:00
  and 12:00 are "meia-noite" / "meio-dia".
- Audio revision bumped to 3 (`time_audio_rev`): old WAVs are purged once so
  they are regenerated with the new format.
- Version 0.7.1 (versionCode 8).

### Verified
- Emulator locale pt-BR, timezone set to `America/Sao_Paulo` (matching the
  host clock, -03): 3 old WAVs purged on start; `2307_pt.wav` generated with
  text "São 11 horas e 7 minutos"; at 23:07:00.048 the slot announced for
  2,980 ms (`voz +10 dB, musica em 8%`) with `[America/Sao_Paulo, pt-BR]`;
  next file `2308_pt.wav` generated right after; `/api/state` reported
  `zone: America/Sao_Paulo`, `locale: pt-BR`; time disabled with interval 10
  after the test.

## [0.7.0] — 2026-12-15

### Added
- **Skip button** on the web page (icon-only round button in the "Now playing"
  card) with the `>>` (`skip_next`) icon downloaded as SVG and served offline
  by the APK (`GET /icons/skip-next.svg`; unknown names/paths return 404).
- `POST /api/skip` → `PlaybackEngine.skipNext()`: skips the current song and
  starts the next one; if the queue is empty, it picks a random MP3
  (excluding the current song), appends it to the playlist (`DJ LRFun`) and
  starts it.
- **Optional time announcement** (`TimeAnnouncer`):
  - Controlled on the web page ("Announce time" checkbox + 10/15/30/60 min
    select) and by `POST /api/time {"enabled":true,"interval":10}`
    (interval 1–120 min), stored in `SharedPreferences` and reported in
    `/api/state` (`time` object: `enabled`, `interval`, `next`, `nextReady`,
    `last`, `ttsReady`, `ttsUnavailable`, `dir`).
  - Speaks the local time **over** the music: never added to the queue; the
    music is ducked with fade to 8% (`PlaybackEngine.setDucked`) while a
    separate `MediaPlayer` plays the voice with fade-in/out and +10 dB
    `LoudnessEnhancer` boost.
  - Audio is synthesized with the system `TextToSpeech` in the Android
    language (pt/en phrases) to `files/time/HHMM_<lang>.wav` in private
    storage (outside the playlist and the library index); files are kept and
    reused. After each spoken announcement the next slot is generated in the
    background. Old audio files from earlier revisions are purged once
    (`time_audio_rev`). Graceful fallback when no TTS engine/language is
    available (logged, UI shows "No speech engine on this device").
  - Added `<queries>` for `android.intent.action.TTS_SERVICE` (Android 11+
    package visibility) and the `LRF-Time` log tag.
- Version 0.7.0 (versionCode 7); README and TESTING updated; release APK
  rebuilt and installed on the emulator (pt-BR locale).

### Verified
- Emulator Android TV 11 (pt-BR), 400 MP3, release 0.7.0 over 0.6.0:
  - Skip with empty queue: random pick appended to the playlist
    (`DJ LRFun`) and started (`mode: random`, queue 0); skip with a queued
    song: queued song started (`DJ teste`, `mode: queue`, queue 0).
  - Web: icon served as `image/svg+xml` (294 B), unknown icon 404; clicking
    the button changed the playing song and showed "Pulando para a próxima…";
    time checkbox/interval persisted; 360 px layout has no overflow.
  - Time announcement at 1 min interval: `02:04_pt.wav` (139.964 B,
    "São 2 horas e 4 minutos") generated ahead; announced at 02:04:00.444 for
    2,915 ms (`voz +10 dB, musica em 8%`) while the music kept playing and
    the queue stayed empty; next file `0205_pt.wav` (139.484 B) generated at
    02:04:03.445, right after the voice ended; 2 old WAVs purged on upgrade.
  - `GET /api/skip` and `GET /api/time` → 405; invalid JSON → 400.

## [0.6.0] — 2026-12-15

### Changed
- **Random mode pre-load**: when the queue is empty and 10 s or less remain of
  the current track, `PlaybackEngine` now picks a random MP3 (excluding the
  current one), **appends it to the playlist** (`Entry.auto`, `DJ LRFun`) and
  pre-loads it from the queue head like any queued song. The prepared player is
  promoted on `onCompletion`, so long random-mode sessions have no gap
  between songs. The queue therefore shows the picked song during the last
  10 s (it leaves the queue when it starts playing).
- `PRELOAD_MS` changed from 8000 ms to 10000 ms (10 s before the end).
- `Entry.auto` flag carries the "random pick" origin through the queue, so
  `mode` stays `random` after an auto pick and `queue` for user-added songs; a
  failed auto pre-load drops that entry and picks another track instead of
  retrying the same unreadable file.
- Version 0.6.0 (versionCode 6); README and TESTING updated; release APK
  rebuilt and tested on the emulator.

### Verified
- Random mode: two consecutive transitions without any user action. State
  showed `queue: [next - DJ LRFun]` at 9.93 s / 9.84 s before the end, the
  track was pre-loaded 6–8 ms later, promoted at the end (1 ms switch) and
  `mode` stayed `random`.
- Manual add during random mode: `POST /api/add` kept `dj`, pre-load `(fila)`
  9.53 s before the end, switch 2 ms, `mode: queue`; after the queue emptied
  the next random pick was again appended to the playlist and played (2 ms
  switch).

## [0.5.0] — 2026-12-15

### Changed
- **Web page layout**: card order is now **Add music** (Name + search) first,
  **Now playing** second and **Playlist** last; the **Network** card was
  removed — Wi-Fi/cable-only configuration is done only on the app screen
  (the `/api/wifi` endpoint remains for scripts). Unused network strings and
  handlers were dropped from `app.js`.
- Version 0.5.0 (versionCode 5); README and TESTING updated; release APK
  rebuilt and tested on the emulator.

### Verified
- Web page: no network card in the DOM; first card is Add music, then Now
  playing, then Playlist (desktop and mobile); Name field, add-to-queue and
  playlist still work; responsive layout still has no overflow at 320–1920 px.
- Release APK (same release key) installed over 0.4.0 on the emulator; library
  of 193 MP3 still loads and plays.

## [0.4.0] — 2026-12-15

### Added
- **DJ name**: the web page has a **Name** field (label "Name"/"Nome",
  max 24 chars) that is required to add a song (the page blocks the request
  and highlights the field when empty) and is saved in the browser
  (`localStorage`, key `lrf_dj_name`) so it is pre-filled on the next visit.
- The chooser's name travels with the song: `POST /api/add {"id","dj"}`
  (server validates: required, trimmed, no control chars, max 24 chars;
  error `dj_required`); `/api/state` returns `current.dj` and `queue[].dj`.
- Everywhere a song title is shown — TV "now playing" and queue, web
  "now playing", playlist and add toast — it appears as
  `<song> - DJ <name>`; random picks show `DJ LRFun`.
- `PlaybackEngine.Entry` (track + dj) keeps the DJ through the FIFO,
  pre-load and promotion; logs show `[DJ name]`.
- Root labels of the library ("Internal storage", "SD card / USB …") are
  localized through string resources.
- Fully responsive web layout: CSS `clamp()` spacing/typography, single
  column below 880 px, small-screen tweaks (hidden folder column under
  420 px, header compaction under 380 px, 16 px inputs to avoid mobile zoom,
  safe-area toast); verified from 320 px to 1920 px with no horizontal
  overflow.
- Version 0.4.0 (versionCode 4).

### Changed
- Screenshots regenerated with the DJ suffix, the Name field and the
  English UI.

### Verified
- API: `add` without/blank `dj` → `dj_required`; valid names trimmed/limited.
- Web (real browser): add blocked with empty name (toast + field marked),
  name persisted in `localStorage`, pre-filled after reload, toast and queue
  show `<song> - DJ <name>`; layout checked at 320/360/412/480/600/768/820/
  900/1024/1280/1440/1920 px with no overflow.
- Playback with short clips: queue Clip 1/2/4 by DJs ana/bruno/carla played in
  order with the right DJ shown, pre-load 7.53–7.6 s, switch 2 ms, random
  pick `DJ LRFun`.
- Release APK (same release key) installed and tested on the emulator.

## [0.3.0] — 2026-12-15

### Added
- **Localization**: the app screen follows the Android system language and the
  web page follows the browser language — English (`values/`, `app.js` `en`)
  and Portuguese (`values-pt/`, `app.js` `pt`). All UI strings, including
  dynamic messages, are translated.
- **Wi-Fi off / cable-only mode**:
  - "Cable only" checkbox on the main screen and a Network card on the web
    page (`POST /api/wifi {"onlyCable": true}`);
  - preference persisted (`wifi_only_cable`); `WifiOff` turns Wi-Fi off on
    Android 9 and older and retries whenever Wi-Fi is re-enabled; on
    Android 10+ it reports the platform restriction ("Wi-Fi on (manual)");
  - `NetUtil` prefers Ethernet over Wi-Fi and, in cable-only mode, ignores
    Wi-Fi interfaces entirely (QR/API use the Ethernet address only);
  - `/api/state` now reports `net.interface`, `net.type` and a `wifi` object
    (`enabled`, `onlyCable`, `canToggle`); main screen shows Wi-Fi and
    connection-type pills;
  - `tools/tvbox_setup.sh --wifi-off` runs `adb shell svc wifi disable` for
    Android 10+ setups.
- `CHANGE_WIFI_STATE` permission (normal, install-time).
- Version 0.3.0 (versionCode 3).

### Changed
- Screenshots regenerated in English with documentation addresses; queue
  lines on the TV screen limited to two entries plus "+ N in the queue" so
  long titles never overlap the credits footer.

### Verified
- Locale switch on the emulator (en-US and pt-BR): all screen strings in the
  selected language; web page in English/Portuguese by browser language.
- Cable-only toggle over the API: `onlyCable` persisted, Wi-Fi pill shows
  "Wi-Fi on (manual)" on API 30, interface filtering works, Wi-Fi re-enable is
  retried by the receiver (blocked as expected on API 30); `svc wifi disable`
  path tested (Wi-Fi off → status pill "Wi-Fi off", interface excluded).
- Release APK (signed with the project key) installed and tested: 6 MP3
  library, playback, queue + pre-load and switch timing unchanged.

## [0.2.0] — 2026-12-15

### Added
- Release signing: a project release keystore (`keystore/lrf-release.jks`,
  RSA 4096, alias `lrf`, 10,000-day validity) and signed production release
  APK. `keystore.properties` stays outside git.
- "Why LRF exists" documentation: a private, 100% indoor, very low-power
  broadcast for large spaces — play your music on any FM radio, without smart
  speakers, while respecting local radio regulations.
- Localized documentation in English (README, CHANGELOG, `docs/TESTING.md`).
- `public_url` development hook: the QR Code and `/api/state` advertise the
  host/override address, and the status pill shows that same host.
- `tools/lan_bridge.py` (LAN bridge for emulator tests) documented.

### Changed
- Documentation no longer contains any real LAN or emulator addresses:
  examples use RFC 5737 documentation addresses (e.g. `192.0.2.10`).
- Screenshots regenerated with documentation addresses (`192.0.2.10`).
- Version bumped to 0.2.0 (versionCode 2).

### Verified
- Release APK installed on a fresh install (signature change), permission
  dialog, MediaStore library (6 MP3), FIFO queue with short clips, pre-load
  7.5–7.6 s, switch 2 ms, random pick after the queue empties, web page and
  HTTP API.

## [0.1.0] — 2026-12-15

First functional version of the local radio.

### Added
- Android APK (pure Java, no AndroidX, minSdk 21) with:
  - launcher screen with logo, status (network, library, Bluetooth), now
    playing, queue and QR Code of the local address;
  - permission request on first run (files/media and Bluetooth), with a
    fallback to the media dialog on Android TV;
  - Bluetooth turned off at service start (and again if re-enabled);
  - foreground service with notification, `START_STICKY` and `BootReceiver`;
  - HOME/LAUNCHER intent filters to act as the device launcher.
- `PlaybackEngine`: read-only FIFO queue (no remove/skip), two `MediaPlayer`s
  with the next file pre-loaded 8 s before the end, promotion of the prepared
  player on `onCompletion`, random library pick when the queue is empty.
- `Library`: `.mp3` index on internal storage, SD and external SSD/USB;
  `allfiles` mode (`MANAGE_EXTERNAL_STORAGE`) and `mediastore` mode
  (`READ_EXTERNAL_STORAGE`/`READ_MEDIA_AUDIO`); accent-insensitive search;
  per-folder counts; periodic re-index, button and volume mount/unmount.
- `HttpServer` (raw ServerSocket, port 8090 with 8090–8099 fallback) and API:
  `/api/state`, `/api/browse`, `/api/search`, `POST /api/add`,
  `POST /api/rescan`; protection against unknown ids/path traversal.
- Embedded HTML5+CSS3+JS web page: now playing with progress, read-only
  playlist, folder browsing, search, add to queue, refresh library, dark
  responsive theme, author footer.
- Visual identity: logo and icon (SVG + PNGs), TV banner, notification icon.
- Tools: `tools/fetch_test_music.sh` (sample MP3 library),
  `tools/lan_bridge.py` (LAN bridge for the emulator), `tools/tvbox_setup.sh`
  (install/permissions/launcher via adb).
- GitHub Actions CI (debug build), README, TESTING evidence and LICENSE.

### Fixed during development
- Queue count returned by `/api/add` (synchronized with queueing).
- Pre-loaded random pick is now promoted on track change (previously it was
  discarded and re-picked).
- Boot scan when the media volume is not mounted yet: media broadcast receiver
  plus 5 s scan retry.

[0.7.2]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.7.2
[0.7.1]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.7.1
[0.7.0]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.7.0
[0.6.0]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.6.0
[0.5.0]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.5.0
[0.4.0]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.4.0
[0.3.0]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.3.0
[0.2.0]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.2.0
[0.1.0]: https://github.com/psdurco/LocalRadioFun/releases/tag/v0.1.0
