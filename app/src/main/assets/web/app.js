/* LRF — Local Radio Fun — web interface (no dependencies, i18n pt/en) */
(function () {
  'use strict';

  // ---------------------------------------------------------------- idioma
  var I18N = {
    pt: {
      tagline: 'Sua rádio. Sua casa. Sua playlist.',
      refresh: '↻ Atualizar',
      refresh_title: 'Reindexar a biblioteca',
      now_playing: 'Tocando agora',
      playlist: 'Playlist',
      queue_empty: 'A fila está vazia — a próxima música será sorteada do acervo.',
      queue_auto: 'sorteio',
      auto_added_toast: 'Sorteio adicionado à playlist: {title} - DJ {dj}',
      locked: '🔒 Sem remoção: cada faixa sai da fila ao começar a tocar · >> pula a música atual.',
      skip_title: 'Pular para a próxima música',
      skip_toast: 'Pulando para a próxima…',
      skip_error: 'Não deu para pular.',
      time_on: 'Avisar hora',
      time_every_aria: 'Intervalo do aviso de hora',
      time_next: 'Próximo aviso: {t}',
      time_no_tts: 'Sem motor de voz neste aparelho',
      time_on_toast: 'Aviso de hora ligado (a cada {iv} min)',
      time_off_toast: 'Aviso de hora desligado',
      add_music: 'Adicionar músicas',
      name_label: 'Nome',
      name_placeholder: 'Seu nome',
      name_required: 'Preencha o nome para adicionar músicas.',
      search_placeholder: 'Pesquisar pasta ou música…',
      footer_what: '· servidor HTTP local de rádio para casa',
      onair: 'no ar',
      offline: 'sem conexão',
      connecting: 'conectando…',
      nothing: 'Nada tocando',
      no_library: 'Nenhum MP3 encontrado na biblioteca.',
      mode_random: 'Modo rádio · próxima faixa sorteada do acervo',
      mode_queue: 'Tocando na ordem da fila · próxima faixa já pré-carregada',
      loading: 'Carregando…',
      error_open: 'Erro ao abrir a pasta.',
      searching: 'Procurando…',
      results: 'Resultados da busca',
      error_search: 'Erro na busca.',
      nothing_found: 'Nada encontrado para “{q}”.',
      folders_found: 'Pastas encontradas',
      tracks_found: 'Músicas encontradas',
      library: 'Biblioteca',
      folders: 'Pastas',
      tracks: 'Músicas',
      root_tag: ' · raiz',
      empty_folder: 'Nenhum MP3 nesta pasta.',
      add: '+ Adicionar',
      queued: '✓ na fila',
      added_toast: 'Adicionado à fila: {title} - DJ {dj}',
      add_error: 'Não deu para adicionar.',
      no_conn: 'Sem conexão com a rádio.',
      rescanning: 'Reindexando a biblioteca…',
      tab_radio: 'Rádio',
      tab_dj: 'Modo DJ',
      tabs_aria: 'Seções',
      login_user_aria: 'Usuário',
      dj_import_ph: 'nome: Minha playlist\ninicio: 18:00\nArtista - Música.mp3',
      login_title: 'Entrar',
      login_hint: 'Esta rádio pede usuário e senha. Use os dados do QR Code (entra sem digitar) ou digite abaixo.',
      login_pass_ph: 'Senha',
      login_enter: 'Entrar',
      login_err: 'Usuário ou senha inválidos.',
      dj_playlists: 'Playlists do modo DJ',
      dj_hint: 'Crie playlists com nome e horário de início. Na hora marcada a playlist é pontual: entra na fila, interrompe a programação em execução e termina quando suas faixas acabam.',
      dj_new: '+ Nova playlist',
      dj_editor_new: 'Nova playlist',
      dj_editor_edit: 'Editar playlist',
      dj_name: 'Nome',
      dj_name_ph: 'Ex.: Sexta Rock',
      dj_start: 'Início',
      dj_search_ph: 'Pesquisar faixa para adicionar…',
      dj_browse_title: 'Pastas (músicas e vinhetas)',
      dj_search_title: 'Pesquisar faixa',
      dj_items: 'Faixas da playlist',
      dj_save: 'Salvar playlist',
      dj_cancel: 'Cancelar',
      dj_edit: 'Editar',
      dj_run: 'Enfileirar agora',
      dj_export: 'Exportar',
      dj_delete: 'Excluir',
      dj_delete_confirm: 'Excluir a playlist “{name}”?',
      dj_import: 'Importar playlist (.txt)',
      dj_import_hint: 'Cole o texto ou escolha um arquivo. O app procura cada faixa na biblioteca e adiciona na fila se o horário for pertinente.',
      dj_do_import: 'Importar',
      dj_add: '+ Adicionar',
      dj_added: 'Adicionada',
      dj_already: 'Já está na playlist',
      dj_remove: 'Remover',
      dj_no_results: 'Nenhuma faixa encontrada.',
      dj_no_items: 'Nenhuma faixa na playlist ainda.',
      dj_missing: 'não encontrada',
      dj_saved: 'Playlist salva.',
      dj_saved_enq: 'Playlist salva e {n} faixa(s) adicionada(s) à fila.',
      dj_name_required: 'Dê um nome à playlist.',
      dj_bad_time: 'Informe um horário de início válido (HH:MM).',
      dj_err: 'Não deu para salvar a playlist.',
      dj_deleted: 'Playlist excluída.',
      dj_enq: '{n} faixa(s) adicionada(s) à fila.',
      dj_enq_zero: 'Nenhuma faixa encontrada na biblioteca.',
      dj_exported: 'Arquivo exportado: {f}',
      dj_export_err: 'Não deu para exportar.',
      dj_import_done: 'Importada: {ok} faixa(s) encontrada(s), {miss} não encontrada(s).',
      dj_import_enq: ' {n} adicionada(s) à fila agora.',
      dj_import_err: 'Não deu para importar.',
      dj_empty: 'Nenhuma playlist criada ainda.',
      dj_tracks_n: '{n} faixa(s)',
      volume_aria: 'Volume do aparelho',
      dj_audio_title: 'Rádio, voz, vinhetas e volume',
      time_after_on: 'Vinheta após a hora',
      time_after_hint: 'Ligada: o app sorteia uma vinheta da pasta de vinhetas e já deixa pré-carregada antes do aviso começar; ela entra logo depois da hora, em crossfade. Desligada: nenhuma vinheta depois da hora.',
      time_after_info: '{n} vinheta(s) na pasta de vinhetas',
      time_after_info_r: '{n} vinheta(s) · {r} restantes no sorteio',
      time_after_none: 'Sem vinhetas na pasta de vinhetas',
      time_after_on_toast: 'Vinheta após a hora ligada.',
      time_after_off_toast: 'Vinheta após a hora desligada.',
      time_next_file: 'Próximo aviso: {t} · arquivo {f}',
      time_next_tts: 'Próximo aviso: {t} · voz TTS',
      radio_folders: 'Pastas e arquivos da rádio',
      pick_folder: 'Escolher pasta…',
      pick_track: 'Escolher vinheta…',
      clear: 'Limpar',
      close: 'Fechar',
      use_folder: 'Usar esta pasta',
      pick_music_title: 'Pasta de músicas do sorteio',
      pick_jingle_title: 'Pasta de vinhetas',
      pick_hour_title: 'Pasta dos arquivos de hora',
      pick_hora_title: 'Vinheta da hora certa',
      picker_no_results: 'Nenhuma pasta ou faixa encontrada.',
      music_folder: 'Pasta de músicas (sorteio)',
      music_folder_hint: 'Só os MP3 desta pasta (com subpastas) entram no sorteio: vinhetas, efeitos e o resto ficam de fora. Modo DJ, busca e adição manual continuam com a biblioteca inteira.',
      music_folder_none: 'Toda a biblioteca',
      music_folder_val: '{folder} · {n} MP3 no sorteio',
      music_folder_val_r: '{folder} · {n} MP3 no sorteio · {r} restantes',
      music_folder_saved: 'Pasta de músicas salva ({n} MP3 no sorteio).',
      music_folder_bad: 'Pasta não encontrada na biblioteca.',
      hour_folder: 'Pasta dos arquivos de hora',
      hour_folder_hint: 'Arquivos HH_MM.wav ou HH_MM.mp3 (ex.: 00_00.wav "meia-noite", 14_00.wav): se o arquivo do horário existir, a hora sai dele e o TTS não é usado. Sem o arquivo, o app fala pelo TTS do aparelho.',
      hour_folder_none: 'Nenhuma (usa TTS)',
      hour_folder_val: '{folder} · {n} arquivo(s)',
      hour_folder_saved: 'Pasta dos arquivos de hora salva.',
      jingle_hora: 'Vinheta da hora certa (bip)',
      jingle_hora_hint: 'Toca primeiro no aviso: é o bip/sinal da hora certa, antes da saudação e da hora falada (ex.: Vinhetas/Hora Certa/Hora certa.mp3).',
      jingle_hora_none: 'Nenhuma',
      jingle_hora_saved: 'Vinheta da hora certa salva.',
      jingle_hora_bad: 'Faixa não encontrada.',
      jingle_folder: 'Pasta de vinhetas',
      jingle_folder_ph: 'Ex.: Vinhetas',
      jingle_folder_save: 'Salvar',
      jingle_folder_hint: 'Pasta da biblioteca onde ficam as vinhetas de bom dia, boa tarde e boa noite e a fonte do sorteio de "Vinheta após a hora" (subpastas incluídas).',
      jingle_folder_none: 'Nenhuma',
      jingle_folder_val: '{folder} · {n} vinheta(s)',
      jingle_folder_saved: 'Pasta de vinhetas salva.',
      jingle_folder_bad: 'Pasta não encontrada na biblioteca.',
      vin_dia: 'Bom dia',
      vin_tarde: 'Boa tarde',
      vin_noite: 'Boa noite',
      vin_none: 'Nenhuma',
      vin_saved: 'Vinheta salva.',
      vin_save_err: 'Não deu para salvar a vinheta.',
      library_update_title: 'Biblioteca',
      library_update_hint: 'Depois de copiar novos MP3 para o cartão/pendrive, toque aqui: o app reindexa o acervo e remonta as listas do sorteio (músicas e vinhetas) sem parar a transmissão.',
      lib_refresh: 'Atualizar biblioteca',
      lib_refreshing: 'Atualizando biblioteca…',
      lib_refreshed: 'Biblioteca atualizada: {n} MP3 · sorteio: {r} restantes.',
      lib_refresh_error: 'Não deu para atualizar a biblioteca.',
      lib_refresh_info: '{n} MP3 · sorteio: {r} restantes',
      lib_refresh_info_plain: '{n} MP3',
    },
    en: {
      tagline: 'Your radio. Your home. Your playlist.',
      refresh: '↻ Refresh',
      refresh_title: 'Re-index the library',
      now_playing: 'Now playing',
      playlist: 'Playlist',
      queue_empty: 'The queue is empty — the next song will be picked at random from the library.',
      queue_auto: 'random pick',
      auto_added_toast: 'Random pick added to the playlist: {title} - DJ {dj}',
      locked: '🔒 No removal: each song leaves the queue as it starts · >> skips the current one.',
      skip_title: 'Skip to the next song',
      skip_toast: 'Skipping to the next…',
      skip_error: 'Could not skip.',
      time_on: 'Announce time',
      time_every_aria: 'Time announcement interval',
      time_next: 'Next announcement: {t}',
      time_no_tts: 'No speech engine on this device',
      time_on_toast: 'Time announcement on (every {iv} min)',
      time_off_toast: 'Time announcement off',
      add_music: 'Add music',
      name_label: 'Name',
      name_placeholder: 'Your name',
      name_required: 'Fill in your name to add songs.',
      search_placeholder: 'Search folder or song…',
      footer_what: '· local HTTP radio server for the home',
      onair: 'on air',
      offline: 'offline',
      connecting: 'connecting…',
      nothing: 'Nothing playing',
      no_library: 'No MP3 found in the library.',
      mode_random: 'Radio mode · next song picked at random from the library',
      mode_queue: 'Playing in queue order · next song already pre-loaded',
      loading: 'Loading…',
      error_open: 'Could not open the folder.',
      searching: 'Searching…',
      results: 'Search results',
      error_search: 'Search failed.',
      nothing_found: 'Nothing found for “{q}”.',
      folders_found: 'Folders found',
      tracks_found: 'Songs found',
      library: 'Library',
      folders: 'Folders',
      tracks: 'Songs',
      root_tag: ' · root',
      empty_folder: 'No MP3 in this folder.',
      add: '+ Add',
      queued: '✓ queued',
      added_toast: 'Added to the queue: {title} - DJ {dj}',
      add_error: 'Could not add it.',
      no_conn: 'No connection to the radio.',
      rescanning: 'Re-indexing the library…',
      tab_radio: 'Radio',
      tab_dj: 'DJ mode',
      tabs_aria: 'Sections',
      login_user_aria: 'User',
      dj_import_ph: 'nome: My playlist\ninicio: 18:00\nArtist - Song.mp3',
      login_title: 'Sign in',
      login_hint: 'This radio asks for a user and password. Use the QR Code data (signs in without typing) or type below.',
      login_pass_ph: 'Password',
      login_enter: 'Sign in',
      login_err: 'Invalid user or password.',
      dj_playlists: 'DJ mode playlists',
      dj_hint: 'Create named playlists with a start time only. At the scheduled minute the playlist is punctual: it enters the queue, interrupts whatever is playing and ends when its songs finish.',
      dj_new: '+ New playlist',
      dj_editor_new: 'New playlist',
      dj_editor_edit: 'Edit playlist',
      dj_name: 'Name',
      dj_name_ph: 'e.g. Friday Rock',
      dj_start: 'Start',
      dj_search_ph: 'Search a song to add…',
      dj_browse_title: 'Folders (music & jingles)',
      dj_search_title: 'Search song',
      dj_items: 'Playlist songs',
      dj_save: 'Save playlist',
      dj_cancel: 'Cancel',
      dj_edit: 'Edit',
      dj_run: 'Queue now',
      dj_export: 'Export',
      dj_delete: 'Delete',
      dj_delete_confirm: 'Delete the playlist “{name}”?',
      dj_import: 'Import playlist (.txt)',
      dj_import_hint: 'Paste the text or pick a file. The app looks up each song in the library and queues it when the time is right.',
      dj_do_import: 'Import',
      dj_add: '+ Add',
      dj_added: 'Added',
      dj_already: 'Already in the playlist',
      dj_remove: 'Remove',
      dj_no_results: 'No songs found.',
      dj_no_items: 'No songs in the playlist yet.',
      dj_missing: 'not found',
      dj_saved: 'Playlist saved.',
      dj_saved_enq: 'Playlist saved and {n} song(s) queued.',
      dj_name_required: 'Give the playlist a name.',
      dj_bad_time: 'Enter a valid start time (HH:MM).',
      dj_err: 'Could not save the playlist.',
      dj_deleted: 'Playlist deleted.',
      dj_enq: '{n} song(s) queued.',
      dj_enq_zero: 'No song found in the library.',
      dj_exported: 'File exported: {f}',
      dj_export_err: 'Could not export.',
      dj_import_done: 'Imported: {ok} song(s) found, {miss} not found.',
      dj_import_enq: ' {n} queued now.',
      dj_import_err: 'Could not import.',
      dj_empty: 'No playlist created yet.',
      dj_tracks_n: '{n} song(s)',
      volume_aria: 'Device volume',
      dj_audio_title: 'Radio, voice, jingles and volume',
      time_after_on: 'Jingle after the time',
      time_after_hint: 'On: the app draws a jingle from the jingles folder and pre-loads it before the announcement starts; it comes in right after the hour, with a crossfade. Off: no jingle after the hour.',
      time_after_info: '{n} jingle(s) in the jingles folder',
      time_after_info_r: '{n} jingle(s) · {r} left in the draw',
      time_after_none: 'No jingles in the jingles folder',
      time_after_on_toast: 'Jingle after the time on.',
      time_after_off_toast: 'Jingle after the time off.',
      time_next_file: 'Next announcement: {t} · file {f}',
      time_next_tts: 'Next announcement: {t} · TTS voice',
      radio_folders: 'Radio folders and files',
      pick_folder: 'Pick folder…',
      pick_track: 'Pick jingle…',
      clear: 'Clear',
      close: 'Close',
      use_folder: 'Use this folder',
      pick_music_title: 'Random-pick music folder',
      pick_jingle_title: 'Jingles folder',
      pick_hour_title: 'Hour files folder',
      pick_hora_title: 'Time jingle',
      picker_no_results: 'No folder or song found.',
      music_folder: 'Music folder (random pick)',
      music_folder_hint: 'Only the MP3 files in this folder (subfolders included) take part in the random pick: jingles, effects and the rest stay out. DJ mode, search and manual add keep using the whole library.',
      music_folder_none: 'Whole library',
      music_folder_val: '{folder} · {n} MP3 in the random pool',
      music_folder_val_r: '{folder} · {n} MP3 in the random pool · {r} left',
      music_folder_saved: 'Music folder saved ({n} MP3 in the random pool).',
      music_folder_bad: 'Folder not found in the library.',
      hour_folder: 'Hour files folder',
      hour_folder_hint: 'Files HH_MM.wav or HH_MM.mp3 (e.g. 00_00.wav "midnight", 14_00.wav): when the file for that time exists the hour plays from it and TTS is not used. Without the file, the app speaks through the device TTS.',
      hour_folder_none: 'None (uses TTS)',
      hour_folder_val: '{folder} · {n} file(s)',
      hour_folder_saved: 'Hour files folder saved.',
      jingle_hora: 'Time jingle (beep)',
      jingle_hora_hint: 'Plays first in the announcement: it is the beep/signal of the hour, before the greeting and the spoken time (e.g. Vinhetas/Hora Certa/Hora certa.mp3).',
      jingle_hora_none: 'None',
      jingle_hora_saved: 'Time jingle saved.',
      jingle_hora_bad: 'Song not found.',
      jingle_folder: 'Jingles folder',
      jingle_folder_ph: 'e.g. Vinhetas',
      jingle_folder_save: 'Save',
      jingle_folder_hint: 'Library folder holding the good morning, good afternoon and good evening jingles and the source of the "Jingle after the time" draw (subfolders included).',
      jingle_folder_none: 'None',
      jingle_folder_val: '{folder} · {n} jingle(s)',
      jingle_folder_saved: 'Jingles folder saved.',
      jingle_folder_bad: 'Folder not found in the library.',
      vin_dia: 'Good morning',
      vin_tarde: 'Good afternoon',
      vin_noite: 'Good evening',
      vin_none: 'None',
      vin_saved: 'Jingle saved.',
      vin_save_err: 'Could not save the jingle.',
      library_update_title: 'Library',
      library_update_hint: 'After copying new MP3 files to the card/drive, tap here: the app re-indexes the library and rebuilds the shuffle lists (songs and jingles) without stopping the broadcast.',
      lib_refresh: 'Refresh library',
      lib_refreshing: 'Refreshing library…',
      lib_refreshed: 'Library refreshed: {n} MP3 · shuffle: {r} left.',
      lib_refresh_error: 'Could not refresh the library.',
      lib_refresh_info: '{n} MP3 · shuffle: {r} left',
      lib_refresh_info_plain: '{n} MP3',
    }
  };

  var navLang = ((navigator.languages && navigator.languages[0]) || navigator.language || 'en')
    .toLowerCase();
  var LANG = navLang.indexOf('pt') === 0 ? 'pt' : 'en';
  document.documentElement.lang = LANG === 'pt' ? 'pt-BR' : 'en';

  function t(key, vars) {
    var s = (I18N[LANG] && I18N[LANG][key]) || I18N.en[key] || key;
    if (vars) {
      Object.keys(vars).forEach(function (k) {
        s = s.replace('{' + k + '}', vars[k]);
      });
    }
    return s;
  }

  function applyStaticI18n() {
    var nodes = document.querySelectorAll('[data-i18n]');
    for (var i = 0; i < nodes.length; i++) nodes[i].textContent = t(nodes[i].getAttribute('data-i18n'));
    nodes = document.querySelectorAll('[data-i18n-placeholder]');
    for (var j = 0; j < nodes.length; j++) nodes[j].setAttribute('placeholder', t(nodes[j].getAttribute('data-i18n-placeholder')));
    nodes = document.querySelectorAll('[data-i18n-aria]');
    for (var k = 0; k < nodes.length; k++) nodes[k].setAttribute('aria-label', t(nodes[k].getAttribute('data-i18n-aria')));
    nodes = document.querySelectorAll('[data-i18n-title]');
    for (var m = 0; m < nodes.length; m++) nodes[m].setAttribute('title', t(nodes[m].getAttribute('data-i18n-title')));
    document.getElementById('conn').textContent = t('connecting');
  }

  // ---------------------------------------------------------------- utils
  var $ = function (id) { return document.getElementById(id); };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function fmt(ms) {
    if (!ms || ms < 0) ms = 0;
    var s = Math.floor(ms / 1000), m = Math.floor(s / 60), r = s % 60;
    return m + ':' + (r < 10 ? '0' : '') + r;
  }

  var state = null;
  var autoPrev = {};
  var hadState = false;
  var currentPath = '';
  var viewSeq = 0;
  var searchSeq = 0;
  var searchTimer = 0;
  var toastTimer = 0;

  // Nome do DJ: guardado no navegador (localStorage) para reutilizar na proxima vez.
  var DJ_KEY = 'lrf_dj_name';

  function djName() {
    var el = $('djName');
    return el ? el.value.trim() : '';
  }

  function loadDjName() {
    var el = $('djName');
    if (!el) return;
    var saved = '';
    try { saved = localStorage.getItem(DJ_KEY) || ''; } catch (e) { saved = ''; }
    el.value = saved;
  }

  function saveDjName() {
    var el = $('djName');
    if (!el) return;
    el.classList.remove('invalid');
    try { localStorage.setItem(DJ_KEY, el.value.trim()); } catch (e) { /* modo privado */ }
  }

  function withDj(title, dj) {
    return title + (dj ? ' - DJ ' + dj : '');
  }

  // ---------------------------------------------------------------- toast
  function toast(msg) {
    var el = $('toast');
    el.textContent = msg;
    el.hidden = false;
    void el.offsetWidth;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      el.classList.remove('show');
      setTimeout(function () { if (!el.classList.contains('show')) el.hidden = true; }, 250);
    }, 2300);
  }

  // ---------------------------------------------------------------- login
  var AUTH_KEY = 'lrf_auth';
  var auth = null;
  try { auth = JSON.parse(localStorage.getItem(AUTH_KEY) || 'null'); } catch (e) { auth = null; }

  function saveAuth(u, p) {
    auth = { u: u, p: p };
    try { localStorage.setItem(AUTH_KEY, JSON.stringify(auth)); } catch (e) { /* modo privado */ }
  }

  function basicHeader() {
    if (!auth || !auth.u || !auth.p) return null;
    try { return 'Basic ' + btoa(auth.u + ':' + auth.p); } catch (e) { return null; }
  }

  function showLogin(err) {
    var ov = $('loginOverlay');
    if (!ov) return;
    ov.hidden = false;
    if (auth && auth.u) $('loginUser').value = auth.u;
    var e = $('loginErr');
    if (e) e.hidden = !err;
  }

  function hideLogin() {
    var ov = $('loginOverlay');
    if (ov) ov.hidden = true;
  }

  // Wrapper de fetch: injeta o Basic auth e abre o login quando a API pedir.
  function api(url, opts) {
    opts = opts || {};
    var headers = opts.headers || {};
    var h = basicHeader();
    if (h) headers['Authorization'] = h;
    opts.headers = headers;
    if (!opts.cache) opts.cache = 'no-store';
    return fetch(url, opts).then(function (r) {
      if (r.status === 401) {
        showLogin(false);
        var err = new Error('auth');
        err.auth = true;
        throw err;
      }
      return r;
    });
  }

  // ---------------------------------------------------------------- estado
  function loadState() {
    api('/api/state', { cache: 'no-store' })
      .then(function (r) { if (!r.ok) throw new Error('http ' + r.status); return r.json(); })
      .then(function (j) {
        state = j;
        renderState();
        setConn(true);
      })
      .catch(function () { setConn(false); });
  }

  function setConn(ok) {
    var p = $('conn');
    p.textContent = ok ? t('onair') : t('offline');
    p.className = 'pill ' + (ok ? 'ok' : 'bad');
  }

  function rootLabel(id) {
    var roots = (state && state.library && state.library.roots) || [];
    for (var i = 0; i < roots.length; i++) {
      if (roots[i].id === id) return roots[i].name;
    }
    return id;
  }

  function renderState() {
    if (!state) return;
    syncTabs();
    var verEl = $('appVer');
    if (verEl) verEl.textContent = state.version ? '· v' + state.version : '';
    var cur = state.current;
    var q = state.queue || [];

    if (cur) {
      $('nowTitle').textContent = withDj(cur.title, cur.dj);
      $('nowFolder').textContent = cur.folder ? cur.folder : '';
      var dur = cur.duration || 0, pos = cur.position || 0;
      var pct = dur > 0 ? Math.min(100, (pos / dur) * 100) : 0;
      $('progressFill').style.width = pct.toFixed(2) + '%';
      $('pos').textContent = fmt(pos);
      $('dur').textContent = fmt(dur);
      $('mode').innerHTML = '<span class="dot"></span> '
        + esc(state.mode === 'random' ? t('mode_random') : t('mode_queue'));
    } else {
      $('nowTitle').textContent = t('nothing');
      $('nowFolder').textContent = state.library && state.library.tracks === 0
        ? t('no_library') : '';
      $('progressFill').style.width = '0%';
      $('pos').textContent = '0:00';
      $('dur').textContent = '0:00';
      $('mode').innerHTML = '';
    }

    $('queueCount').textContent = q.length;
    var ol = $('queueList');
    if (q.length === 0) {
      ol.innerHTML = '';
      $('queueEmpty').hidden = false;
    } else {
      $('queueEmpty').hidden = true;
      var html = '';
      for (var i = 0; i < q.length; i++) {
        html += '<li><span class="idx">' + (i + 1) + '</span>'
          + '<span class="ttl">' + esc(withDj(q[i].title, q[i].dj)) + '</span>'
          + (q[i].auto ? '<span class="auto">' + esc(t('queue_auto')) + '</span>' : '')
          + '<span class="fld">' + esc(q[i].folderName || '') + '</span></li>';
      }
      ol.innerHTML = html;
    }

    // feedback dos sorteios: o APK insere a faixa sorteada na playlist 30 s
    // antes do fim da atual; quando ela aparece na fila, avisa no toast.
    var autoNow = {};
    for (var ai = 0; ai < q.length; ai++) {
      if (q[ai].auto) autoNow[q[ai].id] = (autoNow[q[ai].id] || 0) + 1;
    }
    if (hadState) {
      for (var aid in autoNow) {
        if (autoNow[aid] > (autoPrev[aid] || 0)) {
          for (var aj = 0; aj < q.length; aj++) {
            if (q[aj].auto && q[aj].id === aid) {
              toast(t('auto_added_toast', { title: q[aj].title, dj: q[aj].dj || 'LRFun' }));
              break;
            }
          }
        }
      }
    }
    autoPrev = autoNow;
    hadState = true;

    var lib = state.library || {};
    $('libCount').textContent = (lib.tracks || 0) + ' MP3'
      + (lib.scanning ? ' ·' + t('loading').toLowerCase() : '');

    // aviso de hora (opcional)
    var tm = state.time || {};
    var tchk = $('timeOn'), tsel = $('timeEvery'), tinfo = $('timeInfo');
    if (tchk && document.activeElement !== tchk) tchk.checked = !!tm.enabled;
    if (tsel) {
      var iv = String(tm.interval || 10);
      var has = false;
      for (var oi = 0; oi < tsel.options.length; oi++) {
        if (tsel.options[oi].value === iv) { has = true; break; }
      }
      if (!has) {
        var opt = document.createElement('option');
        opt.value = iv;
        opt.textContent = iv + ' min';
        tsel.appendChild(opt);
      }
      if (document.activeElement !== tsel) tsel.value = iv;
    }
    if (tinfo) {
      if (tm.enabled) {
        if (tm.nextSource === 'folder') {
          tinfo.textContent = t('time_next_file', { t: tm.next || '—', f: tm.nextFile || '' });
        } else if (tm.nextSource === 'tts' && tm.ttsUnavailable) {
          tinfo.textContent = t('time_no_tts');
        } else if (tm.nextSource === 'tts_cache') {
          tinfo.textContent = t('time_next', { t: tm.next || '—' });
        } else {
          tinfo.textContent = t('time_next_tts', { t: tm.next || '—' });
        }
      } else {
        tinfo.textContent = '';
      }
    }
    var ja = $('jingleAfter');
    if (ja && document.activeElement !== ja) ja.checked = !!tm.jingleAfter;
    var jai = $('jingleAfterInfo');
    if (jai) {
      if (tm.jingleAfter) {
        jai.textContent = (tm.afterCandidates || 0) > 0
          ? (typeof tm.afterRemaining === 'number' && tm.afterRemaining >= 0
            ? t('time_after_info_r', { n: tm.afterCandidates, r: tm.afterRemaining })
            : t('time_after_info', { n: tm.afterCandidates }))
          : t('time_after_none');
      } else {
        jai.textContent = '';
      }
    }
    // vinhetas (bom dia / boa tarde / boa noite) e pastas/arquivos da radio
    var vv = tm.vinhetas || {};
    var vopts = vv.options || [];
    syncVinSelect('vinDia', vv.dia, vopts);
    syncVinSelect('vinTarde', vv.tarde, vopts);
    syncVinSelect('vinNoite', vv.noite, vopts);
    setPickVal('musicFolderVal', state.musicFolder || '',
      state.musicFolder
        ? (typeof state.randomRemaining === 'number' && state.randomRemaining >= 0
          ? t('music_folder_val_r', { folder: folderLabel(state.musicFolder), n: state.randomPool || 0, r: state.randomRemaining })
          : t('music_folder_val', { folder: folderLabel(state.musicFolder), n: state.randomPool || 0 }))
        : t('music_folder_none'),
      !state.musicFolder);
    var lri = $('libRefreshInfo');
    if (lri && !libBusy) {
      var rleft = state.randomRemaining;
      lri.textContent = (typeof rleft === 'number' && rleft >= 0)
        ? t('lib_refresh_info', { n: lib.tracks || 0, r: rleft })
        : t('lib_refresh_info_plain', { n: lib.tracks || 0 });
    }
    setPickVal('jingleFolderVal', tm.jingleFolder || '',
      tm.jingleFolder
        ? t('jingle_folder_val', { folder: folderLabel(tm.jingleFolder), n: tm.afterCandidates || 0 })
        : t('jingle_folder_none'),
      !tm.jingleFolder);
    setPickVal('hourFolderVal', tm.hourFolder || '',
      tm.hourFolder
        ? t('hour_folder_val', { folder: folderLabel(tm.hourFolder), n: tm.hourFiles || 0 })
        : t('hour_folder_none'),
      !tm.hourFolder);
    setPickVal('jingleHoraVal', tm.jingleHora || '',
      tm.jingleHora ? shortTrackName(tm.jingleHora) : t('jingle_hora_none'),
      !tm.jingleHora);
    var skipBtn = $('skipBtn');
    if (skipBtn && !skipBtn.classList.contains('busy')) skipBtn.disabled = !cur;

    syncVolume(state);
  }

  function setPickVal(id, value, label, none) {
    var el = $(id);
    if (!el) return;
    el.textContent = label;
    el.classList.toggle('none', !!none);
    el.setAttribute('data-value', value || '');
  }

  function folderLabel(id) {
    var s = String(id || '');
    if (!s) return '';
    var i = s.indexOf('/');
    if (i < 0) return rootLabel(s);
    return rootLabel(s.substring(0, i)) + ' / ' + s.substring(i + 1);
  }

  function shortTrackName(id) {
    var s = String(id || '');
    var slash = s.lastIndexOf('/');
    var base = slash < 0 ? s : s.substring(slash + 1);
    return base.replace(/\.mp3$/i, '');
  }

  function folderOfTrack(id) {
    var s = String(id || '');
    var slash = s.lastIndexOf('/');
    return slash < 0 ? '' : s.substring(0, slash);
  }

  // ------------------------------------------------- volume e "tocar agora"
  var volDragging = false;
  var volTimer = 0;

  function syncVolume(st) {
    var row = $('volumeRow'), rng = $('volumeRange'), val = $('volumeVal');
    if (!row || !rng) return;
    var enabled = !!(st && st.dj && st.dj.enabled);
    row.hidden = !enabled;
    if (!enabled) return;
    var v = st.volume || {};
    var max = (v.max && v.max > 0) ? v.max : 15;
    var level = typeof v.level === 'number' ? v.level : 0;
    rng.max = String(max);
    if (document.activeElement !== rng && !volDragging) rng.value = String(level);
    var shown = parseInt(rng.value, 10);
    if (isNaN(shown)) shown = level;
    val.textContent = Math.round((shown / max) * 100) + '%';
  }

  function sendVolume(level) {
    api('/api/volume', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ level: level })
    })
      .then(function (r) { return r.json(); })
      .then(function (j) { if (j && j.ok) loadState(); })
      .catch(function () { });
  }

  // ------------------------------------------- aviso de hora / vinhetas (DJ)

  function shortTrackName(id) {
    var s = String(id || '');
    var i = s.lastIndexOf('/');
    if (i >= 0) s = s.substring(i + 1);
    s = s.replace(/\.mp3$/i, '');
    return s;
  }

  function syncVinSelect(id, cur, options) {
    var sel = $(id);
    if (!sel) return;
    var want = cur || '';
    var sig = want;
    for (var i = 0; i < options.length; i++) sig += '|' + (options[i].id || '');
    if (sel.getAttribute('data-sig') !== sig) {
      var html = '<option value="">' + esc(t('vin_none')) + '</option>';
      var found = false;
      for (var k = 0; k < options.length; k++) {
        var o = options[k];
        if (!o || !o.id) continue;
        if (o.id === want) found = true;
        html += '<option value="' + esc(o.id) + '">'
          + esc(o.title || shortTrackName(o.id)) + '</option>';
      }
      if (want && !found) {
        html += '<option value="' + esc(want) + '">' + esc(shortTrackName(want)) + '</option>';
      }
      sel.innerHTML = html;
      sel.setAttribute('data-sig', sig);
    }
    if (document.activeElement !== sel) sel.value = want;
  }

  function saveVinheta(period) {
    var map = { dia: 'vinDia', tarde: 'vinTarde', noite: 'vinNoite' };
    var sel = $(map[period]);
    if (!sel) return;
    var body = { vinhetas: {} };
    body.vinhetas[period] = sel.value || '';
    api('/api/time', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body)
    })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (j && j.ok) { toast(t('vin_saved')); loadState(); }
        else toast(t('vin_save_err'));
      })
      .catch(function () { toast(t('no_conn')); });
  }

  // ------------------------------------- pastas/arquivos da radio (v0.10.0)
  function postJson(path, body, onOk, onErr) {
    api(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body)
    })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (j && j.ok) onOk(j);
        else onErr(j);
        loadState();
      })
      .catch(function () { toast(t('no_conn')); });
  }

  function saveMusicFolder(val) {
    postJson('/api/settings', { musicFolder: val || '' }, function (j) {
      toast(t('music_folder_saved', { n: j.randomPool || 0 }));
    }, function () {
      toast(t('music_folder_bad'));
    });
  }

  function saveJingleFolder(val) {
    postJson('/api/time', { jingleFolder: val || '' }, function () {
      toast(t('jingle_folder_saved'));
    }, function (j) {
      toast(j && j.error === 'bad_folder' ? t('jingle_folder_bad') : t('no_conn'));
    });
  }

  function saveHourFolder(val) {
    postJson('/api/time', { hourFolder: val || '' }, function () {
      toast(t('hour_folder_saved'));
    }, function (j) {
      toast(j && j.error === 'bad_folder' ? t('music_folder_bad') : t('no_conn'));
    });
  }

  function saveJingleHora(val) {
    postJson('/api/time', { jingleHora: val || '' }, function () {
      toast(t('jingle_hora_saved'));
    }, function (j) {
      toast(j && j.error === 'bad_track' ? t('jingle_hora_bad') : t('no_conn'));
    });
  }

  function saveJingleAfter(on) {
    postJson('/api/time', { jingleAfter: !!on }, function () {
      toast(t(on ? 'time_after_on_toast' : 'time_after_off_toast'));
    }, function () {
      toast(t('no_conn'));
    });
  }

  // ---- seletor de pastas/arquivos no mesmo layout do navegador da playlist
  var picker = null;
  var pickerSeq = 0;
  var pickerSearchSeq = 0;
  var pickerSearchTimer = 0;
  var pickerResults = [];

  function openPicker(opts) {
    picker = {
      mode: opts.mode || 'folder',
      onUse: opts.onUse,
      onClear: opts.onClear || null,
      path: opts.start || '',
      data: null,
      title: opts.title || ''
    };
    pickerResults = [];
    $('pickerTitle').textContent = opts.title || '';
    $('pickerSearch').value = '';
    $('pickerUse').hidden = picker.mode !== 'folder';
    $('pickerClear').hidden = !picker.onClear;
    $('pickerOverlay').hidden = false;
    pickerLoad(picker.path);
  }

  function closePicker() {
    picker = null;
    pickerResults = [];
    var ov = $('pickerOverlay');
    if (ov) ov.hidden = true;
    var s = $('pickerSearch');
    if (s) s.value = '';
  }

  function pickerCrumbs(path) {
    var c = $('pickerCrumbs');
    if (!c) return;
    if (!path) {
      c.innerHTML = '<span class="here">' + esc(t('library')) + '</span>';
      return;
    }
    var parts = path.split('/');
    var html = '<button type="button" data-pcrumb="">' + esc(t('library')) + '</button>';
    var acc = '';
    for (var i = 0; i < parts.length; i++) {
      acc = i === 0 ? parts[0] : acc + '/' + parts[i];
      html += '<span class="sep">›</span>';
      var label = i === 0 ? rootLabel(parts[0]) : parts[i];
      if (i === parts.length - 1) html += '<span class="here">' + esc(label) + '</span>';
      else html += '<button type="button" data-pcrumb="' + esc(acc) + '">' + esc(label) + '</button>';
    }
    c.innerHTML = html;
  }

  function pickerLoad(path, keepQuery) {
    if (!picker) return;
    picker.path = path || '';
    pickerResults = [];
    var seq = ++pickerSeq;
    if (keepQuery !== true) $('pickerSearch').value = '';
    $('pickerList').innerHTML = '<p class="empty"><span class="spinner"></span> ' + esc(t('loading')) + '</p>';
    pickerCrumbs(picker.path);
    api('/api/browse?path=' + encodeURIComponent(picker.path), { cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (!picker || seq !== pickerSeq) return;
        if (j.error) {
          $('pickerList').innerHTML = '<p class="empty">' + esc(j.error) + '</p>';
          return;
        }
        picker.data = j;
        pickerRender();
      })
      .catch(function () {
        if (picker && seq === pickerSeq) {
          $('pickerList').innerHTML = '<p class="empty">' + esc(t('error_open')) + '</p>';
        }
      });
  }

  function pickerFolderHtml(f, sub) {
    return '<div class="row folder" role="button" tabindex="0" data-pfolder="' + esc(f.path) + '">'
      + '<span class="ico">📁</span>'
      + '<span class="name">' + esc(f.name) + '<small>' + esc(sub) + ' · ' + (f.count || 0) + ' MP3'
      + (f.wav ? ' · ' + f.wav + ' WAV' : '') + (f.root ? t('root_tag') : '') + '</small></span>'
      + '<span class="arrow">›</span></div>';
  }

  function pickerTrackHtml(tr) {
    if (picker && picker.mode === 'track') {
      return '<div class="row track" role="button" tabindex="0" data-ptrack="' + esc(tr.id) + '">'
        + '<span class="ico">🎵</span>'
        + '<span class="name">' + esc(tr.title)
        + (tr.folder ? '<small>' + esc(tr.folder) + '</small>' : '') + '</span>'
        + '<span class="arrow">›</span></div>';
    }
    return '<div class="row track">'
      + '<span class="ico">🎵</span>'
      + '<span class="name">' + esc(tr.title)
      + (tr.folder ? '<small>' + esc(tr.folder) + '</small>' : '') + '</span></div>';
  }

  function pickerRender() {
    var box = $('pickerList');
    if (!picker) return;
    var folders = (picker.data && picker.data.folders) || [];
    var tracks = (picker.data && picker.data.tracks) || [];
    var html = '';
    if (folders.length) {
      html += '<div class="sec-title">' + esc(t('folders')) + '</div>';
      for (var i = 0; i < folders.length; i++) {
        html += pickerFolderHtml(folders[i], folders[i].root ? t('library') : '');
      }
    }
    if (tracks.length) {
      html += '<div class="sec-title">' + esc(t('tracks')) + '</div>';
      for (var k = 0; k < tracks.length; k++) html += pickerTrackHtml(tracks[k]);
    }
    if (!html) html = '<p class="empty">' + esc(t('empty_folder')) + '</p>';
    box.innerHTML = html;
  }

  function pickerRenderSearch() {
    var box = $('pickerList');
    if (!picker) return;
    var folders = [], tracks = [];
    for (var i = 0; i < pickerResults.length; i++) {
      var it = pickerResults[i];
      if (it.kind === 'folder') folders.push(it);
      else if (picker.mode === 'track') tracks.push(it);
    }
    var html = '';
    if (folders.length) {
      html += '<div class="sec-title">' + esc(t('folders_found')) + '</div>';
      for (var a = 0; a < folders.length; a++) {
        var f = folders[a].folder;
        html += pickerFolderHtml(f, f.path.replace(/^[^\/]+\//, ''));
      }
    }
    if (tracks.length) {
      html += '<div class="sec-title">' + esc(t('tracks_found')) + '</div>';
      for (var b = 0; b < tracks.length; b++) html += pickerTrackHtml(tracks[b].track);
    }
    if (!html) html = '<p class="empty">' + esc(t('picker_no_results')) + '</p>';
    box.innerHTML = html;
  }

  function pickerDoSearch(q) {
    if (!picker) return;
    var seq = ++pickerSearchSeq;
    $('pickerCrumbs').innerHTML = '<span class="here">' + esc(t('results')) + '</span>';
    $('pickerList').innerHTML = '<p class="empty"><span class="spinner"></span> ' + esc(t('searching')) + '</p>';
    api('/api/search?q=' + encodeURIComponent(q), { cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (!picker || seq !== pickerSearchSeq) return;
        pickerResults = [];
        var fs = j.folders || [], ts = j.tracks || [];
        for (var i = 0; i < fs.length; i++) pickerResults.push({ kind: 'folder', folder: fs[i] });
        for (var k = 0; k < ts.length; k++) pickerResults.push({ kind: 'track', track: ts[k] });
        pickerRenderSearch();
      })
      .catch(function () {
        if (picker && seq === pickerSearchSeq) {
          $('pickerList').innerHTML = '<p class="empty">' + esc(t('error_search')) + '</p>';
        }
      });
  }

  function pickerChooseTrack(id) {
    if (!picker || picker.mode !== 'track' || !picker.onUse) return;
    var cb = picker.onUse;
    closePicker();
    cb(id);
  }

  function pickerPickFolder(path) {
    if (!picker || picker.mode !== 'folder' || !picker.onUse) return;
    var cb = picker.onUse;
    closePicker();
    cb(path || '');
  }

  // ---------------------------------------------------------------- browse
  function loadBrowse(path) {
    currentPath = path || '';
    var seq = ++viewSeq;
    $('search').value = '';
    $('browseRoot').innerHTML = '<p class="empty"><span class="spinner"></span> ' + esc(t('loading')) + '</p>';
    renderCrumbs(currentPath);
    api('/api/browse?path=' + encodeURIComponent(currentPath), { cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (seq !== viewSeq) return;
        if (j.error) {
          $('browseRoot').innerHTML = '<p class="empty">' + esc(j.error) + '</p>';
          return;
        }
        renderBrowse(j);
      })
      .catch(function () {
        if (seq === viewSeq) {
          $('browseRoot').innerHTML = '<p class="empty">' + esc(t('error_open')) + '</p>';
        }
      });
  }

  function renderCrumbs(path) {
    var c = $('crumbs');
    if (!path) {
      c.innerHTML = '<span class="here">' + esc(t('library')) + '</span>';
      return;
    }
    var parts = path.split('/');
    var html = '<button type="button" data-path="">' + esc(t('library')) + '</button>';
    var acc = '';
    for (var i = 0; i < parts.length; i++) {
      acc = i === 0 ? parts[0] : acc + '/' + parts[i];
      html += '<span class="sep">›</span>';
      var label = i === 0 ? rootLabel(parts[0]) : parts[i];
      if (i === parts.length - 1) {
        html += '<span class="here">' + esc(label) + '</span>';
      } else {
        html += '<button type="button" data-path="' + esc(acc) + '">' + esc(label) + '</button>';
      }
    }
    c.innerHTML = html;
  }

  function folderRowHtml(f, sub) {
    var html = '<div class="row folder" role="button" tabindex="0" data-folder="' + esc(f.path) + '">'
      + '<span class="ico">📁</span>'
      + '<span class="name">' + esc(f.name) + '<small>' + esc(sub)
      + ' · ' + (f.count || 0) + ' MP3' + (f.wav ? ' · ' + f.wav + ' WAV' : '')
      + (f.root ? t('root_tag') : '') + '</small></span>'
      + '<span class="arrow">›</span></div>';
    return html;
  }

  function trackRowHtml(tr) {
    return '<div class="row track">'
      + '<span class="ico">🎵</span>'
      + '<span class="name">' + esc(tr.title)
      + (tr.folder ? '<small>' + esc(tr.folder) + '</small>' : '') + '</span>'
      + '<button class="add" type="button" data-add="' + esc(tr.id) + '">' + esc(t('add')) + '</button></div>';
  }

  function renderBrowse(j) {
    var folders = j.folders || [];
    var tracks = j.tracks || [];
    var html = '';

    if (folders.length) {
      html += '<div class="sec-title">' + esc(t('folders')) + '</div>';
      for (var i = 0; i < folders.length; i++) {
        html += folderRowHtml(folders[i], folders[i].root ? t('library') : '');
      }
    }
    if (tracks.length) {
      html += '<div class="sec-title">' + esc(t('tracks')) + '</div>';
      for (var k = 0; k < tracks.length; k++) html += trackRowHtml(tracks[k]);
    }
    if (!html) html = '<p class="empty">' + esc(t('empty_folder')) + '</p>';
    $('browseRoot').innerHTML = html;
  }

  function renderSearch(j) {
    var folders = j.folders || [];
    var tracks = j.tracks || [];
    var html = '';

    if (!folders.length && !tracks.length) {
      $('browseRoot').innerHTML = '<p class="empty">' + esc(t('nothing_found', { q: j.q })) + '</p>';
      return;
    }
    if (folders.length) {
      html += '<div class="sec-title">' + esc(t('folders_found')) + '</div>';
      for (var i = 0; i < folders.length; i++) {
        var rel = folders[i].path.replace(/^[^\/]+\//, '');
        html += folderRowHtml(folders[i], rel);
      }
    }
    if (tracks.length) {
      html += '<div class="sec-title">' + esc(t('tracks_found')) + '</div>';
      for (var k = 0; k < tracks.length; k++) html += trackRowHtml(tracks[k]);
    }
    $('browseRoot').innerHTML = html;
  }

  function doSearch(q) {
    var seq = ++searchSeq;
    $('browseRoot').innerHTML = '<p class="empty"><span class="spinner"></span> ' + esc(t('searching')) + '</p>';
    $('crumbs').innerHTML = '<span class="here">' + esc(t('results')) + '</span>';
    api('/api/search?q=' + encodeURIComponent(q), { cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (seq !== searchSeq) return;
        if (j.error) {
          $('browseRoot').innerHTML = '<p class="empty">' + esc(j.error) + '</p>';
          return;
        }
        renderSearch(j);
      })
      .catch(function () {
        if (seq === searchSeq) {
          $('browseRoot').innerHTML = '<p class="empty">' + esc(t('error_search')) + '</p>';
        }
      });
  }

  function addTrack(id, btn) {
    var dj = djName();
    if (!dj) {
      // Só envia a musica se o campo Nome estiver preenchido.
      toast(t('name_required'));
      var field = $('djName');
      if (field) {
        field.classList.add('invalid');
        field.focus();
        try { field.scrollIntoView({ block: 'center', behavior: 'smooth' }); } catch (e) { }
      }
      return;
    }
    btn.disabled = true;
    btn.textContent = '…';
    api('/api/add', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id: id, dj: dj })
    })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (j && j.ok) {
          var span = document.createElement('span');
          span.className = 'added';
          span.textContent = t('queued');
          btn.parentNode.replaceChild(span, btn);
          toast(t('added_toast', { title: j.title || '', dj: dj }));
          loadState();
        } else {
          btn.disabled = false;
          btn.textContent = t('add');
          toast(j && j.error ? j.error : t('add_error'));
        }
      })
      .catch(function () {
        btn.disabled = false;
        btn.textContent = t('add');
        toast(t('no_conn'));
      });
  }

  // ---------------------------------------------------------------- modo DJ
  var djTab = false;
  var djPlaylists = [];
  var djEditing = null;
  var djItems = [];
  var djResultsData = [];
  var djSearchSeq = 0;
  var djSearchTimer = 0;
  var djBrowseSeq = 0;
  var djBrowsePath = '';
  var djBrowseData = { path: '', parent: null, folders: [], tracks: [] };

  function djHasTrack(id) {
    if (!id) return false;
    for (var i = 0; i < djItems.length; i++) {
      if (djItems[i].id === id) return true;
    }
    return false;
  }

  function djFindPick(id) {
    var i;
    for (i = 0; i < djResultsData.length; i++) {
      if (djResultsData[i].id === id) return djResultsData[i];
    }
    var tracks = djBrowseData.tracks || [];
    for (i = 0; i < tracks.length; i++) {
      if (tracks[i].id === id) return tracks[i];
    }
    return null;
  }

  function djPickBtnHtml(tr) {
    if (djHasTrack(tr.id)) {
      return '<button class="add" type="button" disabled title="' + esc(t('dj_already'))
        + '" aria-label="' + esc(t('dj_already')) + '">' + esc(t('dj_added')) + '</button>';
    }
    return '<button class="add" type="button" data-djadd="' + esc(tr.id) + '">'
      + esc(t('dj_add')) + '</button>';
  }

  function djTrackRowHtml(tr) {
    var picked = djHasTrack(tr.id);
    return '<div class="row track' + (picked ? ' picked' : '') + '">'
      + '<span class="ico">🎵</span>'
      + '<span class="name">' + esc(tr.title)
      + (tr.folder ? '<small>' + esc(tr.folder) + '</small>' : '') + '</span>'
      + djPickBtnHtml(tr) + '</div>';
  }

  function djFolderRowHtml(f) {
    var sub = (f.root ? esc(t('library')) + ' · ' : '') + (f.count || 0) + ' MP3'
      + (f.root ? esc(t('root_tag')) : '');
    return '<div class="row folder" role="button" tabindex="0" data-djbrowse="' + esc(f.path) + '">'
      + '<span class="ico">📁</span>'
      + '<span class="name">' + esc(f.name) + '<small>' + sub + '</small></span>'
      + '<span class="arrow">›</span></div>';
  }

  function renderDjCrumbs(path) {
    var c = $('djCrumbs');
    if (!c) return;
    if (!path) {
      c.innerHTML = '<span class="here">' + esc(t('library')) + '</span>';
      return;
    }
    var parts = path.split('/');
    var html = '<button type="button" data-djbcrumb="">' + esc(t('library')) + '</button>';
    var acc = '';
    for (var i = 0; i < parts.length; i++) {
      acc = i === 0 ? parts[0] : acc + '/' + parts[i];
      html += '<span class="sep">›</span>';
      var label = i === 0 ? rootLabel(parts[0]) : parts[i];
      if (i === parts.length - 1) {
        html += '<span class="here">' + esc(label) + '</span>';
      } else {
        html += '<button type="button" data-djbcrumb="' + esc(acc) + '">' + esc(label) + '</button>';
      }
    }
    c.innerHTML = html;
  }

  function renderDjBrowse() {
    var box = $('djBrowse');
    if (!box) return;
    var folders = djBrowseData.folders || [];
    var tracks = djBrowseData.tracks || [];
    var html = '';
    if (folders.length) {
      for (var i = 0; i < folders.length; i++) html += djFolderRowHtml(folders[i]);
    }
    if (tracks.length) {
      html += '<div class="sec-title">' + esc(t('tracks')) + '</div>';
      for (var k = 0; k < tracks.length; k++) html += djTrackRowHtml(tracks[k]);
    }
    if (!html) html = '<p class="empty">' + esc(t('empty_folder')) + '</p>';
    box.innerHTML = html;
  }

  function loadDjBrowse(path) {
    djBrowsePath = path || '';
    var seq = ++djBrowseSeq;
    $('djBrowse').innerHTML = '<p class="empty"><span class="spinner"></span> ' + esc(t('loading')) + '</p>';
    renderDjCrumbs(djBrowsePath);
    api('/api/browse?path=' + encodeURIComponent(djBrowsePath), { cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (seq !== djBrowseSeq) return;
        if (j.error) {
          $('djBrowse').innerHTML = '<p class="empty">' + esc(j.error) + '</p>';
          return;
        }
        djBrowseData = j;
        renderDjBrowse();
      })
      .catch(function () {
        if (seq === djBrowseSeq) {
          $('djBrowse').innerHTML = '<p class="empty">' + esc(t('error_open')) + '</p>';
        }
      });
  }

  function djOn() {
    return !!(state && state.dj && state.dj.enabled);
  }

  function syncTabs() {
    var on = djOn();
    var btn = $('tabDj');
    if (btn) btn.hidden = !on;
    if (!on && djTab) switchTab('radio');
  }

  function switchTab(which) {
    if (which === 'dj' && !djOn()) which = 'radio';
    djTab = which === 'dj';
    $('viewRadio').hidden = djTab;
    $('viewDj').hidden = !djTab;
    $('tabRadio').classList.toggle('active', !djTab);
    $('tabDj').classList.toggle('active', djTab);
    if (djTab) {
      loadDjList();
    }
  }

  function loadDjList() {
    if (!djOn()) return;
    api('/api/dj/list', { cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        djPlaylists = j.playlists || [];
        renderDjList();
      })
      .catch(function () { });
  }

  function renderDjList() {
    $('djCount').textContent = djPlaylists.length;
    var box = $('djList');
    if (!djPlaylists.length) {
      box.innerHTML = '<p class="empty">' + esc(t('dj_empty')) + '</p>';
      return;
    }
    var html = '';
    for (var i = 0; i < djPlaylists.length; i++) {
      var p = djPlaylists[i];
      html += '<div class="dj-row">'
        + '<div class="dj-row-main"><span class="dj-row-name">' + esc(p.name) + '</span>'
        + '<small>' + esc(p.start) + ' · ' + esc(t('dj_tracks_n', { n: p.count || 0 })) + '</small></div>'
        + '<div class="dj-row-btns">'
        + '<button class="ghost" type="button" data-djrun="' + esc(p.id) + '">' + esc(t('dj_run')) + '</button>'
        + '<button class="ghost" type="button" data-djedit="' + esc(p.id) + '">' + esc(t('dj_edit')) + '</button>'
        + '<button class="ghost" type="button" data-djexport="' + esc(p.id) + '">' + esc(t('dj_export')) + '</button>'
        + '<button class="ghost danger" type="button" data-djdel="' + esc(p.id) + '">' + esc(t('dj_delete')) + '</button>'
        + '</div></div>';
    }
    box.innerHTML = html;
  }

  function findPl(id) {
    for (var i = 0; i < djPlaylists.length; i++) {
      if (djPlaylists[i].id === id) return djPlaylists[i];
    }
    return null;
  }

  function openDjEditor(pl) {
    djEditing = pl || null;
    djItems = [];
    if (pl) {
      for (var i = 0; i < (pl.items || []).length; i++) {
        var it = pl.items[i];
        djItems.push({
          id: it.id || '', ref: it.ref || '', title: it.title || it.ref || '',
          folder: it.folder || '', found: !!it.found
        });
      }
    }
    $('djEditorTitle').textContent = pl ? t('dj_editor_edit') : t('dj_editor_new');
    $('djNamePl').value = pl ? pl.name : '';
    $('djStart').value = pl ? pl.start : '18:00';
    $('djSearch').value = '';
    djResultsData = [];
    $('djResults').innerHTML = '';
    djBrowseData = { path: '', parent: null, folders: [], tracks: [] };
    renderDjItems();
    $('djEditor').hidden = false;
    loadDjBrowse('');
    try { $('djEditor').scrollIntoView({ block: 'start' }); } catch (e) { }
    $('djNamePl').focus();
  }

  function closeDjEditor() {
    $('djEditor').hidden = true;
    djEditing = null;
    djItems = [];
    djSearchSeq++;
    djBrowseSeq++;
    djResultsData = [];
    $('djResults').innerHTML = '';
    $('djBrowse').innerHTML = '';
    $('djCrumbs').innerHTML = '';
  }

  function renderDjItems() {
    $('djItemsCount').textContent = djItems.length;
    var ol = $('djItems');
    if (!djItems.length) {
      ol.innerHTML = '<li class="empty">' + esc(t('dj_no_items')) + '</li>';
      return;
    }
    var html = '';
    for (var i = 0; i < djItems.length; i++) {
      var it = djItems[i];
      html += '<li><span class="idx">' + (i + 1) + '</span>'
        + '<span class="ttl">' + esc(it.title)
        + (it.found === false ? ' <span class="miss">(' + esc(t('dj_missing')) + ')</span>' : '') + '</span>'
        + '<span class="fld">' + esc(it.folder || '') + '</span>'
        + '<button class="ghost" type="button" data-djremove="' + i + '">' + esc(t('dj_remove')) + '</button></li>';
    }
    ol.innerHTML = html;
  }

  function refreshDjPickers() {
    renderDjBrowse();
    if (djResultsData.length) renderDjSearch();
  }

  function renderDjSearch() {
    var box = $('djResults');
    if (!box) return;
    if (!djResultsData.length) {
      box.innerHTML = '<p class="empty">' + esc(t('dj_no_results')) + '</p>';
      return;
    }
    var html = '<div class="sec-title">' + esc(t('tracks_found')) + '</div>';
    for (var i = 0; i < djResultsData.length; i++) html += djTrackRowHtml(djResultsData[i]);
    box.innerHTML = html;
  }

  function djDoSearch(q) {
    var seq = ++djSearchSeq;
    if (q.length < 2) {
      djResultsData = [];
      $('djResults').innerHTML = '';
      return;
    }
    $('djResults').innerHTML = '<p class="empty"><span class="spinner"></span> ' + esc(t('searching')) + '</p>';
    api('/api/search?q=' + encodeURIComponent(q), { cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (seq !== djSearchSeq) return;
        djResultsData = j.tracks || [];
        renderDjSearch();
      })
      .catch(function () { });
  }

  function saveDjPlaylist() {
    var name = $('djNamePl').value.trim();
    if (!name) { toast(t('dj_name_required')); return; }
    var st = $('djStart').value;
    if (!st) { toast(t('dj_bad_time')); return; }
    var payload = {
      id: djEditing ? djEditing.id : '',
      name: name, start: st,
      items: djItems.map(function (it) { return { id: it.id || '', ref: it.ref || '' }; })
    };
    api('/api/dj/save', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (j && j.ok) {
          if (j.enqueued > 0) toast(t('dj_saved_enq', { n: j.enqueued }));
          else toast(t('dj_saved'));
          closeDjEditor();
          loadDjList();
          loadState();
        } else {
          var code = j && j.error;
          toast(code === 'name_required' ? t('dj_name_required')
            : code === 'bad_time' ? t('dj_bad_time') : t('dj_err'));
        }
      })
      .catch(function () { toast(t('dj_err')); });
  }

  function exportDj(id) {
    api('/api/dj/export', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id: id })
    })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (!j || !j.ok) { toast(t('dj_export_err')); return; }
        try {
          var blob = new Blob([j.text], { type: 'text/plain;charset=utf-8' });
          var a = document.createElement('a');
          a.href = URL.createObjectURL(blob);
          a.download = j.filename || 'playlist.txt';
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          setTimeout(function () { URL.revokeObjectURL(a.href); }, 2000);
          toast(t('dj_exported', { f: j.filename || 'playlist.txt' }));
        } catch (e) { toast(t('dj_export_err')); }
      })
      .catch(function () { toast(t('dj_export_err')); });
  }

  function importDj() {
    var txt = $('djImportText').value;
    if (!txt.trim()) { toast(t('dj_import_err')); return; }
    api('/api/dj/import', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ text: txt })
    })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (!j || !j.ok) { toast(t('dj_import_err')); return; }
        var msg = t('dj_import_done', { ok: j.found || 0, miss: (j.missing || []).length });
        if (j.enqueued > 0) msg += t('dj_import_enq', { n: j.enqueued });
        toast(msg);
        $('djImportText').value = '';
        var fi = $('djImportFile');
        if (fi) fi.value = '';
        loadDjList();
        loadState();
      })
      .catch(function () { toast(t('dj_import_err')); });
  }

  // ---------------------------------------------------------------- eventos
  document.addEventListener('click', function (ev) {
    // seletor de pastas/arquivos (v0.10.0)
    if (picker) {
      var pFolderRow = ev.target.closest('[data-pfolder]');
      if (pFolderRow) {
        pickerLoad(pFolderRow.getAttribute('data-pfolder'));
        return;
      }
      var pTrackRow = ev.target.closest('[data-ptrack]');
      if (pTrackRow) {
        pickerChooseTrack(pTrackRow.getAttribute('data-ptrack'));
        return;
      }
      var pCrumb = ev.target.closest('#pickerCrumbs button[data-pcrumb]');
      if (pCrumb) {
        pickerLoad(pCrumb.getAttribute('data-pcrumb'));
        return;
      }
      if (ev.target === $('pickerOverlay')) {
        closePicker();
        return;
      }
    }
    var addBtn = ev.target.closest('[data-add]');
    if (addBtn) {
      addTrack(addBtn.getAttribute('data-add'), addBtn);
      return;
    }
    var djAddBtn = ev.target.closest('[data-djadd]');
    if (djAddBtn) {
      if (djAddBtn.disabled) return;
      var tid = djAddBtn.getAttribute('data-djadd');
      var track = djFindPick(tid);
      if (track && !djHasTrack(tid)) {
        djItems.push({ id: track.id, ref: '', title: track.title, folder: track.folder || '', found: true });
        renderDjItems();
        refreshDjPickers();
      }
      return;
    }
    var djRem = ev.target.closest('[data-djremove]');
    if (djRem) {
      var ri = parseInt(djRem.getAttribute('data-djremove'), 10);
      if (!isNaN(ri)) {
        djItems.splice(ri, 1);
        renderDjItems();
        refreshDjPickers();
      }
      return;
    }
    var djFolderRow = ev.target.closest('[data-djbrowse]');
    if (djFolderRow) {
      loadDjBrowse(djFolderRow.getAttribute('data-djbrowse'));
      return;
    }
    var djCrumb = ev.target.closest('#djCrumbs button[data-djbcrumb]');
    if (djCrumb) {
      loadDjBrowse(djCrumb.getAttribute('data-djbcrumb'));
      return;
    }
    var djEd = ev.target.closest('[data-djedit]');
    if (djEd) {
      var pl = findPl(djEd.getAttribute('data-djedit'));
      if (pl) openDjEditor(pl);
      return;
    }
    var djDel = ev.target.closest('[data-djdel]');
    if (djDel) {
      var did = djDel.getAttribute('data-djdel');
      var dpl = findPl(did);
      if (!dpl) return;
      if (!window.confirm(t('dj_delete_confirm', { name: dpl.name }))) return;
      api('/api/dj/delete', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: did })
      })
        .then(function (r) { return r.json(); })
        .then(function (j) {
          if (j && j.ok) toast(t('dj_deleted'));
          if (djEditing && djEditing.id === did) closeDjEditor();
          loadDjList();
        })
        .catch(function () { });
      return;
    }
    var djRun = ev.target.closest('[data-djrun]');
    if (djRun) {
      var rid = djRun.getAttribute('data-djrun');
      api('/api/dj/enqueue', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: rid })
      })
        .then(function (r) { return r.json(); })
        .then(function (j) {
          if (j && j.ok) {
            toast(j.added > 0 ? t('dj_enq', { n: j.added }) : t('dj_enq_zero'));
            loadState();
          }
        })
        .catch(function () { });
      return;
    }
    var djEx = ev.target.closest('[data-djexport]');
    if (djEx) {
      exportDj(djEx.getAttribute('data-djexport'));
      return;
    }
    var folderRow = ev.target.closest('[data-folder]');
    if (folderRow) {
      loadBrowse(folderRow.getAttribute('data-folder'));
      return;
    }
    var crumb = ev.target.closest('#crumbs button[data-path]');
    if (crumb) {
      loadBrowse(crumb.getAttribute('data-path'));
    }
  });

  document.addEventListener('keydown', function (ev) {
    if (ev.key === 'Escape' && picker) {
      ev.preventDefault();
      closePicker();
      return;
    }
    if (ev.key !== 'Enter' && ev.key !== ' ') return;
    if (picker) {
      var pFolderRow = ev.target.closest && ev.target.closest('[data-pfolder]');
      if (pFolderRow) {
        ev.preventDefault();
        pickerLoad(pFolderRow.getAttribute('data-pfolder'));
        return;
      }
      var pTrackRow = ev.target.closest && ev.target.closest('[data-ptrack]');
      if (pTrackRow) {
        ev.preventDefault();
        pickerChooseTrack(pTrackRow.getAttribute('data-ptrack'));
        return;
      }
    }
    var folderRow = ev.target.closest && ev.target.closest('[data-folder]');
    if (folderRow) {
      ev.preventDefault();
      loadBrowse(folderRow.getAttribute('data-folder'));
      return;
    }
    var djFolderRow = ev.target.closest && ev.target.closest('[data-djbrowse]');
    if (djFolderRow) {
      ev.preventDefault();
      loadDjBrowse(djFolderRow.getAttribute('data-djbrowse'));
    }
  });

  $('search').addEventListener('input', function () {
    var q = $('search').value.trim();
    clearTimeout(searchTimer);
    if (q.length < 2) {
      if (q.length === 0) loadBrowse(currentPath);
      return;
    }
    searchTimer = setTimeout(function () { doSearch(q); }, 250);
  });

  $('refreshBtn').addEventListener('click', function () {
    api('/api/rescan', { method: 'POST' })
      .then(function () {
        toast(t('rescanning'));
        setTimeout(function () {
          loadState();
          if (!$('search').value.trim()) loadBrowse(currentPath);
        }, 1200);
      })
      .catch(function () { toast(t('no_conn')); });
  });

  // Botao "Atualizar biblioteca" do Modo DJ: reindexa o acervo e remonta as
  // listas do sorteio (musicas e vinhetas) sem parar a transmissao.
  var libBusy = false;
  function libRefreshDone(s) {
    libBusy = false;
    var btn = $('libRefresh');
    if (btn) btn.disabled = false;
    state = s;
    renderState();
    setConn(true);
    var n = (s && s.library && s.library.tracks) || 0;
    var r = s && typeof s.randomRemaining === 'number' ? s.randomRemaining : -1;
    toast(t('lib_refreshed', { n: n, r: r >= 0 ? r : '—' }));
    if (!$('search').value.trim()) loadBrowse(currentPath);
  }
  $('libRefresh').addEventListener('click', function () {
    if (libBusy) return;
    libBusy = true;
    var btn = $('libRefresh');
    if (btn) btn.disabled = true;
    var info = $('libRefreshInfo');
    if (info) info.textContent = t('lib_refreshing');
    var started = Date.now();
    var seenScan = false;
    function fail() {
      libBusy = false;
      if (btn) btn.disabled = false;
      toast(t('lib_refresh_error'));
      loadState();
    }
    function poll() {
      setTimeout(function () {
        api('/api/state', { cache: 'no-store' })
          .then(function (r) { if (!r.ok) throw new Error('http ' + r.status); return r.json(); })
          .then(function (s) {
            var scanning = !!(s.library && s.library.scanning);
            if (scanning) seenScan = true;
            var elapsed = Date.now() - started;
            if ((!scanning && (seenScan || elapsed > 1200)) || elapsed > 45000) {
              libRefreshDone(s);
            } else {
              poll();
            }
          })
          .catch(fail);
      }, 300);
    }
    api('/api/rescan', { method: 'POST' })
      .then(function (r) { if (!r.ok) throw new Error('http ' + r.status); return r.json(); })
      .then(poll)
      .catch(fail);
  });

  function skipTrack() {
    var btn = $('skipBtn');
    if (!btn || btn.classList.contains('busy')) return;
    btn.classList.add('busy');
    btn.disabled = true;
    api('/api/skip', { method: 'POST' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (j && j.ok) {
          toast(t('skip_toast'));
          setTimeout(loadState, 250);
        } else {
          toast(t('skip_error'));
        }
      })
      .catch(function () { toast(t('no_conn')); })
      .then(function () {
        btn.classList.remove('busy');
        setTimeout(function () { if (btn) btn.disabled = false; }, 400);
      });
  }

  function saveTimeConfig() {
    var en = $('timeOn').checked;
    var iv = parseInt($('timeEvery').value, 10) || 10;
    api('/api/time', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ enabled: en, interval: iv })
    })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        if (j && j.ok) toast(en ? t('time_on_toast', { iv: iv }) : t('time_off_toast'));
        loadState();
      })
      .catch(function () { toast(t('no_conn')); });
  }

  var skipButton = $('skipBtn');
  if (skipButton) skipButton.addEventListener('click', skipTrack);
  var volRange = $('volumeRange');
  if (volRange) {
    volRange.addEventListener('input', function () {
      volDragging = true;
      var max = parseInt(volRange.max, 10) || 15;
      var lv = parseInt(volRange.value, 10) || 0;
      $('volumeVal').textContent = Math.round((lv / max) * 100) + '%';
      clearTimeout(volTimer);
      volTimer = setTimeout(function () { volDragging = false; sendVolume(lv); }, 160);
    });
    volRange.addEventListener('change', function () {
      volDragging = false;
      var lv = parseInt(volRange.value, 10) || 0;
      clearTimeout(volTimer);
      sendVolume(lv);
    });
  }
  var timeOn = $('timeOn');
  if (timeOn) timeOn.addEventListener('change', saveTimeConfig);
  var timeEvery = $('timeEvery');
  if (timeEvery) timeEvery.addEventListener('change', saveTimeConfig);
  var vinDia = $('vinDia');
  if (vinDia) vinDia.addEventListener('change', function () { saveVinheta('dia'); });
  var vinTarde = $('vinTarde');
  if (vinTarde) vinTarde.addEventListener('change', function () { saveVinheta('tarde'); });
  var vinNoite = $('vinNoite');
  if (vinNoite) vinNoite.addEventListener('change', function () { saveVinheta('noite'); });
  var jAfter = $('jingleAfter');
  if (jAfter) jAfter.addEventListener('change', function () { saveJingleAfter(jAfter.checked); });
  var mfPick = $('musicFolderPick');
  if (mfPick) mfPick.addEventListener('click', function () {
    openPicker({
      mode: 'folder',
      title: t('pick_music_title'),
      start: (state && state.musicFolder) || '',
      onUse: saveMusicFolder,
      onClear: function () { saveMusicFolder(''); }
    });
  });
  var jfPick = $('jingleFolderPick');
  if (jfPick) jfPick.addEventListener('click', function () {
    var tm = (state && state.time) || {};
    openPicker({
      mode: 'folder',
      title: t('pick_jingle_title'),
      start: tm.jingleFolder || '',
      onUse: saveJingleFolder,
      onClear: function () { saveJingleFolder(''); }
    });
  });
  var hfPick = $('hourFolderPick');
  if (hfPick) hfPick.addEventListener('click', function () {
    var tm = (state && state.time) || {};
    openPicker({
      mode: 'folder',
      title: t('pick_hour_title'),
      start: tm.hourFolder || '',
      onUse: saveHourFolder,
      onClear: function () { saveHourFolder(''); }
    });
  });
  var jhPick = $('jingleHoraPick');
  if (jhPick) jhPick.addEventListener('click', function () {
    var tm = (state && state.time) || {};
    openPicker({
      mode: 'track',
      title: t('pick_hora_title'),
      start: folderOfTrack(tm.jingleHora) || tm.jingleFolder || '',
      onUse: saveJingleHora
    });
  });
  var jhClear = $('jingleHoraClear');
  if (jhClear) jhClear.addEventListener('click', function () { saveJingleHora(''); });
  var pUse = $('pickerUse');
  if (pUse) pUse.addEventListener('click', function () { if (picker) pickerPickFolder(picker.path); });
  var pClose = $('pickerClose');
  if (pClose) pClose.addEventListener('click', closePicker);
  var pClear = $('pickerClear');
  if (pClear) pClear.addEventListener('click', function () {
    if (!picker || !picker.onClear) return;
    var cb = picker.onClear;
    closePicker();
    cb();
  });
  var pSearch = $('pickerSearch');
  if (pSearch) pSearch.addEventListener('input', function () {
    var q = pSearch.value.trim();
    clearTimeout(pickerSearchTimer);
    if (q.length < 2) {
      if (picker) pickerLoad(picker.path, true);
      return;
    }
    pickerSearchTimer = setTimeout(function () { pickerDoSearch(q); }, 250);
  });

  // ---- abas e eventos do modo DJ
  $('tabRadio').addEventListener('click', function () { switchTab('radio'); });
  $('tabDj').addEventListener('click', function () { switchTab('dj'); });
  $('djNew').addEventListener('click', function () { openDjEditor(null); });
  $('djCancel').addEventListener('click', closeDjEditor);
  $('djSave').addEventListener('click', saveDjPlaylist);
  $('djImportBtn').addEventListener('click', importDj);
  $('djSearch').addEventListener('input', function () {
    var q = $('djSearch').value.trim();
    clearTimeout(djSearchTimer);
    if (q.length < 2) {
      djSearchSeq++;
      $('djResults').innerHTML = '';
      return;
    }
    djSearchTimer = setTimeout(function () { djDoSearch(q); }, 250);
  });
  var djFile = $('djImportFile');
  if (djFile) {
    djFile.addEventListener('change', function () {
      var f = djFile.files && djFile.files[0];
      if (!f) return;
      var fr = new FileReader();
      fr.onload = function () { $('djImportText').value = String(fr.result || ''); };
      fr.readAsText(f);
    });
  }

  // ---- formulario de login (quando o APK pede usuario e senha)
  var loginForm = $('loginForm');
  if (loginForm) {
    loginForm.addEventListener('submit', function (ev) {
      ev.preventDefault();
      var u = $('loginUser').value;
      var p = $('loginPass').value.trim();
      fetch('/api/state', {
        cache: 'no-store',
        headers: { Authorization: 'Basic ' + btoa(u + ':' + p) }
      })
        .then(function (r) {
          if (r.status === 401) {
            $('loginErr').hidden = false;
            return;
          }
          if (!r.ok) throw new Error('http ' + r.status);
          saveAuth(u, p);
          $('loginPass').value = '';
          $('loginErr').hidden = true;
          hideLogin();
          loadState();
          loadBrowse('');
          if (djTab) loadDjList();
        })
        .catch(function () { $('loginErr').hidden = false; });
    });
  }

  // ---- credenciais vindas do QR Code: ?u=Usuario&p=Senha (nao precisa digitar)
  try {
    var qp = new URLSearchParams(location.search);
    var qu = qp.get('u');
    var qpw = qp.get('p');
    if (qu && qpw) {
      saveAuth(qu, qpw);
      qp.delete('u');
      qp.delete('p');
      var rest = qp.toString();
      try {
        history.replaceState(null, '', location.pathname + (rest ? '?' + rest : '') + location.hash);
      } catch (e2) { }
    }
  } catch (e3) { }

  var djField = $('djName');
  if (djField) {
    djField.addEventListener('input', saveDjName);
    djField.addEventListener('blur', saveDjName);
  }

  // ---------------------------------------------------------------- inicio
  applyStaticI18n();
  loadDjName();
  loadState();
  loadBrowse('');
  setInterval(loadState, 1000);
})();
