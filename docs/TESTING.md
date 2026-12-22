# Testing evidence — LRF (v0.1.0 – v0.10.0)

Test environment: Android TV 11 emulator (API 30, x86, 1920×1080, density
320), `-gpu swiftshader_indirect`; debug build for the v0.1.0 runs and the
signed release build (v0.2.0) for the final run; test library from
`tools/fetch_test_music.sh` (6 MP3). Host output: analog motherboard line out
(alsa_output.pci-0000_00_1f.3.analog-stereo), feeding the transmitter.

Addresses shown in this document are RFC 5737 documentation addresses
(`192.0.2.x`, `198.51.100.x`); they do not refer to any real machine.

## 1. Permissions and library

- First run: "Permission required" overlay (`docs/screenshots/01-permission.png`).
- Android TV has no "all files access" screen (`resolveActivity` is null for
  `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`), so the app falls back to
  `READ_EXTERNAL_STORAGE`: system dialog shown
  (`docs/screenshots/02-permission-dialog.png`), granted, and the
  `mediastore` scan indexed the 6 MP3 files:

```
I LRF-Library: MediaStore: 6 linhas de audio
I LRF-Library: scan(mediastore): 1 raiz(es), 6 mp3 em 4 ms
I LRF-Player: sorteio: internal/Eletronica/Thomas Schurger - SoundHelix Song 3.mp3
```

- Note: files pushed with `adb push` stay at `is_pending=1` in the MediaStore
  (visible to the shell, hidden from apps). After
  `adb shell content call --method scan_volume --uri content://media --arg external_primary`
  they become `is_pending=0` and the app sees them. Files copied by a file
  manager/MediaScanner on a real device are published normally.

## 2. FIFO queue, pre-load and seamless switch

Short test clips (18–24 s, cut from the test MP3s) under `/sdcard/Teste/`.
On start the random pick played `Clip 2`; the queue received `Clip 3`,
`Clip 4` and `Clip 1` through `POST /api/add`.

`/api/state` samples (every 5 s):

```
13:49:04 | Teste - Clip 2 | pos 10/20 | mode random | queue [Clip 3, Clip 4, Clip 1]
13:49:14 | Teste - Clip 3 | pos  0/18 | mode queue  | queue [Clip 4, Clip 1]
13:49:34 | Teste - Clip 4 | pos  2/24 | mode queue  | queue [Clip 1]
13:49:59 | Teste - Clip 1 | pos  3/22 | mode queue  | queue []
13:50:19 | Teste - Clip 4 | pos  1/24 | mode random | queue []
```

`PlaybackEngine` log (v0.1.0 debug build):

```
16:49:06.339 preload: proxima aberta (fila) ... Clip 3   -> 7.54 s before end
16:49:13.879 troca (preload): ... Clip 3
16:49:13.881 troca executada em 2 ms apos o fim da faixa anterior
16:49:24.355 preload: proxima aberta (fila) ... Clip 4   -> 7.57 s before end
16:49:31.920 troca (preload): ... Clip 4
16:49:31.922 troca executada em 1 ms apos o fim da faixa anterior
16:49:48.377 preload: proxima aberta (fila) ... Clip 1   -> 7.59 s before end
16:49:55.962 troca (preload): ... Clip 1
16:49:55.964 troca executada em 1 ms apos o fim da faixa anterior
16:50:10.402 preload: proxima aberta (sorteio) ... Clip 3
16:50:18.015 sorteio: ... Clip 4        (fixed release: promotes the preloaded random pick)
16:50:18.020 troca executada em 6 ms apos o fim da faixa anterior
```

After that fix:

```
16:50:48.170 sorteio: Clip 3
16:50:58.704 preload: proxima aberta (sorteio) Clip 1
16:51:06.237 troca (preload): Clip 1
16:51:06.238 troca executada em 1 ms apos o fim da faixa anterior
```

Release build (v0.2.0, signed) — same test, queue filled with Clip 1, 2, 4
while Clip 3 played by random:

```
19:37:48.060 sorteio: internal/Teste/Teste - Clip 3.mp3
19:37:58.591 preload: proxima aberta (sorteio) ... Clip 1
19:38:06.125 troca (preload): ... Clip 1
19:38:06.128 troca executada em 2 ms apos o fim da faixa anterior
19:38:20.622 preload: proxima aberta (fila) ... Clip 2   -> 7.56 s before end
19:38:28.180 troca (preload): ... Clip 2
19:38:28.181 troca executada em 2 ms apos o fim da faixa anterior
19:38:40.641 preload: proxima aberta (fila) ... Clip 4   -> 7.60 s before end
19:38:48.240 troca (preload): ... Clip 4
19:38:48.242 troca executada em 2 ms apos o fim da faixa anterior
19:39:04.663 preload: proxima aberta (sorteio) ... Clip 2
```

Results: order preserved (3 → 1 → 2 → 4); each track leaves the queue when it
starts; pre-load 7.5–7.6 s ahead (target 5–10 s); switch 1–2 ms; random mode
resumes when the queue empties.

## 3. API and web page

- `/api/browse?path=` → roots; `path=internal` → `Classico` (2), `Eletronica`
  (3), `Jazz` (1) with recursive counts.
- `/api/search?q=jazz` → folder `internal/Jazz` + track
  `Sidney Bechet - I Got Rhythm`.
- `POST /api/add` with a valid id → `{"ok":true,"title":...,"queue":N}`,
  duplicates allowed; unknown id and `internal/../etc/passwd` →
  `{"ok":false,"error":"faixa nao encontrada"}`; unknown route → 404.
- Web page exercised in a real browser (Chrome through the host bridge):
  - click "Armazenamento interno" → lists the 3 folders;
  - open "Jazz" → "Sidney Bechet - I Got Rhythm";
  - "+ Adicionar" → toast "Adicionado à fila: ..." and the item appears in
    `#queueList` (count 3);
  - search "bechet" → result with breadcrumb "Resultados da busca";
  - screenshots: `docs/screenshots/04-web-desktop.png` and `05-web-mobile.png`.

## 4. Main screen (TV)

- `docs/screenshots/03-main-tv.png`: LRF logo, "Em rede · 192.0.2.10"
  (documentation address), "Biblioteca: 6 MP3", "BT desligado", now playing
  with folder and mode, progress/times, queue, QR Code for
  `http://192.0.2.10:8090`, author footer and version v0.2.0.

## 5. Launcher and boot

- `cmd package set-home-activity .../.MainActivity` → `Success`;
  `query-activities MAIN + HOME + DEFAULT` lists LRF (together with
  `com.google.android.tvlauncher` and `FallbackHome`).
- On Android TV the Google launcher keeps resolving HOME even with
  `android.app.role.HOME` granted and the preferred activity pointing to LRF;
  after `pm disable-user --user 0 com.google.android.tvlauncher`,
  `resolve-activity MAIN/HOME` returns
  `br.com.psdurco.localradiofun/.MainActivity` and HOME opens LRF.
- Boot with the Google launcher disabled:

```
I ActivityTaskManager: START u0 {act=MAIN cat=[HOME] ... cmp=br.com.psdurco.localradiofun/.MainActivity} from uid 0
I LRF-Http: HTTP ouvindo em 0.0.0.0:8090
I LRF-Boot: boot recebido (android.intent.action.BOOT_COMPLETED)
ServiceRecord{... localradiofun/.RadioService} isForeground=true foregroundId=1
mResumedActivity: br.com.psdurco.localradiofun/.MainActivity
/api/state: tracks 6, playing true
```

- Finding and fix: at cold boot the MediaStore still answered
  `Volume external_primary not found` (volume not mounted yet), leaving the
  library empty until the next cycle. Added a receiver for
  `MEDIA_MOUNTED`/`MEDIA_SCANNER_FINISHED`/`MEDIA_UNMOUNTED` and a 5 s scan
  retry when the last scan failed.

## 6. Bluetooth

- Emulator: the adapter exists and is off → screen shows "BT desligado";
  `LRF-Bluetooth` logs the disable attempt at service start and in the
  `STATE_ON` receiver. The emulator radio cannot be turned on, so turning off
  an enabled adapter was not measured here; on real hardware the path is
  `BluetoothOff.disable` (same code).

## 7. Release build (v0.2.0 / v0.3.0)

