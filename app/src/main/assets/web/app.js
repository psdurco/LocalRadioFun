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
    },
    en: {
      tagline: 'Your radio. Your home. Your playlist.',
      refresh: '↻ Refresh',
      refresh_title: 'Re-index the library',
      now_playing: 'Now playing',
      playlist: 'Playlist',
      queue_empty: 'The queue is empty — the next song will be picked at random from the library.',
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

  // ---------------------------------------------------------------- estado
  function loadState() {
    fetch('/api/state', { cache: 'no-store' })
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
          + '<span class="fld">' + esc(q[i].folderName || '') + '</span></li>';
      }
      ol.innerHTML = html;
    }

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
        tinfo.textContent = tm.ttsUnavailable ? t('time_no_tts') : t('time_next', { t: tm.next || '—' });
      } else {
        tinfo.textContent = '';
      }
    }
    var skipBtn = $('skipBtn');
    if (skipBtn && !skipBtn.classList.contains('busy')) skipBtn.disabled = !cur;
  }

  // ---------------------------------------------------------------- browse
  function loadBrowse(path) {
    currentPath = path || '';
    var seq = ++viewSeq;
    $('search').value = '';
    $('browseRoot').innerHTML = '<p class="empty"><span class="spinner"></span> ' + esc(t('loading')) + '</p>';
    renderCrumbs(currentPath);
    fetch('/api/browse?path=' + encodeURIComponent(currentPath), { cache: 'no-store' })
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
      + ' · ' + (f.count || 0) + ' MP3' + (f.root ? t('root_tag') : '') + '</small></span>'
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
    fetch('/api/search?q=' + encodeURIComponent(q), { cache: 'no-store' })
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
    fetch('/api/add', {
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

  // ---------------------------------------------------------------- eventos
  document.addEventListener('click', function (ev) {
    var addBtn = ev.target.closest('[data-add]');
    if (addBtn) {
      addTrack(addBtn.getAttribute('data-add'), addBtn);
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
    if (ev.key !== 'Enter' && ev.key !== ' ') return;
    var folderRow = ev.target.closest && ev.target.closest('[data-folder]');
    if (folderRow) {
      ev.preventDefault();
      loadBrowse(folderRow.getAttribute('data-folder'));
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
    fetch('/api/rescan', { method: 'POST' })
      .then(function () {
        toast(t('rescanning'));
        setTimeout(function () {
          loadState();
          if (!$('search').value.trim()) loadBrowse(currentPath);
        }, 1200);
      })
      .catch(function () { toast(t('no_conn')); });
  });

  function skipTrack() {
    var btn = $('skipBtn');
    if (!btn || btn.classList.contains('busy')) return;
    btn.classList.add('busy');
    btn.disabled = true;
    fetch('/api/skip', { method: 'POST' })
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
    fetch('/api/time', {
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
  var timeOn = $('timeOn');
  if (timeOn) timeOn.addEventListener('change', saveTimeConfig);
  var timeEvery = $('timeEvery');
  if (timeEvery) timeEvery.addEventListener('change', saveTimeConfig);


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