- Keystore: `keystore/lrf-release.jks`, RSA 4096, alias `lrf`, 10,000 days,
  DN `CN=Paulo S. Durco, OU=LRF - Local Radio Fun, O=PSDurco, L=Santa Barbara d Oeste, ST=SP, C=BR`;
  certificate SHA-256 `53:CA:4E:10:…:F8:E9`.
- `apksigner verify` → valid signature; `applicationId` unchanged
  (`br.com.psdurco.localradiofun`), versionName 0.3.0 (versionCode 3).
- Installed over the previous release build (same key), permission dialog →
  grant, library 6 MP3, playback, queue test (section 2), web page and API
  confirmed; screenshots regenerated in English with documentation
  addresses.



- Keystore: `keystore/lrf-release.jks`, RSA 4096, alias `lrf`, 10,000 days,
  DN `CN=Paulo S. Durco, OU=LRF - Local Radio Fun, O=PSDurco, L=Santa Barbara d Oeste, ST=SP, C=BR`;
  certificate SHA-256 `53:CA:4E:10:…:F8:E9`.
- `apksigner verify` → valid signature; `applicationId` unchanged
  (`br.com.psdurco.localradiofun`), versionName 0.2.0 (versionCode 2).
- Installed as a fresh install (debug signature removed first), permission
  dialog → grant, library 6 MP3, playback, queue test (section 2), web page
  and API confirmed; screenshots regenerated with documentation addresses.

## 8. LAN access with an emulator (NAT)

The emulator uses a NATed guest network; the guest address is not reachable
from the LAN (example guest address: `192.0.2.16`). To test with a phone on
the LAN:

```
adb forward tcp:8090 tcp:8090
python3 tools/lan_bridge.py 8089 8090          # 0.0.0.0:8089 -> 127.0.0.1:8090 on the host
adb shell am start -n br.com.psdurco.localradiofun/.MainActivity \
    --es public_url http://192.0.2.10:8089
```

`curl http://192.0.2.10:8089/api/state` (documentation address) returned 200
with the full state through the host bridge. On a real device the QR uses the
device's own LAN address and none of this is needed.


## 9. Localization (v0.3.0)

- Emulator locale en-US (before): main screen and web page served English
  strings ("Now playing", "Permissions required", "BT off", "Cable only",
  "Next in the queue", …); web page with `navigator.language` en-US shows
  "on air / Refresh / Now playing".
- System locale switched to pt-BR through TV Settings (`LanguageActivity`):
  after returning to the app, all screen strings appear in Portuguese
  ("Tocando agora", "Próximas na fila", "BT desligado", "Wi-Fi ligado",
  "Usar só cabo", "Acesse pelo celular ou tablet"); web page with browser
  language pt-BR shows "no ar / Atualizar / Tocando agora / Rede".
- Locale restored to en-US afterwards.

## 10. Wi-Fi off / cable-only (v0.3.0)

Tested on the emulator (API 30, Wi-Fi `wlan0` as 192.0.2.16, no Ethernet):

- `POST /api/wifi {"onlyCable": true}` → `{"ok":true,"onlyCable":true,
  "canToggle":false}`; `wifi_only_cable=true` logged; log line
  `LRF-Wifi: Android 10+ nao permite desligar o Wi-Fi pelo app`.
- State after enabling: `wifi {enabled:true, onlyCable:true, canToggle:false}`,
  `net.interface=null, net.type=null` (Wi-Fi ignored; no Ethernet present, so
  without the dev `public_url` override the QR is hidden). Screen shows
  "Wi-Fi on (manual)" and the checked "Cable only" box.
- `POST /api/wifi {"onlyCable": false}` → back to `wlan0`/`wifi`.
- With `onlyCable=true`, `adb shell svc wifi disable` → `wifi.enabled=false`;
  `svc wifi enable` → receiver logs
  `Wi-Fi religado com 'so cabo' ativo — tentando desligar de novo` and calls
  `WifiOff.disable` again (blocked on API 30 as expected).
- On Android 9 and older `WifiManager.setWifiEnabled(false)` is allowed, so
  the same code path turns Wi-Fi off (cannot be exercised on API 30; the call
  is guarded by `Build.VERSION.SDK_INT < 29`).


## 11. DJ name and responsive web page (v0.4.0)

API (`/api/add`):
- no `dj` or blank `dj` → `{"ok":false,"error":"dj_required"}` (no queue change);
- `{"id":..., "dj":"  psdurco\u0001  "}` → `{"ok":true,"dj":"psdurco",...}` (trimmed, control chars removed);
- a 40-char name is cut to 24 chars;
- `/api/state` returns `current.dj` and `queue[].dj`.

Web page (real browser, `browser-use` Chrome with CDP device metrics):
- New "Name" field (`#djName`, maxlength 24, placeholder "Seu nome" / "Your
  name"). With an empty name, clicking `+ Adicionar` does not call
  `/api/add`: the field is marked invalid, receives focus and the toast says
  "Preencha o nome para adicionar músicas." — queue count stays 0.
- Typing `psdurco` stores `localStorage['lrf_dj_name'] = 'psdurco'`; adding
  then shows the toast "Adicionado à fila: Sidney Bechet - I Got Rhythm - DJ
  pscurco" and the playlist entry "Sidney Bechet - I Got Rhythm - DJ pscurco".
- After `location.reload()` the field is pre-filled with the saved name.
- Now playing and queue items display `<title> - DJ <name>`; a random pick
  displays `<title> - DJ LRFun`.
- Responsive check (device metrics 1x, mobile emulation below 820 px):
  widths 320, 360, 412, 480, 600, 768, 820, 900, 1024, 1280, 1440 and 1920 —
  `documentElement.scrollWidth == innerWidth` and no element extends beyond
  the viewport in any of them.

Playback with DJs (release build, short clips): queue received Clip 1/ana,
Clip 2/bruno, Clip 4/carla while Clip 1 played by random (DJ LRFun). States
showed Clip 1 → DJ ana, Clip 2 → DJ bruno, Clip 4 → DJ carla, each leaving the
queue as it started; pre-load 7.53 s / 7.55 s / 7.59 s, switch 2 ms; after the
queue emptied it returned to random with DJ LRFun.

## 12. Web layout refresh (v0.5.0)

- Network card removed from the web page (no `#onlyCable` / `#netInfo` in the
  DOM; `app.js` no longer renders or handles it). Cable-only/Wi-Fi settings
  stay on the app screen; `/api/wifi` remains available.
- Card order verified in a real browser (desktop 1280×963 and mobile
  420×932): `Add music` (Name + search) first, `Now playing` second,
  `Playlist` last — DOM labels `['Add music 193 MP3', 'Now playing',
  'Playlist 3']`; the first card contains `#djName`, the second has
  `#nowTitle`, the last has `#queueList`.
- Functional flow re-checked: folder navigation (root → Internal storage →
  Brega), `+ Adicionar` with the saved name → toast "Added to the queue:
  Amado Batista - Princesa - DJ psdurco", queue grew 2 → 3; playlist items
  keep the DJ suffix; now playing shows "… - DJ LRFun".
- Responsive matrix 320, 360, 412, 480, 600, 768, 820, 900, 1024, 1280, 1440,
  1920 px: `scrollWidth == innerWidth` and zero overflowing elements.
- Release APK 0.5.0 (same release key) installed over 0.4.0 on the emulator:
  library of 193 MP3 loaded, playback running, version reported as 0.5.0.
- Screenshots `04-web-desktop.png` / `05-web-mobile.png` regenerated with the
  new card order; `03-main-tv.png` updated to v0.5.0.

## 13. Random pick appended to the playlist and pre-loaded (v0.6.0)

Emulator Android TV 11 (API 30), release APK 0.6.0 (same release key, installed
over 0.5.0), library of 400 MP3 (MediaStore). No queue manipulation except the
manual `POST /api/add` in the second check.

- `/api/state` polled every 0.2 s plus `adb logcat -s LRF-Player:V`:

```
  0.00s Almir Sater - Um Violeiro Toca | pos=19629/219272 rem=199.64s | mode=random | q=0
189.72s Almir Sater - Um Violeiro Toca | pos=209338/219272 rem=  9.93s | mode=random | q=1 head=Almir Sater - Tocando em Frente dj=LRFun
199.86s TROCA -> Almir Sater - Tocando em Frente (pos=222 dur=209554 mode=random q=0)
399.36s Almir Sater - Tocando em Frente | pos=199715/209554 rem=  9.84s | mode=random | q=1 head=Wesley Safadão - Ar Condicionado no 15 dj=LRFun
409.32s TROCA -> Wesley Safadão - Ar Condicionado no 15 (pos=89 dur=168307 mode=random q=0)
```

- Logcat for those two transitions:

```
00:35:41.378 sorteio adicionado a playlist: internal/MPB/Almir Sater - Tocando em Frente.mp3
00:35:41.384 preload: proxima aberta (sorteio) internal/MPB/Almir Sater - Tocando em Frente.mp3 [DJ LRFun]
00:35:51.359 troca (preload): internal/MPB/Almir Sater - Tocando em Frente.mp3 [DJ LRFun]
00:35:51.360 troca executada em 1 ms apos o fim da faixa anterior
00:39:11.052 sorteio adicionado a playlist: internal/Sertanejo/Wesley Safadão - Ar Condicionado no 15.mp3
00:39:11.060 preload: proxima aberta (sorteio) internal/Sertanejo/Wesley Safadão - Ar Condicionado no 15.mp3 [DJ LRFun]
00:39:20.897 troca (preload): internal/Sertanejo/Wesley Safadão - Ar Condicionado no 15.mp3 [DJ LRFun]
00:39:20.899 troca executada em 1 ms apos o fim da faixa anterior
```

  The random pick is appended to the playlist 9.9 s / 9.8 s before the end
  (first tick after the 10 s threshold), pre-loaded 6–8 ms later, promoted on
  completion in 1 ms, and `mode` stays `random` (`Entry.auto`).
- Manual add during random mode: `POST /api/add
  {"id":"internal/Jazz/Billie Holiday - Strange Fruit.mp3","dj":"teste"}` →
  `{"ok":true,"queue":1}`; state showed the item with `dj: teste`. Pre-load
  used the queue head (no random pick added), 9.53 s before the end, switch
  2 ms, `mode: queue`. After that queue emptied, the next random pick was
  appended to the playlist again (9.94 s before the end) and promoted in 2 ms
  with `mode: random`:

```
00:41:59.688 preload: proxima aberta (fila) internal/Jazz/Billie Holiday - Strange Fruit.mp3 [DJ teste]
00:42:09.219 troca executada em 2 ms apos o fim da faixa anterior
00:44:58.865 sorteio adicionado a playlist: internal/Rock-Nacional/Raul Seixas - Metamorfose Ambulante.mp3
00:44:58.871 preload: proxima aberta (sorteio) internal/Rock-Nacional/Raul Seixas - Metamorfose Ambulante.mp3 [DJ LRFun]
00:45:08.809 troca executada em 2 ms apos o fim da faixa anterior
```

## 14. Skip button and time announcement (v0.7.0)

Emulator Android TV 11 (API 30), locale switched to pt-BR via
`com.android.tv.settings/.system.LanguageActivity`; release APK 0.7.0 (same
release key, installed over 0.6.0), library of 400 MP3.

- Skip (`POST /api/skip`) with an empty queue → random pick appended to the
  playlist and started (`mode: random`, queue 0):

```
skip: fila vazia, sorteio adicionado a playlist: internal/Pop-Internacional/Cher - Believe.mp3
skip: pulando internal/Sertanejo/Zé Neto & Cristiano - Notificação Preferida.mp3 (sorteio na fila) (fila 1)
fila: internal/Pop-Internacional/Cher - Believe.mp3 [DJ LRFun] (restam 0)
```

- Skip with one queued song (`POST /api/add` `Billie/Dave Brubeck - Take Five`
  with `dj: teste`, queue 1) → queued song started with its DJ:

```
skip: pulando internal/Pop-Internacional/Cher - Believe.mp3 (fila 1)
fila: internal/Jazz/Dave Brubeck - Take Five.mp3 [DJ teste] (restam 0)
```

- Web: `GET /icons/skip-next.svg` → 200 `image/svg+xml` 294 B (unknown icon
  and path traversal → 404); browser click on the `>>` icon changed the now
  playing title (Dave Brubeck - Take Five - DJ teste → Bezerra da Silva - Eu
  Não Sou Santo - DJ LRFun) and toasted "Pulando para a próxima…"; 360 px
  viewport: `scrollWidth == innerWidth == 360`, 0 overflowing elements.
- Time announcement at `interval: 1` (pt-BR, `com.google.android.tts`):
  TTS ready; `02:04_pt.wav` (139,964 B) generated ahead with text
  "São 2 horas e 4 minutos"; slot fired and voice played over the ducked
  music; queue stayed 0 and the current track kept advancing; next file
  generated right after the voice ended:

```
hora: ligado a cada 1 min
hora: TTS pronto (com.google.android.tts)
hora: arquivo gerado 0204_pt.wav (139964 B) texto="São 2 horas e 4 minutos"
hora: slot 02:04 -> 0204_pt.wav (arquivo pronto)
hora: anunciando 02:04 (0204_pt.wav, 2915 ms) por cima da musica (voz +10 dB, musica em 8%)
hora: aviso concluido; gerando o proximo (02:05)
hora: arquivo gerado 0205_pt.wav (139484 B) texto="São 2 horas e 5 minutos"
```

- Upgrade purge (`time_audio_rev`): on the first start of the new build the
  old WAVs were deleted (`hora: 2 audio(s) antigo(s) apagado(s)` — the
  02:02/02:03 files from the previous run).
- Validation: `GET /api/skip` and `GET /api/time` → 405; invalid JSON on
  `/api/time` → 400; app restart (`am force-stop` + start) → 0.7.0 playing 400
  MP3 again. Time announcement left disabled with interval 10 on the emulator.

## 15. Time announcement follows local timezone/locale (v0.7.1)

- Emulator locale pt-BR and timezone set to `America/Sao_Paulo`
  (`cmd alarm set-timezone America/Sao_Paulo`, `auto_time_zone=0`, `date`
  showing `-03` / 23:07, matching the host clock). Release APK 0.7.1 installed
  over 0.7.0 (same release key).
- On start the old WAVs were purged (`hora: 3 audio(s) antigo(s) apagado(s)`)
  and a new slot was generated ahead; with `interval: 1` the next slot file was
  `2307_pt.wav`:

```
hora: arquivo gerado 2310_pt.wav (136124 B) texto="São 11 horas e 10 minutos"
hora: arquivo gerado 2307_pt.wav (143084 B) texto="São 11 horas e 7 minutos"
hora: slot 23:07 -> 2307_pt.wav (arquivo pronto) [America/Sao_Paulo, pt-BR]
hora: anunciando 23:07 (2307_pt.wav, 2980 ms) por cima da musica (voz +10 dB, musica em 8%)
hora: aviso concluido; gerando o proximo (23:08)
hora: arquivo gerado 2308_pt.wav (139484 B) texto="São 11 horas e 8 minutos"
```

- `/api/state`: `time` now includes `zone: "America/Sao_Paulo"` and
  `locale: "pt-BR"`; `next` and `last` are in local time (23:07). After the
  test the announcement was disabled with interval 10 and playback kept
  running (queue empty, random mode).

## 16. Expressive speech with an external TTS engine (v0.7.2)

- Hightv UP+ (Android 10, armeabi-v7a, no TTS engine initially): installed
  **eSpeak NG 1.52.0** (`com.reecedunn.espeak`, F-Droid APK 10,446,659 B,
  sha256 `0a7822fec54d7f7ae759ffedc9afeaa77f809587b171fb2101998787821ec790`)
  and set it as default engine:
  `settings put secure tts_default_synth com.reecedunn.espeak`. No other
  package was added; LRF APK stays pure Java (no TTS model/AI inside).
- Release APK 0.7.2 installed over 0.7.1 on the TV Box; log:

```
hora: 2 audio(s) antigo(s) apagado(s)
hora: TTS pronto (com.reecedunn.espeak)
hora: TTS idioma pt_BR (code 2)
hora: arquivo gerado 2341_pt.wav (154604 B, pt_BR, pitch=1.05, rate=1.02) texto="Boa noite! São 11 horas e 41 minutos!"
hora: slot 23:41 -> 2341_pt.wav (arquivo pronto) [America/Sao_Paulo, pt-BR]
hora: anunciando 23:41 (2341_pt.wav, 3504 ms) por cima da musica (voz +10 dB, musica em 8%)
hora: aviso concluido; gerando o proximo (23:42)
hora: arquivo gerado 2342_pt.wav (167492 B, pt_BR, pitch=1.0899999, rate=1.04) texto="Boa noite! São 11 horas e 42 minutos!"
```

- Emulator (Google TTS) with 0.7.2: 8 old WAVs purged; `2350_pt.wav`
  (216,524 B, pt_BR code 1, pitch=1.05, rate=1.02) generated with the new
  phrase and parameters.
- Expressive variation is text + standard `pitch`/`rate` TTS parameters
  (`voiceParams`), no extra library; time disabled with interval 10 on both
  devices after the tests.

## 17. Settings, login, jingles, DJ mode, volume, normalization (v0.8.0)

- Emulator Android TV 11 (API 30) and real TV Box (Android 10, armv7),
  release APK 0.8.0 installed over 0.7.2 with the same release key.
- Settings dialog: login toggle with fixed users `Local`/`Radio`/`Fun` and
  8-character random token; QR Code includes `?u=...&p=...`; web client opens
  with login overlay; without credentials `/api/state` returns 401, with
  credentials 200; HTML/CSS/JS stay public. New password generated.
- Spoken time with jingles: morning/afternoon/evening MP3 selected in Settings
  plays first and the TTS slot is generated as `_h.wav` (hours only); without
  jingle the greeting phrase is used; audio revision 5 purged old WAVs.
- DJ mode: toggle on shows the DJ tab; named playlists with start/end daily
  window, items, save/edit/delete/queue-now/export/import plain text; playlist
  enqueued in window, random mode outside; playlists persisted in app private
  storage (`dj_playlists.json`); server search extends to all library folders
  when DJ mode is on and is restricted to `Musicas`/`Music` when off.
- Device volume: slider visible when DJ mode enabled; `POST /api/volume`
  changes `AudioManager` `STREAM_MUSIC`; state reports `volume.level/max`.
  Normalizer: per-track RMS measured (3 × 4 s windows), target -16 dBFS,
  attenuation/enhancer applied to music and TTS; logs `LRF-Norm`.
- i18n: app and web strings verified in en-US and pt-BR (key parity for all
  tabs, settings labels, login, DJ editor, volume, time).

## 18. v0.8.1 features, emulator verification and final APK

- Build 0.8.1 (versionCode 11): Settings adds **Android Conf**, **Enable
  developer mode (USB + network ADB)** and **Fix IP** with **Current IP**;
  D-pad/mouse focus navigation; web DJ editor folder browser and **Added**
  disabled button; server-side duplicate protection; playback snapshot and
  resume across restart/reboot; `LEANBACK_LAUNCHER` filter and boot/launcher
  helpers; `DevMode`, `NetworkFixer` classes.
- Emulator (Android TV 11, API 30, en-US for screenshots, pt-BR for logic
  tests, test library 18 MP3 from real tracks + jingles):
  - **Fix IP** without root: toast/status "Could not fix the IP; keeping
    DHCP."; network untouched and playback continued (`LRF-NetFix` logged no
    `su`); with current IP displayed as `Wi-Fi · 192.0.2.10` under
    `public_url` override.
  - **DJ editor**: Library → Internal storage → Musicas → Anos 80 → track
    added; button changed to **Added** (disabled) in folder list and in search
    results; removing from playlist re-enabled `+ Add`; text search `Bom dia`
    also showed disabled state for selected track; server save/import
    deduplication by id tested via API.
  - **Persistence/resume**: playlist `__EMU_RESUME__` (long track + two short
    tracks) saved and queued; after app restart resumed same track at 10,409
    ms with queue intact; after a full emulator reboot resumed same long track
    at 10,071 ms, queue restored once (no duplicate enqueue), playlist present
    in `/api/dj/list`, LRF resumed as HOME and new boot log showed LRF-Player
    `retomando: ... em 10071 ms [DJ __EMU_RESUME__] (fila 2)`.
  - **Web UI** (English via navigator language): desktop 1280x963, mobile
    420x932@2, DJ editor with folder browser and Added disabled; screenshots
    saved under `docs/screenshots/03,04,05,06,07,08`.
  - **Final APK install policy**: all critical network/UI/persistence tests
    were executed on the emulator before installing the final release build on
    the real TV Box.
- Rooted TV Box (Android 10/API 29, armv7, 1280x720):
  - Static IP for both interfaces: Ethernet 192.0.2.69/22 via
    `/data/misc/ethernet/ipconfig.txt`; Wi-Fi via `WifiConfigStore.xml`
    `IpConfiguration`; `dumpsys ethernet` shows `IP assignment: STATIC`;
    connectivity and DNS verified after reboot; ADB 5555 and HTTP 8090 answer
    on both addresses (documentation uses RFC 5737 addresses only).
  - Developer mode: one click enabled Developer options, USB debugging,
    `persist.adb.tcp.port=5555` (and service prop/adbd restart); state
    persisted and was re-applied at boot; network shown in toast/status.
  - Launcher/boot: boot autorun package and HOME role restored by the service;
    LRF opened on top at boot (YouTube autostart no longer triggers); D-pad
    focus/OK navigation and mouse clicks verified on screen; Android Conf
    opened Android TV settings.
  - TTS: installed eSpeak NG 1.52.0 (`com.reecedunn.espeak`), set default
    engine; voice data extracted on first use (`app_voices/espeak-ng-data`);
    selected **Female / Variant 3** (`f3`) in eSpeak settings; generated WAV
    for "Boa noite! São 6 horas e 30 minutos!" measured 2.71 s and median
    fundamental frequency ~232 Hz (previous male slots ~97–112 Hz); spoken
    at slot time with ducking, normalized voice; `ttsReady: true`,
    `ttsUnavailable: false`, `nextReady: true`.
  - Final release `apk/LRF-v0.8.1-release.apk` (and debug
    `apk/LRF-v0.8.1-debug.apk`) installed; library 228 tracks playing, volume
    12/15, time active every 10 min, static IPs active, HOME = LRF, ADB 5555.
- Git: playlists/MP3s remain ignored (`*.mp3`, `playlist/`, `test-music/`);
  `apk/` with release/debug APK and SHA256SUMS is tracked; README and
  screenshots updated in English.

## 19. v0.9.0 — 30 s playlist refill, 10 s preload, 1 s crossfade

- Build 0.9.0 (versionCode 12). Emulator (Android TV 11, API 30, pt-BR):
  library of short test clips (8 × 45 s + 1 × 8 s) in `Musicas/Teste`.
- Logs observed across consecutive random transitions (45 s tracks):
  - `sorteio adicionado a playlist (faltando 29 s para o fim de ...): ... [DJ LRFun]`
    — `/api/state` queue showed the sorted entry with `dj: LRFun`,
    `auto: true` at ~29.3 s remaining;
  - `preload: proxima aberta (cabecalho lido, sorteio) ... [DJ LRFun]` at
    <= 10 s remaining (9.4 s on the 500 ms tick);
  - `crossfade: ... comecando faltando 1000 ms ... (fade-in 300 ms, fade-out
    900 ms)` — exact 1000/1001 ms on every transition after the scheduled
    trigger;
  - `troca (preload): ... (ja tocando desde o crossfade, fade 1.00)` and
    `troca executada em 1–2 ms apos o fim da faixa anterior`.
- Short clip (8 s): refill right at start (`faltando 8 s`), next pre-loaded
  immediately, crossfade and promotion worked.
- No-silence check: recorded the host monitor (`sink.monitor`, 48 kHz) for
  9.2 s across a transition; 50 ms RMS envelope minimum −28.9 dB, median
  −18.1 dB — no drop near silence during the crossfade.
- Queue order with a user song added during random mode: auto pick (Teste 5,
  DJ LRFun) played first, then user song (Teste 7, DJ paulo, mode `queue`);
  at 29 s before the end of Teste 7 a new random pick (Teste 8) was inserted
  into the playlist. Skip (`POST /api/skip`) during playback promoted the
  queue head (Teste 8) and kept `mode: random`.
- Web client (pt-BR, desktop/mobile 320..1920 no horizontal overflow):
  playlist item rendered `Teste 3 - DJ LRFun` with the `sorteio` badge;
  toast `Sorteio adicionado à playlist: Teste 3 - DJ LRFun` appeared when the
  pick was inserted; i18n pt/en key parity 106/106.
- Final release installed on the TV Box (`192.0.2.70`, Android 13) over
  the previous release (same signing key) and verified playing.

## 20. v0.9.1 — web DJ tab controls, start-only playlists, punctual playlists

- Build 0.9.1 (versionCode 13). Emulator (Android TV 11, API 30, pt-BR) with
  library: `Musicas/Teste` (8 × 45 s + 1 × 8 s) and `Vinhetas` (Bom dia, Boa
  tarde, Boa noite).
- Web client layout: DOM checks show `timeOn`, `timeEvery`, `timeInfo`,
  `volumeRange`, `volumeVal`, `jingleFolder`, `jingleFolderSave`, `vinDia`,
  `vinTarde`, `vinNoite` inside `#viewDj` only, none inside `#viewRadio`; no
  `djEnd` field in the playlist editor (labels: Nome, Início).
- Jingles folder: typed `Vinhetas` → toast "Pasta de vinhetas salva.",
  field normalized to `internal/Vinhetas`, state `time.jingleFolder` updated,
  selects populated with the three jingles; datalist suggested
  `internal/Musicas, internal/Musicas/Teste, internal/Vinhetas`.
- Jingle pickers: saving dia/tarde/noite returned toast "Vinheta salva." and
  state showed `vinhetas.dia/tarde/noite` with `active: true`.
- Volume slider in DJ tab: moved to 11 → `state.volume.level = 11` (73%).
- Spoken time in DJ tab: toggled off/on (toasts), interval 15 min saved;
  state `time.enabled=true, interval=15`.
- Playlist editor UI: created `__UI_TESTE__` with start `03:33`; list rendered
  `03:33 · 0 faixa(s)` (no end time); folder browser (data-djbrowse) navigated
  Internal → Musicas → Teste.
- Export/import: export text contains only `nome`/`inicio` + tracks; import
  with legacy `fim:` ignored it (start `04:05`, 2 tracks resolved).
- Scheduling on emulator (clock 16:21): PL A (`16:23`, Teste 1 + Teste 2) and
  PL B (`16:24`, Teste 3):
  - 16:23:00 PL A started exactly on time (interrupting random Teste 3),
    playing Teste 1 [DJ PL A] then Teste 2 [DJ PL A];
  - 16:24:00.001 PL B fired: log `DJ: playlist "PL B" pontual agora —
    interrompendo internal/Musicas/Teste/Teste 2.mp3 [DJ PL A] e enfileirando
    1 faixa(s)`; current changed to Teste 3 [DJ PL B] while PL A was still
    playing (Teste 2 had 29 s left); queued auto/planned items removed;
  - 16:24:45 (after PL B's last song) radio returned to random mode
    (Teste 7 [DJ LRFun]) with the 30 s refill/preload/crossfade chain intact.
- Responsive check of the new DJ tab: 320, 360, 420, 768, 1280, 1920 px — no
  horizontal overflow; i18n pt/en parity 118/118.
- Screenshots (English, emulator en-US, documentation IP `192.0.2.10` via
  `public_url`, demo library 16 MP3 in `Musicas/Anos80`, `Musicas/MPB`,
  `Musicas/Anos90` + 3 jingles in `Vinhetas`): regenerated
  `docs/screenshots/03-main-tv.png` (v0.9.1), `04-web-desktop.png`,
  `05-web-mobile.png` (Radio tab without volume/time), `08-web-dj.png` (DJ
  tab: Friday Night Rock playlist + Voice, jingles and volume card with
  Announce time 15 min, volume 80%, jingles folder `internal/Vinhetas` and
  Bom dia/Boa tarde/Boa noite selected) and added
  `09-web-dj-editor.png` (Edit playlist: Name + Start only, folder browser
  with Added disabled tracks and Playlist songs).
- Final release installed on the TV Box (`192.0.2.70`, Android 13) over
  0.9.0 (same signing key) and verified playing.

## 21. v0.10.0 — random-pick music folder, hour files, jingle after the hour, folder pickers

- Build 0.10.0 (versionCode 14). Signed release installed on the Android TV 11
  emulator (API 30, pt-BR, MediaStore mode) over 0.7.2 with the same release
  key. Test library: `Musicas/anos 80` (3 MP3), `Musicas/MPB` (2), `Efeitos`
  (3), `Vinhetas` (Bom dia, Boa tarde, Boa noite, Neutras 1–3, Hora
  Certa/Hora certa = 7), `Horarios` (HH_MM.wav/.mp3 files for the test
  minutes), `HorasWav` (only `15_40.wav`) — 18 MP3 in the library + WAVs.
- **Music folder for the random pick** (`POST /api/settings`):
  - `{"musicFolder":"internal/NaoExiste"}` → `{"ok":false,"error":"bad_folder"}`;
  - `{"musicFolder":"internal/Musicas/anos 80"}` → `{"ok":true,"randomPool":3}`,
    state `musicFolder=internal/Musicas/anos 80`, `randomPool=3`;
  - four `POST /api/skip` in a row played only `Musicas/anos 80/track_10/11/12`
    (log `skip: fila vazia, sorteio adicionado a playlist:
    internal/Musicas/anos 80/track_12.mp3`); `GET /api/search?q=vinheta` still
    returned 10 tracks / 3 folders (search and DJ mode keep the whole library);
  - `{"musicFolder":"internal/Musicas"}` → `randomPool=5` (includes subfolders).
- **Hour files folder** (`POST /api/time {"hourFolder":"internal/Horarios"}` →
  `hourFiles: 13`, `nextSource: folder`):
  - 15:19:45 pre-load log `hora: pre-carregado slot 15:20 (vinheta antes=nenhuma,
    hora=arquivo da pasta 15_20.wav, vinheta depois="Vinheta neutra 1")`;
  - 15:20:00.142 `hora: anunciando 15:20 ... (musica em 15%, hora e vinheta em
    80%)`; `hora: tocando hora 15_20.wav (2792 ms; ganho 1.04 = 0.4 dB;
    enhancer 37 mB; volume 80%)`; `hora: tocando vinheta depois "Vinheta
    neutra 1" (8072 ms ... volume 80%)`; 15:20:11.070 `aviso 15:20 concluido;
    pre-carregando o proximo (15:21)` → `pre-carregado slot 15:21 (... hora=
    arquivo da pasta 15_21.mp3, vinheta depois="Bom dia")`. No TTS file was
    generated for either slot (TTS was never initialized).
  - MP3 hour file also works: 15:21 played `15_21.mp3` with the fixed `Hora
    certa` jingle after turning **Jingle after the time** off.
  - Greeting jingle + hour file + random after jingle at 15:24: `vinheta
    antes="Boa tarde"` → `15_24.wav` → `Hora certa` (random from the 7
    candidates excluding the one just played); `LRF-Player: duck ligado: musica
    em 15%` at 15:24:00.445 and `duck desligado: musica em 100%` at 15:24:09.362.
- **TTS fallback** (`hourFolder=internal/Efeitos`, no HH_MM files):
  - 15:21:45 `arquivo TTS gerado 1522_pt.wav (217724 B, pt_BR, pitch=1.17,
    rate=1.12) texto="Boa tarde! São 3 horas e 22 minutos!"` (15 s pre-load),
    played at 15:22:00 (4535 ms, volume 80%) + fixed `Hora certa` jingle;
    15:22:07 next slot generated right after the announcement ended
    (`1523_pt.wav`).
  - With a greeting jingle configured (`vinhetas.tarde = Boa tarde`), the TTS
    phrase is hours-only (`1523_pt_h.wav`, `texto="São 3 horas e 23 minutos!"`);
    chain: `Boa tarde` (3344 ms) → `1523_pt_h.wav` (3235 ms).
- **Pure-WAV folders** (`HorasWav` with only `15_40.wav`): `/api/browse?path=
  internal` lists `('HorasWav', 0, 1)` (0 MP3 · 1 WAV) and `POST /api/time
  {"hourFolder":"internal/HorasWav"}` returned `ok:true, hourFiles:1`.
- **Web client**: footer shows `· v0.10.0` (desktop/mobile/TV); DJ tab card
  "Radio, voice, jingles and volume" shows all pickers; picker flow tested in
  the browser: opened music folder picker at `Musicas/anos 80`, crumb to
  `Musicas`, selected `MPB` → toast "Pasta de músicas salva (2 MP3 no sorteio).",
  state `musicFolder=internal/Musicas/MPB`, `randomPool=2`; jingle picker
  (track mode) searched `vinheta` and picked `Vinheta neutra 2` → toast
  "Vinheta da hora certa salva."; toggle off/on → toasts and state; hour folder
  picker at `internal/Horarios`; search box returns folders + songs. i18n
  pt-BR/en parity 155/155 (`node --check` ok).
- **Responsiveness**: 320, 360, 375, 420, 768, 1280, 1920 px — Radio tab, DJ
  tab and open picker: `scrollWidth == innerWidth` at every width.
- **Screenshots** regenerated in English (emulator en-US, documentation IP
  `192.0.2.10` via `public_url`, demo playlist "Friday Night Rock" + track with
  DJ Ana): `03-main-tv.png`, `04-web-desktop.png`, `05-web-mobile.png`,
  `08-web-dj.png`, `09-web-dj-editor.png` and new `10-web-folder-picker.png`.
- **Release artifacts**: `apk/LRF-v0.10.0-release.apk` (644,691 B, sha256
  `c317c67c...7212f`, apksigner cert `53:ca:4e:10...f8e9`),
  `apk/LRF-v0.10.0-debug.apk` (783,333 B, sha256 `75624579...0ea4`) and
  `apk/SHA256SUMS`.
- **TV Box TX9** (192.0.2.70, Android 13): `adb install -r` over 0.9.1
  (same key); `/api/state` showed `version 0.10.0`, 228 tracks (allfiles:
  `Musicas` 222 + `Vinhetas` 6); `POST /api/settings {"musicFolder":
  "internal/Musicas"}` → `randomPool 222`; a skip played
  `internal/Musicas/Rock 70 80 90/track_15.mp3`; the TV screen shows
  `LRF — Local Radio Fun · v0.10.0` and `http://192.0.2.70:8090`.

## 22. v0.11.0 — 192 spoken hour files (all 10/15/30/60-min slots), beep → greeting → hour → jingle drawn during the hour

- **Hour files**: 24 full-hour voice files generated locally with XTTS-v2
  (bright female pt-BR reference, `ref_francisca_bright.wav`, speed 1.05/1.08,
  temperature 0.70/0.78), post-processed (trim, RMS −16 dBFS, peak −1 dBFS,
  8 ms fades) and saved as 24 kHz mono PCM16 WAV `00_00.wav` … `23_00.wav` in
  `playlist/Vinhetas/Hora Certa/` (outside git) next to the `Hora certa.mp3`
  beep: `00_00` "Meia-noite!", `01_00` "Uma hora!", `02_00` "Duas horas!", …
  `11_00` "Onze horas!", `12_00` "Meio-dia!", `13_00` … `23_00` (12-hour
  Brazilian style), voice only, no greeting. whisper.cpp (large-v3-turbo, pt)
  transcribed all 24 correctly (0.77–1.16 s each; e.g. `00_00` "Meia noite.",
  `12_00` "MEIODIA", `21_00` "Nove horas.", digits like "3 horas." for
  "Três horas.").
- **Emulator (Android TV 11, API 30, release 0.11.0)** with the 24 WAVs +
  `Hora certa.mp3` pushed to `/sdcard/Vinhetas/Hora Certa/` and configured:
  `hourFolder=internal/Vinhetas/Hora Certa` (`hourFiles: 24`),
  `jingleHora=.../Hora certa.mp3`, `jingleFolder=internal/Vinhetas`,
  `vinhetas` Bom dia / Boa tarde / Boa noite, `jingleAfter=true`,
  `interval=1`; clock set to 16:58:30 (America/Sao_Paulo) to exercise a TTS
  slot and a full-hour file slot. Logs (`LRF-Time` + `LRF-Player`):
  - 16:59 slot (no `16_59` file → TTS, greeting configured):
    `16:58:45 pre-carregado slot 16:59 (bip="Hora certa", saudacao="Boa tarde",
    hora=TTS 1659_pt_h.wav, vinheta depois=sorteio durante a hora)`;
    `16:59:00.431 anunciando 16:59 ... (musica em 15%, hora e vinheta em 80%)`;
    `16:59:00.432 tocando bip da hora certa "Hora certa" (2743 ms ...)` +
    `duck ligado: musica em 15%`; `16:59:03.158 tocando saudacao "Boa tarde"
    (3344 ms)`; `16:59:06.499 vinheta depois da hora sorteada durante a fala:
    "Boa noite" (3370 ms; preparada em 4 ms ...)` + `tocando hora
    1659_pt_h.wav (3595 ms ...)`; `16:59:10.132 tocando vinheta depois
    (sorteada durante a hora) "Boa noite"`; `16:59:13.488 aviso 16:59
    concluido; pre-carregando o proximo (17:00)` → `pre-carregado slot 17:00
    (bip="Hora certa", saudacao="Boa tarde", hora=arquivo da pasta 17_00.wav,
    ...)`.
  - 17:00 slot (hour file `17_00.wav`): `17:00:00.476 anunciando 17:00 ...`;
    bip 2743 ms → `17:00:03.203 saudacao "Boa tarde" (3344 ms)` →
    `17:00:06.547 vinheta depois da hora sorteada durante a fala: "Bom dia"
    (3579 ms; preparada em 6 ms ...)` + `hora 17_00.wav (1034 ms)` →
    `17:00:07.596 vinheta depois "Bom dia"` (starts 15 ms after the hour
    ends — no gap).
  - `jingleAfter=false` (17:01): `pre-carregado slot 17:01 (bip="Hora certa",
    saudacao="Boa tarde", hora=TTS 1701_pt_h.wav, vinheta depois=desligada)`;
    chain bip → Boa tarde → TTS, no jingle after; `17:01:08.739 aviso 17:01
    concluido`, duck off.
  - No greeting jingles (`vinhetas` empty, 17:02): TTS phrase carries the
    greeting (`1702_pt.wav "Boa tarde! São 5 horas e 2 minutos!"`), plan
    `saudacao=nenhuma`; chain bip → TTS (4135 ms) → after "Boa noite" drawn at
    `17:02:03.095` (prepared in 4 ms) and played at `17:02:07.246`.
- **Web client**: labels/hints updated (Time jingle (beep) "plays first…",
  Jingle after hint, hour folder hint with `00_00.wav`); footer `· v0.11.0`;
  i18n parity 155/155 (`node --check` ok).
- **Screenshots** regenerated in English for v0.11.0 (emulator en-US,
  `192.0.2.10`): `03-main-tv.png`, `04-web-desktop.png`,
  `05-web-mobile.png`, `08-web-dj.png`, `09-web-dj-editor.png`,
  `10-web-folder-picker.png` (picker shows `Hora Certa · 1 MP3 · 24 WAV`).
- **TV Box TX9** (`192.0.2.70`, Android 13): the 25 files copied to
  `/sdcard/Vinhetas/Hora Certa/` (browse: `Hora Certa 1 MP3 · 24 WAV`),
  release 0.11.0 installed over 0.10.0 (same key), `hourFolder=internal/
  Vinhetas/Hora Certa` and `jingleHora=.../Hora certa.mp3` set (existing
  `jingleFolder=internal/Vinhetas`, `jingleAfter=true`, greeting jingles,
  `enabled=true`, `interval=10`, `musicFolder=internal/Musicas` kept);
  `/api/state`: version 0.11.0, 229 tracks, pool 222, next `15:00 · folder
  15_00.wav`. Live announcement at 15:00: `14:59:46 pre-carregado slot 15:00
  (bip="Hora certa", saudacao="Boa tarde", hora=arquivo da pasta 15_00.wav,
  vinheta depois=sorteio durante a hora)`; `15:00:00.103 anunciando 15:00`;
  bip 2742 ms + `duck ligado: musica em 15%`; `15:00:02.896 saudacao "Boa
  tarde" (3343 ms)`; `15:00:06.291 vinheta depois da hora sorteada durante a
  fala: "Vinheta neutra 3" (11781 ms; preparada em 33 ms ...)`;
  `15:00:06.302 tocando hora 15_00.wav (890 ms)`; `15:00:07.207 tocando
  vinheta depois "Vinheta neutra 3"`; `15:00:19.051 aviso 15:00 concluido;
  pre-carregando o proximo (15:10)` + `15:00:19.066 duck desligado: musica em
  100%`; next slot TTS generated at 15:00:19 (eSpeak NG `pt_PT`, "São 3 horas
  e 10 minutos!").
- **Release artifacts**: `apk/LRF-v0.11.0-release.apk` (645,453 B, sha256
  `334b7e0d...c5903`, apksigner cert `53:ca:4e:10...f8e9`),
  `apk/LRF-v0.11.0-debug.apk` (783,963 B, sha256 `922169a8...a1d6c`) and
  `apk/SHA256SUMS`.
- **Media sync on the TX9 after v0.11.0** (19/12): the app was already 0.11.0,
  but two media sets were still missing on the TV Box: `Musicas/Love Songs`
  (6 MP3, from the GatSw5d3eKY video) and `Vinhetas/Neutras/Vinheta neutra
  4..10.mp3` (7 MP3, from the 3UqhXflFflU pack). Copied with `adb push`
  (Wi-Fi; the 51 MB Love Songs set needed two runs, ~0.2–0.3 MB/s), then
  `content call --method scan_volume` + `POST /api/rescan`: `/api/state`
  showed version 0.11.0, 242 tracks, `musicFolder=internal/Musicas` →
  `randomPool 228`, `afterCandidates 14`; `/api/browse` listed `Love Songs`
  (6 MP3), `Neutras` (10 MP3), `Hora Certa` (1 MP3 · 24 WAV); the HTML client
  showed `Musicas · 228 MP3`, `Vinhetas · 14 MP3 · 24 WAV` and all 6 Love
  Songs tracks with "+ Adicionar".
- **Complete hour-file pack for every preset interval** (19/12, same day):
  168 more files generated for minutes `:10`, `:15`, `:20`, `:30`, `:40`,
  `:45`, `:50` of all 24 hours — **192 WAV in total** (`HH_00.wav` … from the
  first round plus `<Hora> e <minutos> minutos!`, e.g. `00_15.wav`
  "Meia-noite e quinze minutos!", `12_45.wav` "Meio-dia e quarenta e cinco
  minutos!", `18_10.wav` "Seis horas e dez minutos!") — 24 kHz mono PCM16,
  0.77–2.88 s, same XTTS-v2 female voice and post-processing. whisper.cpp
  validated 168/168 new files (digits accepted for numbers); a full re-check
  of all 192 files confirmed format (24 kHz/mono/16-bit), durations and
  content; coverage script: slots for intervals 10, 15, 30 and 60 min →
  `missing=[]` for all of them.
  - Copied to the TX9 (tar over adb: 168 files, 15.8 MB, ~128 s; extracted in
    `/sdcard/Vinhetas/Hora Certa/`; 192 WAV + 1 MP3 there). After
    `scan_volume` + `POST /api/rescan`: `/api/state` `hourFiles: 192`,
    `next 16:00 · folder 16_00.wav` (user's 60-min setting), browse `Hora
    Certa · 1 MP3 · 192 WAV`. Emulator also updated (`hourFiles: 192`).
  - Live emulator runs (release 0.11.0, clock set for the slot):
    • interval **10 min**, slot 18:10 → `18:09:45 pre-carregado slot 18:10
      (bip="Hora certa", saudacao="Boa noite", hora=arquivo da pasta
      18_10.wav, ...)`; `18:10:00.366 anunciando 18:10`; bip 2743 ms → `Boa
      noite` 3370 ms → `18:10:06.447 vinheta depois sorteada durante a fala:
      "Boa tarde" (3344 ms; preparada em 7 ms)` + `hora 18_10.wav (2096 ms)` →
      `18:10:08.582 vinheta depois "Boa tarde"` → `18:10:11.935 concluido,
      pre-carregando 18:20` → `pre-carregado slot 18:20 (... arquivo da pasta
      18_20.wav ...)`. No TTS used.
    • interval **15 min**, slot 18:30 → `pre-carregado slot 18:30 (... hora=
      arquivo da pasta 18_30.wav ...)`; `18:30:00.070 anunciando 18:30`; bip
      2743 ms → `Boa noite` 3370 ms → `18:30:06.158 sorteada "Vinheta neutra
      3" (11781 ms; preparada em 5 ms)` + `hora 18_30.wav (1970 ms)` →
      `18:30:08.156 vinheta depois`. No TTS used.
  - No app change was needed (same v0.11.0 APK); the 30/60-min slots reuse the
    `:00`/`:30` files already covered by the pack.

## 23. v0.12.0 — no gaps in the spoken-time announcement (pre-load + 1 s crossfade)

- **Cause found on the TV Box logs (v0.11.0)**: the greeting ended at
  17:30:06.246 but the hour only started at 17:30:08.676 — a 2.4 s hole.
  Log: `17:30:06.224 vinheta depois da hora sorteada durante a fala: "Vinheta
  neutra 9" (11833 ms; preparada em 2399 ms ...)` — the draw + `prepareTrack`
  (which called `VolumeNormalizer.gainForTrack` for a track not yet measured,
  decoding its audio on the main thread) blocked the start of the hour. A
  second quiet hole (~0.5 s) was heard after the last jingle: the jingle faded
  out over 1 s while the music was still ducked at 15%, and the duck was only
  released at `finishPlan`.
- **Fixes (v0.12.0)**:
  - the after-hour jingle is drawn at **pre-load time** (`buildPlan`) and every
    normalizer gain is measured in the **background** (`prewarmGains` on the
    TTS executor); `prepareTrack/prepareFile` only use those pre-measured
    gains; players are prepared 15 s before the slot (and again right after
    the previous announcement), so nothing blocks at the slot;
  - **1 s crossfade**: the next part starts when 1 s remains of the current one
    (`CROSSFADE_LEAD_MS=1000`, parts < 1.35 s keep 350 ms solo), fade-out of
    the current over the lead, fade-in (≤300 ms) of the next;
  - **duck release** at the start of the last part's fade-out
    (`hora: ultima parte em fade-out; musica voltando (duck off)`); next slot
    prepared 700 ms after the end.
- **Emulator (Android TV 11, release 0.12.0, pt-BR, emulator library rebuilt:
  25 MP3 + 192 hour WAVs)**:
  - Slot 18:10 (hour file `18_10.wav`): `18:09:45.491 vinheta depois da hora
    sorteada no pre-carregamento: "Vinheta neutra 7"`; `18:09:45.616 ganhos do
    slot 18:10 pre-medidos em 125 ms (background: bip=1.12, saudacao=0.74,
    hora=1.01, depois=0.73)`; `18:09:46.004 pre-carregado slot 18:10
    (bip="Hora certa", saudacao="Boa noite", hora=arquivo da pasta
    18_10.wav, vinheta depois="Vinheta neutra 7")`. At 18:10:00.007 bip
    (2743 ms) → saudação started 18:10:01.754 (= 2743−1000 ms later) →
    hour `18_10.wav` (2096 ms) started 18:10:04.125 (= 3370−1000 ms later) →
    after jingle (6348 ms) started 18:10:05.221 (= 2096−1000 ms later).
    `18:10:11.574 aviso concluido`, `18:10:12.312` next slot drawn,
    `18:10:12.391 ganhos ... 79 ms`, duck off before the prepare.
  - **Audio check (host sink monitor, 48 kHz, parecord)**: before the fix
    (v0.11.0 behavior, `chain1.wav`) the last second of the chain dropped to
    −39…−41.6 dB (5 × 50 ms blocks) vs a local median of −25.9 dB (the quiet
    hole). After the fix (`chain2.wav`, same setup, slot 18:20) the 50 ms RMS
    over the whole chain window never went below **−28.5 dB** (p10 −21.1,
    median −16.8) apart from isolated 50 ms speech closures; the end of the
    chain shows −18…−21 dB — the music coming back during the last fade-out
    (`18:20:10.752 ultima parte em fade-out; musica voltando (duck off)`;
    `18:20:11.758 aviso 18:20 concluido; pre-carregando o proximo (18:30)`).
  - Slot 18:21 (TTS path, interval 1): `1821_pt_h.wav` generated 18:20:40;
    `18:20:47.215` drawn "Vinheta neutra 10", `ganhos ... 82 ms`, pre-loaded;
    18:21:00.234 announce; bip → saudação at 01.978 → TTS hour at 04.348 →
    after at 06.423 (each exactly 1000 ms before the previous part's end).
  - Slot 18:22 (`jingleAfter=false`): plan `vinheta depois=desligada`, chain
    bip → saudação → TTS `1822_pt_h.wav` (3215 ms, started 18:22:04.547) →
    `18:22:06.762 ultima parte em fade-out; musica voltando (duck off)` +
    `duck desligado` → `18:22:07.767 aviso concluido` → next TTS generated.
- **TV Box TX9** (`192.0.2.70`, Android 13, release 0.12.0 installed over
  0.11.0): user config kept (`enabled=true`, `interval=30`,
  `jingleFolder=Vinhetas/Neutras`, `hourFolder=Vinhetas/Hora Certa`,
  `jingleHora=.../Hora certa.mp3`, greeting jingles, `jingleAfter=true`,
  `musicFolder=Musicas`, 242 tracks, pool 228). Live test with interval
  temporarily set to 1: `17:43:45.534 vinheta depois da hora sorteada no
  pre-carregamento: "Vinheta neutra 1"`; `17:43:45.569 ganhos do slot 17:44
  pre-medidos em 32 ms (background: ...)`; `17:43:46.215 pre-carregado slot
  17:44 (bip="Hora certa", saudacao="Boa tarde", hora=TTS 1744_pt_h.wav,
  vinheta depois="Vinheta neutra 1")`; `17:44:00.513 anunciando 17:44 ...;
  tudo pre-carregado`; bip 17:44:00.526 → saudação 17:44:02.280 → TTS hour
  17:44:04.637 → jingle after 17:44:06.259 (each 1000 ms before the previous
  end); `17:44:13.332 ultima parte em fade-out; musica voltando (duck off)`;
  `17:44:14.414 aviso 17:44 concluido; pre-carregando o proximo (17:45)`;
  `17:44:15.146` next slot drawn + gains 10 ms. Interval restored to 30
  afterwards (`next 18:00 · folder 18_00.wav`).
- **Artifacts**: `apk/LRF-v0.12.0-release.apk` (647,298 B, sha256
  `63c25af8...009311`, same release key) + `apk/LRF-v0.12.0-debug.apk`
  (785,961 B, sha256 `2423da9c...af1857`) + `apk/SHA256SUMS`; screenshots
  refreshed in English for v0.12.0 (03, 04, 05, 08, 09, 10).

---

## 24. v0.13.0 — shuffle bag (no repeats), refresh library without stopping, no crossfade on the hour

Test device: Android TV 11 emulator AVD (`emulator-5554`), release 0.13.0
installed over 0.12.0 (same release key), `pt-BR`, `America/Sao_Paulo`.
Test library: `/sdcard/Musicas/Teste` (12 six-second tone clips `Teste 1..12`),
`/sdcard/Vinhetas` (`Vinheta A..E`, 3 s), `/sdcard/Horas` (`16_00..16_04.wav`,
0.9 s). Config: `musicFolder=internal/Musicas/Teste`,
`jingleFolder=internal/Vinhetas`, `hourFolder=internal/Horas`,
`jingleHora=Vinheta B`, greeting `Vinheta A`, `jingleAfter=true`.

### Shuffle bag — songs
- Start: `sorteio: lista em memoria montada (inicio): ... faixas`;
  `musicFolder` set → `randomPool=10/12`, `randomRemaining=10/12` in
  `/api/state`.
- Every random pick logged `sorteio: internal/Musicas/Teste/Teste N.mp3
  (restam 9 de 10 na lista em memoria)` … `(restam 1 de 10 ...)`. First full
  cycle played **9, 5, 3, 10, 8, 1, 2, 7, 6, 4** — each of the 10 songs
  exactly once, no repeat.
- Last item: `sorteio: ultima faixa da lista em memoria:
  internal/Musicas/Teste/Teste 4.mp3 — remontando a lista para o proximo
  ciclo` + `sorteio: lista em memoria montada (ultima faixa sorteada): 10
  faixas de internal/Musicas/Teste`; the next cycle started (`10`, then
  `8, 5, 1 …`) without repeating the song that had just played.
- Restored old queue item and manual `Teste 4` are not counted against the
  bag; skip (`POST /api/skip`) also draws from the bag.
- Regular playback unchanged: music crossfade still ~1000 ms (`crossfade:
  ... comecando faltando 1012/989/999 ms para o fim ...`), promotion
  `troca (preload) ... fade 1.00`.

### Refresh library (web DJ tab / POST /api/rescan)
- Copied `Teste 11.mp3` and `Teste 12.mp3` to `/sdcard/Musicas/Teste`
  (`content call scan_volume`) while the radio was playing: periodic scan
  alone reindexed (`sorteio: lista em memoria montada (biblioteca reindexada):
  12 faixas de internal/Musicas/Teste`).
- Web DJ tab shows the new card **Biblioteca** with the button **Atualizar
  biblioteca** and the counter (`16 MP3 · sorteio: 11 restantes`). Clicking it
  logged `sorteio: lista em memoria invalidada (atualizacao pedida)` +
  `sorteio: lista em memoria montada (atualizacao pedida): 12 faixas` and the
  counter changed to `sorteio: 12 restantes` with toast `Biblioteca atualizada:
  17 MP3 · sorteio: 12 restantes.` — playback never stopped (current track
  kept advancing, crossfade and preload logs continued).
- Added `Vinheta E.mp3` + click: `hora: lista de vinhetas em memoria montada
  (atualizacao pedida): 5 vinheta(s)`; web label `5 vinheta(s) · 5 restantes
  no sorteio`.
- Responsive check of the DJ tab with the new card: 320/360/480/880/1280/1920
  px → `scrollWidth <= clientWidth` in every width (no horizontal overflow).
- i18n parity 165/165 (pt/en).

### Shuffle bag — after-hour jingles
- `TimeAnnouncer` list built when the jingles folder is set (`afterRemaining`
  in `/api/state`), 4 jingles in the folder (A/B are the fixed greeting/beep).
- Slot 16:00 (hour file `16_00.wav`): `hora: vinheta sorteada da lista em
  memoria: "Vinheta D" (restam 3 de 4)` → 16:01: `hora: ultima vinheta da
  lista em memoria: "Vinheta C"` → `hora: lista de vinhetas em memoria
  montada (ultima vinheta sorteada): 4 vinheta(s)` → 16:02 drew `Vinheta D`
  again (`restam 3 de 4`) — C and D alternate without repeating until both
  played. `afterRemaining` tracked 4 → 3 → 4 in `/api/state`.

### No crossfade on the hour part
- Hour file path (16:00 and 16:01, interval 1): bip `Vinheta B` (3030 ms,
  crossfade 1000 ms to the greeting) → greeting `Vinheta A` **SEM crossfade
  (faixa da hora)** started 3.03 s after the greeting start → hour `16_00.wav`
  (900 ms, **SEM crossfade**) started 927 ms after the greeting start and
  played its full 900 ms before the after jingle (`tocando vinheta depois
  "Vinheta D"` 927 ms later) → jingle after keeps the normal final fade-out
  with early duck release (`ultima parte em fade-out; musica voltando`).
- TTS path (16:02, `hourFolder=""`): `1602_pt_h.wav` (2820 ms) started
  16:02:05.142 and the after jingle started 16:02:07.990 (2848 ms later) —
  hour spoken to the end, no overlap. Pre-load still prepared everything
  15 s before the slot (`pre-carregado slot 16:02 ... hora=TTS
  1602_pt_h.wav`).
- Transition beep → greeting and jingle → music still crossfade 1 s.

### Checkout state / artifact
- Build: `./gradlew assembleDebug` and `assembleRelease` (versionCode 17,
  versionName 0.13.0); release signed with the existing `lrf-release.jks`
  (`53:ca:4e:10…`), `apk/LRF-v0.13.0-release.apk` + `LRF-v0.13.0-debug.apk` +
  `SHA256SUMS`.
- TV Box TX9 (`192.0.2.70`, Android 13): release 0.13.0 installed with
  `adb install -r` (same key), `am start MainActivity`, state checked.

### v0.13.1 follow-up
- `TimeAnnouncer.onLibraryUpdated()` called on every library re-scan: rebuilds
  the jingle bag if the folder/total changed (keeps the current cycle when the
  total is the same), fixing `time.afterRemaining = 0` right after start.
- Emulator (release 0.13.1): `ver 0.13.1`, `lib 17`, `pool 12`,
  `randomRemaining 11`, `afterRemaining 5` right after start; log
  `hora: lista de vinhetas em memoria montada (biblioteca reindexada): 5
  vinheta(s)` right after `biblioteca reindexada` scan.
- TV Box TX9 (`192.0.2.70`, Android 13): release 0.13.1 installed over 0.13.0
  (same key), user config kept, state verified.
