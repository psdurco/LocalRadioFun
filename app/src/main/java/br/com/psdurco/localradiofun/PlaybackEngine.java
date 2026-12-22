package br.com.psdurco.localradiofun;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Motor de reproducao da LRF.
 *
 * Regras:
 *  - A fila e FIFO e somente leitura: a faixa sai da fila quando comeca a tocar
 *    (ninguem remove). O botao de pular (skipNext) descarta a faixa atual e
 *    comeca a proxima; se a fila estiver vazia, sorteia e adiciona na playlist.
 *  - Playlist nunca vazia: faltando REFILL_LEAD_MS (30 s) para o fim da faixa
 *    atual, se a fila estiver vazia o motor sorteia um MP3 do acervo
 *    (sem repetir o atual) e o insere na playlist (entra na fila como qualquer
 *    outro item).
 *  - Sorteio sem repeticao (shuffle bag): as faixas elegiveis (pasta de musicas
 *    configurada ou biblioteca inteira) ficam em uma lista em memoria; cada
 *    sorteio retira a faixa escolhida da lista. Quando so resta uma, ela e
 *    usada e a lista e remontada (ciclo completo da biblioteca). A lista e
 *    montada no inicio do app e remontada a pedido (POST /api/rescan / botao
 *    "Atualizar biblioteca") sem interromper a reproducao.
 *  - O arquivo seguinte e aberto/preparado PRELOAD_MS (10 s) antes do fim do
 *    atual (dois MediaPlayers: "current" e "next"). Faltando
 *    CROSSFADE_LEAD_MS (1 s) para o fim, a proxima ja comeca a tocar (fade-in)
 *    enquanto a atual faz fade-out: troca sem silencio e sem lag. A promocao
 *    oficial (fila/estado) acontece no onCompletion da atual.
 *  - Normalizacao de volume (VolumeNormalizer) vale nas duas faixas do
 *    crossfade, combinada com os fades.
 *  - Cada item da fila guarda o DJ (nome de quem escolheu a musica); o
 *    sorteio aleatorio usa "DJ LRFun".
 *  - setDucked(true/false) abaixa/restaura o volume com fade para o aviso de
 *    hora falar por cima da musica (a voz nao entra na fila).
 *
 * Todos os metodos de estado rodam no thread principal (Handler main).
 */
public final class PlaybackEngine {
    private static final String TAG = "LRF-Player";
    private static final String STATE_FILE = "playback_state.json";
    private static final long SAVE_EVERY_MS = 2000L;
    /** Antecedencia com que a proxima faixa e aberta (dentro da faixa pedida: 5-10 s). */
    public static final long PRELOAD_MS = 10000L;
    /**
     * Antecedencia para a playlist nunca ficar vazia: faltando 30 s para o fim
     * da faixa atual, se a fila estiver vazia o motor sorteia uma faixa do
     * acervo e a insere na playlist.
     */
    public static final long REFILL_LEAD_MS = 30000L;
    /** A proxima faixa comeca a tocar (crossfade) 1 s antes do fim da atual. */
    public static final long CROSSFADE_LEAD_MS = 1000L;
    /** Duracao dos fades do crossfade (a atual sai em ~1 s, a nova entra rapido). */
    private static final long FADE_OUT_MS = 900L;
    private static final long FADE_IN_MS = 300L;
    private static final long TICK_MS = 500L;
    /** "DJ" dos sorteios automaticos (nao ha pessoa escolhendo): "DJ LRFun". */
    public static final String DJ_RADIO = "LRFun";

    /** Item da fila: a faixa + o nome de quem a escolheu (DJ). */
    public static final class Entry {
        public final Track track;
        public final String dj;
        /** true quando o item foi sorteado pelo proprio motor (fila vazia). */
        public final boolean auto;
        /** true quando veio de uma playlist agendada do Modo DJ. */
        public final boolean plan;

        public Entry(Track track, String dj) {
            this(track, dj, false, false);
        }

        public Entry(Track track, String dj, boolean auto) {
            this(track, dj, auto, false);
        }

        public Entry(Track track, String dj, boolean auto, boolean plan) {
            this.track = track;
            this.dj = dj == null ? "" : dj;
            this.auto = auto;
            this.plan = plan;
        }
    }

    private final Context ctx;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Entry> queue = new ArrayDeque<>();
    private final Random random = new Random();
    /** Normalizador de volume: todas as faixas tocam no mesmo loudness. */
    private final VolumeNormalizer normalizer;

    private volatile List<Track> library = Collections.emptyList();
    /**
     * Pasta de musicas do sorteio aleatorio (id de pasta da biblioteca; "" =
     * toda a biblioteca). Vinhetas, efeitos e demais pastas ficam de fora do
     * sorteio; a fila manual, a busca e o Modo DJ continuam usando tudo.
     */
    private volatile String randomFolder = "";
    /**
     * Lista em memoria do sorteio (shuffle bag): montada com as faixas
     * elegiveis (pasta de musicas ou biblioteca inteira); cada sorteio RETIRA
     * a faixa escolhida da lista, garantindo que todas toquem antes de repetir.
     * Quando so resta uma, ela e usada e a lista e remontada (ciclo completo).
     */
    private final List<Track> randomBag = new ArrayList<>();
    /** Pasta e total de elegiveis para os quais a lista em memoria foi montada. */
    private String bagFolder = null;
    private int bagPoolTotal = -1;
    /** true quando a lista precisa ser remontada (pasta mudou / atualizacao pedida). */
    private volatile boolean bagDirty = true;
    /** Restantes na lista em memoria (espelho para leitura da thread HTTP). */
    private volatile int bagRemaining = -1;
    private volatile Track currentTrack;
    private volatile String currentDj = "";
    private volatile boolean randomMode = false;

    private MediaPlayer current;
    private MediaPlayer next;
    private Track nextTrack;
    private String nextDj = "";
    private boolean nextIsRandom = false;
    /** Ganho de normalizacao da faixa atual e da pre-carregada. */
    private float currentNorm = 1.0f;
    private float nextNorm = 1.0f;
    private LoudnessEnhancer currentEnh;
    private LoudnessEnhancer nextEnh;
    private long lastPrepareAttempt = 0L;
    private int failStreak = 0;
    /** Fade da faixa atual (1 = volume normal) e da proxima que ja comecou. */
    private float currentFade = 1.0f;
    private float nextFade = 1.0f;
    /** true quando a faixa pre-carregada ja comecou (crossfade antes do fim). */
    private boolean nextStarted = false;
    private MediaPlayer crossfadeScheduledFor = null;
    private int currentFadeSeq = 0;
    private int nextFadeSeq = 0;
    private long lastCompletionAt = 0L;
    private boolean started = false;
    private boolean released = false;
    /** Snapshot da ultima execucao (retomada apos reiniciar o APK/TVBox). */
    private JSONObject savedState;
    private boolean restoreTried = false;
    private long lastSaveAt = 0L;

    /** Volume atual do player (0..1); abaixado (duck) enquanto o aviso de hora fala. */
    private volatile float outputGain = 1.0f;
    private int gainSeq = 0;
    /** Volume da musica enquanto o aviso de hora fala por cima (15%). */
    private static final float DUCK_GAIN = 0.15f;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (released) return;
            try {
                if (current != null) {
                    int dur = current.getDuration();
                    int pos = current.getCurrentPosition();
                    if (dur > 0) {
                        long left = (long) dur - pos;
                        // 1) Faltando 30 s: garante a playlist com pelo menos 1 faixa.
                        if (left <= REFILL_LEAD_MS) ensureQueueFilled(left);
                        // 2) Faltando 10 s: abre/prepara (cabecalho) a proxima faixa.
                        if (left <= PRELOAD_MS && next == null) prepareNext();
                        // 3) Faltando 1 s: dispara o crossfade (fade-in/fade-out).
                        if (next != null && !nextStarted) {
                            if (left <= CROSSFADE_LEAD_MS) {
                                startCrossfade(left);
                            } else if (left <= CROSSFADE_LEAD_MS + TICK_MS) {
                                scheduleCrossfade(left);
                            }
                        }
                    }
                }
            } catch (IllegalStateException ignored) {
                // player em transicao
            }
            try {
                if (!library.isEmpty() && (currentTrack != null || queueSize() > 0)
                        && SystemClock.elapsedRealtime() - lastSaveAt >= SAVE_EVERY_MS) {
                    saveState();
                }
            } catch (Exception e) {
                Log.w(TAG, "checkpoint: " + e);
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    public PlaybackEngine(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.normalizer = new VolumeNormalizer(this.ctx);
        this.savedState = loadState();
    }

    public void start() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (started || released) return;
                started = true;
                // ao iniciar: monta a lista em memoria do sorteio a partir da pasta de musicas
                rebuildRandomBag("inicio");
                if (currentTrack == null && !library.isEmpty()) {
                    if (!tryRestore()) advance();
                }
                handler.postDelayed(ticker, TICK_MS);
            }
        });
    }

    public void release() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                released = true;
                handler.removeCallbacks(ticker);
                saveState();
                releaseCurrent();
                dropNext();
            }
        });
    }

    /** Chamado pela thread de scan sempre que a biblioteca e reindexada. */
    public void setLibrary(List<Track> lib) {
        library = lib == null ? Collections.<Track>emptyList() : lib;
        handler.post(new Runnable() {
            @Override
            public void run() {
                // biblioteca reindexada: se o total elegivel mudou, remonta a
                // lista em memoria do sorteio (sem perder o ciclo se nada mudou)
                if (!released) {
                    int n = randomPool().size();
                    if (bagDirty || bagFolder == null || bagPoolTotal != n) {
                        rebuildRandomBag("biblioteca reindexada");
                    }
                }
                if (started && !released && currentTrack == null && !library.isEmpty()) {
                    if (!tryRestore()) advance();
                }
            }
        });
    }

    /** Adiciona ao fim da fila (com o DJ que escolheu); se nada estiver tocando, comeca a tocar. */
    public void addToQueue(final Track t, String dj) {
        if (t == null) return;
        final Entry entry = new Entry(t, dj);
        // Entra na fila imediatamente (o tamanho devolvido pela API ja conta esta faixa);
        // o trabalho de player acontece no thread principal.
        synchronized (queue) {
            queue.addLast(entry);
        }
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released) return;
                if (!started) {
                    start();
                } else if (current == null) {
                    if (!library.isEmpty() && currentTrack == null && !tryRestore()) advance();
                }
                saveState();
            }
        });
    }

    /**
     * Modo DJ: comeca uma playlist agendada AGORA (pontual). Interrompe o que
     * estiver tocando, descarta da fila o que sobrou de outras playlists
     * agendadas e de sorteios pendentes, coloca as faixas da playlist na frente
     * da fila (preservando o que o usuarios adicionou) e sobe a primeira faixa.
     * Devolve quantas faixas entraram.
     */
    public int playScheduledNow(String dj, List<Track> tracks) {
        if (tracks == null || tracks.isEmpty()) return 0;
        final String label = dj == null ? "DJ" : dj;
        final List<Entry> entries = new ArrayList<>();
        for (Track t : tracks) {
            if (t != null) entries.add(new Entry(t, label, false, true));
        }
        if (entries.isEmpty()) return 0;
        Runnable r = new Runnable() {
            @Override
            public void run() {
                if (released) return;
                if (!started) start();
                boolean interrupt = currentTrack == null || !label.equals(currentDj);
                synchronized (queue) {
                    Iterator<Entry> it = queue.iterator();
                    while (it.hasNext()) {
                        Entry e = it.next();
                        if (e.auto || e.plan) it.remove();
                    }
                    for (int i = entries.size() - 1; i >= 0; i--) queue.addFirst(entries.get(i));
                }
                Entry head;
                synchronized (queue) {
                    head = queue.peekFirst();
                }
                // Proximo preparado de outra programacao: descarta (o certo sera
                // preparado pelo ticker ou promovido no advance()).
                if (next != null && (head == null || nextTrack == null
                        || !head.track.id.equals(nextTrack.id))) {
                    dropNext();
                }
                if (interrupt) {
                    Log.i(TAG, "DJ: playlist \"" + label + "\" pontual agora — interrompendo "
                            + (currentTrack == null ? "(nada tocando)"
                            : currentTrack.id + " [DJ " + currentDj + "]")
                            + " e enfileirando " + entries.size() + " faixa(s)");
                    advance();
                } else {
                    Log.i(TAG, "DJ: playlist \"" + label + "\" ja esta tocando; +"
                            + entries.size() + " faixa(s) na frente da fila");
                }
                saveState();
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            handler.post(r);
        }
        return entries.size();
    }

    public void pause() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (current != null) {
                    try {
                        current.pause();
                    } catch (IllegalStateException ignored) {
                    }
                }
                saveState();
            }
        });
    }

    public void resume() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (current != null) {
                    try {
                        current.start();
                    } catch (IllegalStateException ignored) {
                    }
                }
                saveState();
            }
        });
    }

    /**
     * Pula a faixa atual (botao >>): se a fila estiver vazia, sorteia uma faixa
     * do acervo e a adiciona a playlist antes de pular.
     */
    public void skipNext() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released) return;
                Track skipped = currentTrack;
                boolean addedRandom = false;
                synchronized (queue) {
                    if (queue.isEmpty()) {
                        Track r = pickRandom(currentTrack);
                        if (r != null) {
                            queue.addLast(new Entry(r, DJ_RADIO, true));
                            addedRandom = true;
                            Log.i(TAG, "skip: fila vazia, sorteio adicionado a playlist: " + r.id);
                        }
                    }
                }
                Log.i(TAG, "skip: pulando " + (skipped == null ? "-" : skipped.id)
                        + (addedRandom ? " (sorteio na fila)" : "")
                        + " (fila " + queueSize() + ")");
                failStreak = 0;
                advance();
            }
        });
    }

    /**
     * Abaixa o volume da musica (true) para a voz do aviso de hora falar por
     * cima, com fade; false devolve ao volume normal tambem com fade.
     */
    public void setDucked(final boolean on) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released) return;
                Log.i(TAG, "duck " + (on ? "ligado" : "desligado") + ": musica em "
                        + Math.round((on ? DUCK_GAIN : 1.0f) * 100) + "%");
                rampGain(on ? DUCK_GAIN : 1.0f, on ? 350L : 450L);
            }
        });
    }

    private void rampGain(final float to, final long ms) {
        final int seq = ++gainSeq;
        final float from = outputGain;
        final long t0 = SystemClock.elapsedRealtime();
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released || seq != gainSeq) return;
                float k = Math.min(1.0f, (SystemClock.elapsedRealtime() - t0) / (float) Math.max(1L, ms));
                outputGain = from + (to - from) * k;
                applyGain();
                if (k < 1.0f) handler.postDelayed(this, 40L);
            }
        });
    }

    private void applyGain() {
        MediaPlayer p = current;
        if (p != null) {
            try {
                // Normalizador: atenuacao entra no volume do player; reforco (>1)
                // vai pelo LoudnessEnhancer da sessao. O fade/duck continua valendo.
                float att = Math.min(1.0f, currentNorm);
                float v = outputGain * currentFade * att;
                p.setVolume(v, v);
            } catch (Exception ignored) {
            }
        }
        MediaPlayer n = next;
        if (n != null && nextStarted) {
            try {
                float att = Math.min(1.0f, nextNorm);
                float v = outputGain * nextFade * att;
                n.setVolume(v, v);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Rampa de fade: isNext=true controla a faixa pre-carregada (nextFade),
     * false controla a atual (currentFade). A rampa e cancelada se o slot mudar.
     */
    private void rampFade(final boolean isNext, final float to, final long ms) {
        final int seq = isNext ? ++nextFadeSeq : ++currentFadeSeq;
        final float from = isNext ? nextFade : currentFade;
        final long t0 = SystemClock.elapsedRealtime();
        final long dur = Math.max(1L, ms);
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released) return;
                if (isNext) {
                    if (seq != nextFadeSeq || next == null) return;
                } else {
                    if (seq != currentFadeSeq || current == null) return;
                }
                float k = Math.min(1.0f, (SystemClock.elapsedRealtime() - t0) / (float) dur);
                float v = from + (to - from) * k;
                if (isNext) {
                    nextFade = v;
                } else {
                    currentFade = v;
                }
                applyGain();
                if (k < 1.0f) handler.postDelayed(this, 30L);
            }
        });
    }

    /**
     * Mantem a playlist abastecida: faltando REFILL_LEAD_MS (30 s) para o fim
     * da faixa atual, se a fila estiver vazia sorteia um MP3 do acervo (sem
     * repetir o atual) e o insere na playlist. Devolve true se inseriu.
     */
    private boolean ensureQueueFilled(long leftMs) {
        if (randomPool().isEmpty()) return false;
        Entry added = null;
        synchronized (queue) {
            if (!queue.isEmpty()) return false;
            Track r = pickRandom(currentTrack);
            if (r == null) return false;
            added = new Entry(r, DJ_RADIO, true);
            queue.addLast(added);
        }
        Log.i(TAG, "sorteio adicionado a playlist (faltando " + Math.max(0L, leftMs / 1000L)
                + " s para o fim de " + (currentTrack == null ? "-" : currentTrack.id)
                + "): " + added.track.id + " [DJ " + added.dj + "]");
        saveState();
        return true;
    }

    /**
     * Antecipa o inicio da faixa pre-carregada: faltando CROSSFADE_LEAD_MS (1 s)
     * a proxima comeca a tocar com fade-in enquanto a atual faz fade-out. A
     * promocao oficial continua sendo feita no onCompletion da atual (advance()),
     * que aproveita o mesmo player (sem lag e sem recriar).
     */
    private void startCrossfade(long leftMs) {
        if (next == null || nextStarted || nextTrack == null) return;
        try {
            nextFade = 0f;
            nextFadeSeq++;
            next.setVolume(0f, 0f);
            next.start();
            nextStarted = true;
            Log.i(TAG, "crossfade: " + nextTrack.id + " comecando faltando " + leftMs
                    + " ms para o fim de " + (currentTrack == null ? "-" : currentTrack.id)
                    + " (fade-in " + FADE_IN_MS + " ms, fade-out " + FADE_OUT_MS + " ms)");
            rampFade(true, 1.0f, FADE_IN_MS);
            rampFade(false, 0.0f, FADE_OUT_MS);
        } catch (Exception e) {
            Log.w(TAG, "crossfade falhou: " + e);
            nextStarted = false;
            nextFade = 1.0f;
            nextFadeSeq++;
            rampFade(false, 1.0f, 120L);
        }
    }

    /**
     * Agenda o crossfade para comecar faltando exatamente CROSSFADE_LEAD_MS
     * (1 s) para o fim da faixa atual (o tick de 500 ms tem jitter).
     */
    private void scheduleCrossfade(long leftMs) {
        final MediaPlayer target = next;
        if (target == null || crossfadeScheduledFor == target) return;
        crossfadeScheduledFor = target;
        long delay = Math.max(0L, leftMs - CROSSFADE_LEAD_MS);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (released || next == null || next != target || nextStarted) return;
                long left = CROSSFADE_LEAD_MS;
                try {
                    left = (long) current.getDuration() - current.getCurrentPosition();
                } catch (IllegalStateException ignored) {
                }
                startCrossfade(left);
            }
        }, delay);
    }

    /** Descarta o player pre-carregado (se existir) e zera o slot. */
    private void dropNext() {
        crossfadeScheduledFor = null;
        nextFadeSeq++;
        nextFade = 1.0f;
        nextStarted = false;
        if (next != null) {
            try {
                next.stop();
            } catch (Exception ignored) {
            }
            try {
                next.release();
            } catch (Exception ignored) {
            }
        }
        releaseEnh(nextEnh);
        nextEnh = null;
        nextNorm = 1.0f;
        next = null;
        nextTrack = null;
        nextDj = "";
        nextIsRandom = false;
    }

    /** Aplica o ganho de normalizacao: atenua no volume ou reforca com LoudnessEnhancer. */
    private void attachNorm(MediaPlayer mp, float gain, boolean isNext) {
        if (mp == null) return;
        int mb = VolumeNormalizer.enhancerGainMb(gain);
        if (mb <= 0) return;
        try {
            LoudnessEnhancer en = new LoudnessEnhancer(mp.getAudioSessionId());
            en.setTargetGain(mb);
            en.setEnabled(true);
            if (isNext) {
                releaseEnh(nextEnh);
                nextEnh = en;
            } else {
                releaseEnh(currentEnh);
                currentEnh = en;
            }
            Log.i(TAG, "normalizador: reforco +" + String.format(java.util.Locale.US, "%.1f", mb / 100f) + " dB");
        } catch (Throwable t) {
            Log.w(TAG, "normalizador: LoudnessEnhancer indisponivel: " + t);
        }
    }

    private static void releaseEnh(LoudnessEnhancer en) {
        if (en == null) return;
        try {
            en.setEnabled(false);
        } catch (Exception ignored) {
        }
        try {
            en.release();
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ estado

    public Track currentTrack() {
        return currentTrack;
    }

    /** Nome do DJ da faixa atual ("" se nao houver). */
    public String currentDj() {
        return currentDj;
    }

    public boolean isRandomMode() {
        return randomMode;
    }

    public boolean isPlaying() {
        MediaPlayer p = current;
        try {
            return p != null && p.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public int position() {
        MediaPlayer p = current;
        try {
            return p != null ? p.getCurrentPosition() : 0;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public int duration() {
        MediaPlayer p = current;
        try {
            return p != null ? p.getDuration() : 0;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public List<Entry> queueSnapshot() {
        synchronized (queue) {
            return new ArrayList<>(queue);
        }
    }

    public int queueSize() {
        synchronized (queue) {
            return queue.size();
        }
    }

    // ------------------------------------------------------------------ interno

    private void advance() {
        if (released) return;
        Entry target = null;
        synchronized (queue) {
            if (!queue.isEmpty()) target = queue.pollFirst();
        }
        boolean fromQueue = target != null;

        // Se o player preparado e exatamente o proximo (item da fila ou sorteio
        // ainda valido), promove sem reabrir o arquivo (troca instantanea).
        if (next != null && nextTrack != null) {
            boolean promote = (fromQueue && target.track.id.equals(nextTrack.id))
                    || (!fromQueue && nextIsRandom);
            if (promote) {
                MediaPlayer old = current;
                LoudnessEnhancer oldEnh = currentEnh;
                boolean early = nextStarted;
                float carriedFade = early ? nextFade : 1.0f;
                current = next;
                currentTrack = nextTrack;
                currentDj = nextDj;
                currentNorm = nextNorm;
                currentEnh = nextEnh;
                nextEnh = null;
                nextNorm = 1.0f;
                next = null;
                nextTrack = null;
                nextDj = "";
                nextIsRandom = false;
                nextStarted = false;
                nextFade = 1.0f;
                nextFadeSeq++;
                currentFadeSeq++;
                currentFade = carriedFade;
                randomMode = fromQueue ? target.auto : true;
                releaseEnh(oldEnh);
                Log.i(TAG, "troca (preload): " + currentTrack.id
                        + (currentDj.isEmpty() ? "" : " [DJ " + currentDj + "]")
                        + (early ? " (ja tocando desde o crossfade, fade "
                        + String.format(java.util.Locale.US, "%.2f", carriedFade) + ")" : ""));
                if (old != null) {
                    try {
                        old.release();
                    } catch (Exception ignored) {
                    }
                }
                startCurrent();
                if (currentFade < 1.0f) {
                    rampFade(false, 1.0f, Math.max(40L, (long) (FADE_IN_MS * (1.0f - currentFade))));
                }
                return;
            }
            // O alvo mudou (ex.: fila recebeu item no lugar do sorteio): descarta.
            dropNext();
        }

        if (fromQueue) {
            randomMode = target.auto;
            currentTrack = target.track;
            currentDj = target.dj;
            currentNorm = normalizer.gainForTrack(currentTrack);
            Log.i(TAG, "fila: " + currentTrack.id + " [DJ " + currentDj + "] (restam "
                    + queueSize() + ")");
        } else {
            Track r = pickRandom(currentTrack);
            if (r == null) {
                releaseCurrent();
                currentTrack = null;
                currentDj = "";
                currentNorm = 1.0f;
                return;
            }
            currentTrack = r;
            currentDj = DJ_RADIO;
            currentNorm = normalizer.gainForTrack(r);
            randomMode = true;
            Log.i(TAG, "sorteio: " + r.id);
        }

        releaseCurrent();
        try {
            current = newPlayer(currentTrack);
            attachNorm(current, currentNorm, false);
        } catch (Exception e) {
            Log.w(TAG, "falha ao abrir " + currentTrack.id, e);
            current = null;
            currentTrack = null;
            currentDj = "";
            currentNorm = 1.0f;
            failStreak++;
            if (failStreak <= 5) {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        advance();
                    }
                }, 150);
            }
            return;
        }
        startCurrent();
    }

    /**
     * "Tocar agora": interrompe a faixa atual, toca a faixa escolhida na hora e,
     * ao terminar, volta para a programacao normal (fila atual ou sorteio).
     */
    public void playNow(final Track t, final String dj) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released || t == null) return;
                releaseCurrent();
                if (next != null && nextStarted) {
                    // A pre-carregada ja estava tocando no crossfade: descarta para
                    // nao continuar soando junto com a faixa escolhida.
                    dropNext();
                }
                currentTrack = t;
                currentDj = (dj == null || dj.isEmpty()) ? DJ_RADIO : dj;
                currentNorm = normalizer.gainForTrack(t);
                synchronized (queue) {
                    randomMode = queue.isEmpty();
                }
                Log.i(TAG, "tocar agora: " + t.id + " [DJ " + currentDj
                        + "] (programacao normal segue depois)");
                try {
                    current = newPlayer(currentTrack);
                    attachNorm(current, currentNorm, false);
                } catch (Exception e) {
                    Log.w(TAG, "tocar agora falhou: " + t.id, e);
                    currentTrack = null;
                    currentDj = "";
                    currentNorm = 1.0f;
                    advance();
                    return;
                }
                startCurrent();
            }
        });
    }

    private void startCurrent() {
        if (current == null) return;
        try {
            current.start();
            failStreak = 0;
        } catch (Exception e) {
            Log.w(TAG, "falha ao iniciar player", e);
            return;
        }
        applyGain();
        saveState();
        if (lastCompletionAt > 0L) {
            Log.i(TAG, "troca executada em " + (SystemClock.elapsedRealtime() - lastCompletionAt)
                    + " ms apos o fim da faixa anterior");
            lastCompletionAt = 0L;
        }
        // Faixas curtas: garantem a playlist (<= 30 s) e a proxima preparada (<= 10 s).
        try {
            int dur = current.getDuration();
            if (dur > 0) {
                if (dur <= REFILL_LEAD_MS && queueSize() == 0) ensureQueueFilled(dur);
                if (dur <= PRELOAD_MS) prepareNext();
            }
        } catch (IllegalStateException ignored) {
        }
    }

    /** Abre a proxima faixa (proximo da fila) e deixa o player pronto. */
    private void prepareNext() {
        if (released || next != null) return;
        // Fila vazia (ex.: faixa curta demais para o aviso de 30 s): garante o sorteio.
        if (queueSize() == 0) ensureQueueFilled(PRELOAD_MS);
        Entry head;
        synchronized (queue) {
            head = queue.peekFirst();
        }
        if (head == null) return;
        Track t = head.track;
        String dj = head.dj;
        boolean isRandom = head.auto;
        long now = System.currentTimeMillis();
        if (now - lastPrepareAttempt < 1500L) return;
        lastPrepareAttempt = now;
        try {
            next = newPlayer(t);
            nextTrack = t;
            nextDj = dj;
            nextIsRandom = isRandom;
            nextFade = 1.0f;
            nextStarted = false;
            crossfadeScheduledFor = null;
            nextFadeSeq++;
            nextNorm = normalizer.gainForTrack(t);
            attachNorm(next, nextNorm, true);
            Log.i(TAG, "preload: proxima aberta (cabecalho lido, " + (isRandom ? "sorteio" : "fila")
                    + ") " + t.id + (dj.isEmpty() ? "" : " [DJ " + dj + "]"));
        } catch (Exception e) {
            Log.w(TAG, "preload falhou: " + t.id, e);
            next = null;
            nextTrack = null;
            nextDj = "";
            nextIsRandom = false;
            nextNorm = 1.0f;
            if (isRandom) {
                // Sorteio ruim (arquivo ilegivel): tira da fila para sortear outro.
                synchronized (queue) {
                    if (queue.peekFirst() == head) queue.pollFirst();
                }
            }
        }
    }

    /** Grava a pasta de musicas do sorteio aleatorio ("" = toda a biblioteca). */
    public void setRandomFolder(String folderId) {
        // pode ser chamado da thread do servidor HTTP: so flags volateis aqui;
        // a remontagem da lista fica para a thread principal (pickRandom).
        String f = folderId == null ? "" : folderId.trim();
        if (!f.equals(randomFolder)) {
            randomFolder = f;
            bagDirty = true;
            Log.i(TAG, "sorteio: pasta de musicas = " + (f.isEmpty() ? "(toda a biblioteca)" : f));
        }
    }

    public String randomFolder() {
        return randomFolder;
    }

    /**
     * Faixas elegiveis para o sorteio: as da pasta configurada (com subpastas)
     * ou toda a biblioteca quando nenhuma pasta foi definida. Se a pasta
     * configurada nao tiver faixas (ex.: cartao removido), cai na biblioteca
     * inteira para a radio nunca ficar muda.
     */
    private List<Track> randomPool() {
        String f = randomFolder;
        List<Track> lib = library;
        if (f == null || f.isEmpty()) return lib;
        String prefix = f + "/";
        List<Track> out = new ArrayList<>();
        for (int i = 0; i < lib.size(); i++) {
            Track t = lib.get(i);
            if (t.rootId.equals(f) || t.id.startsWith(prefix)) out.add(t);
        }
        return out.isEmpty() ? lib : out;
    }

    /** Quantidade total de faixas elegiveis ao sorteio (tamanho da biblioteca da pasta). */
    public int randomPoolSize() {
        return randomPool().size();
    }

    /**
     * Quantas faixas ainda restam na lista em memoria do sorteio (as que ainda
     * nao foram sorteadas neste ciclo). -1 quando a lista ainda nao foi montada.
     */
    public int randomRemaining() {
        if (bagDirty) return -1;
        return bagRemaining;
    }

    /** Marca a lista em memoria como desatualizada (proximo sorteio remonta). */
    private void invalidateRandomBag(String why) {
        bagDirty = true;
        randomBag.clear();
        bagFolder = null;
        bagPoolTotal = -1;
        bagRemaining = -1;
        Log.i(TAG, "sorteio: lista em memoria invalidada (" + why + ")");
    }

    /** (Re)monta a lista em memoria com todas as faixas elegiveis (ordem embaralhada). */
    private void rebuildRandomBag(String why) {
        List<Track> pool = randomPool();
        randomBag.clear();
        randomBag.addAll(pool);
        Collections.shuffle(randomBag, random);
        bagFolder = randomFolder;
        bagPoolTotal = pool.size();
        bagDirty = false;
        bagRemaining = randomBag.size();
        if (!pool.isEmpty()) {
            Log.i(TAG, "sorteio: lista em memoria montada (" + why + "): " + randomBag.size()
                    + " faixas de " + (randomFolder.isEmpty() ? "toda a biblioteca" : randomFolder));
        }
    }

    /**
     * Comando externo / botao "Atualizar biblioteca": remonta a lista em memoria
     * com a biblioteca mais atual, sem parar a reproducao.
     */
    public void refreshRandomBag() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released) return;
                invalidateRandomBag("atualizacao pedida");
                rebuildRandomBag("atualizacao pedida");
            }
        });
    }

    /**
     * Sorteia uma faixa da lista em memoria e a RETIRA da lista (assim todas
     * tocam antes de repetir). Quando so resta 1 faixa, nao ha sorteio: essa
     * ultima e usada e a lista e remontada para o proximo ciclo.
     */
    private Track pickRandom(Track exclude) {
        List<Track> pool = randomPool();
        int n = pool.size();
        if (n == 0) {
            randomBag.clear();
            bagPoolTotal = 0;
            bagFolder = randomFolder;
            bagDirty = false;
            bagRemaining = 0;
            return null;
        }
        if (bagDirty || bagFolder == null || !bagFolder.equals(randomFolder)
                || bagPoolTotal != n || randomBag.isEmpty()) {
            rebuildRandomBag("lista vazia/desatualizada");
        }
        // se o unico item restante e a propria faixa atual, comeca um ciclo novo
        if (randomBag.size() == 1 && exclude != null && randomBag.get(0).id.equals(exclude.id)) {
            rebuildRandomBag("ultima restante e a faixa atual");
        }
        if (randomBag.size() == 1) {
            Track last = randomBag.remove(0);
            Log.i(TAG, "sorteio: ultima faixa da lista em memoria: " + last.id
                    + " — remontando a lista para o proximo ciclo");
            rebuildRandomBag("ultima faixa sorteada");
            return last;
        }
        int idx = random.nextInt(randomBag.size());
        for (int i = 0; i < 16 && exclude != null && randomBag.get(idx).id.equals(exclude.id); i++) {
            idx = random.nextInt(randomBag.size());
        }
        Track t = randomBag.remove(idx);
        bagRemaining = randomBag.size();
        Log.i(TAG, "sorteio: " + t.id + " (restam " + bagRemaining + " de " + bagPoolTotal
                + " na lista em memoria)");
        if (randomBag.isEmpty()) rebuildRandomBag("lista esvaziada");
        return t;
    }

    private MediaPlayer newPlayer(final Track t) throws Exception {
        final MediaPlayer mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
        if (t.uri != null) {
            mp.setDataSource(ctx, Uri.parse(t.uri));
        } else {
            mp.setDataSource(t.absPath);
        }
        mp.prepare();
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer p) {
                if (p == current) {
                    lastCompletionAt = SystemClock.elapsedRealtime();
                    advance();
                }
            }
        });
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer p, int what, int extra) {
                Log.w(TAG, "erro player what=" + what + " extra=" + extra
                        + " em " + t.id + " (" + releaseMode(what) + ")");
                if (p == next) {
                    // Faixa pre-carregada falhou: descarta o slot e, se o fade-out
                    // ja tinha comecado, devolve o volume da faixa atual.
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (next != p) return;
                            boolean fadingOut = currentFade < 1.0f;
                            dropNext();
                            if (fadingOut) rampFade(false, 1.0f, 120L);
                        }
                    });
                    return true;
                }
                if (p == current) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            advance();
                        }
                    });
                }
                return true;
            }
        });
        return mp;
    }

    private static String releaseMode(int what) {
        switch (what) {
            case MediaPlayer.MEDIA_ERROR_UNKNOWN: return "desconhecido";
            case MediaPlayer.MEDIA_ERROR_SERVER_DIED: return "servidor morreu";
            default: return "codigo " + what;
        }
    }

    /** Carrega o snapshot salvo da ultima execucao (ou null). */
    private JSONObject loadState() {
        File f = new File(ctx.getFilesDir(), STATE_FILE);
        if (!f.exists()) return null;
        InputStream is = null;
        try {
            is = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return new JSONObject(new String(bos.toByteArray(), "UTF-8"));
        } catch (Exception e) {
            Log.w(TAG, "loadState: " + e);
            return null;
        } finally {
            if (is != null) try { is.close(); } catch (Exception ignored) { }
        }
    }

    /** Grava o snapshot (faixa atual + posicao + fila) para retomar apos reboot. */
    private void saveState() {
        if (released && (currentTrack == null && queueSize() == 0)) return;
        if (currentTrack == null && queueSize() == 0) return; // nao apaga snapshot valido
        try {
            JSONObject root = new JSONObject();
            root.put("v", 1);
            if (currentTrack != null) {
                JSONObject c = new JSONObject();
                c.put("id", currentTrack.id);
                c.put("dj", currentDj == null ? "" : currentDj);
                int pos = 0;
                try {
                    if (current != null) pos = current.getCurrentPosition();
                } catch (Exception ignored) {
                }
                if (pos < 0) pos = 0;
                c.put("pos", pos);
                root.put("current", c);
            }
            root.put("random", randomMode);
            JSONArray qa = new JSONArray();
            List<Entry> snap = queueSnapshot();
            for (Entry e : snap) {
                JSONObject o = new JSONObject();
                o.put("id", e.track.id);
                o.put("dj", e.dj == null ? "" : e.dj);
                o.put("auto", e.auto);
                o.put("plan", e.plan);
                qa.put(o);
            }
            root.put("queue", qa);
            root.put("saved", System.currentTimeMillis());
            File dir = ctx.getFilesDir();
            File tmp = new File(dir, STATE_FILE + ".tmp");
            File dst = new File(dir, STATE_FILE);
            FileOutputStream fos = new FileOutputStream(tmp);
            try {
                fos.write(root.toString().getBytes("UTF-8"));
                fos.flush();
            } finally {
                fos.close();
            }
            if (!tmp.renameTo(dst)) {
                FileOutputStream f2 = new FileOutputStream(dst);
                try {
                    f2.write(root.toString().getBytes("UTF-8"));
                    f2.flush();
                } finally {
                    f2.close();
                }
                tmp.delete();
            }
            lastSaveAt = SystemClock.elapsedRealtime();
        } catch (Exception e) {
            Log.w(TAG, "saveState: " + e);
        }
    }

    private Track findTrack(String id) {
        if (id == null || id.isEmpty()) return null;
        List<Track> lib = library;
        for (int i = 0; i < lib.size(); i++) {
            Track t = lib.get(i);
            if (t != null && id.equals(t.id)) return t;
        }
        return null;
    }

    /**
     * Retoma faixa atual (na posicao salva) e fila da execucao anterior.
     * Retorna true se restaurou algo; false para seguir com advance()/sorteio.
     */
    private boolean tryRestore() {
        if (restoreTried) return false;
        restoreTried = true;
        if (savedState == null) return false;
        JSONObject st = savedState;
        savedState = null;
        try {
            List<Entry> restoredQ = new ArrayList<Entry>();
            JSONArray qa = st.optJSONArray("queue");
            if (qa != null) {
                for (int i = 0; i < qa.length(); i++) {
                    JSONObject o = qa.optJSONObject(i);
                    if (o == null) continue;
                    Track t = findTrack(o.optString("id", ""));
                    if (t == null) continue;
                    restoredQ.add(new Entry(t, o.optString("dj", ""), o.optBoolean("auto", false),
                            o.optBoolean("plan", false)));
                }
            }
            Track ct = null;
            String cdj = "";
            long pos = 0L;
            JSONObject cj = st.optJSONObject("current");
            if (cj != null) {
                ct = findTrack(cj.optString("id", ""));
                cdj = cj.optString("dj", "");
                pos = cj.optLong("pos", 0L);
            }
            if (ct == null && restoredQ.isEmpty()) return false;
            synchronized (queue) {
                queue.clear();
                for (Entry e : restoredQ) queue.addLast(e);
            }
            if (ct != null) {
                releaseCurrent();
                currentTrack = ct;
                currentDj = cdj;
                currentNorm = normalizer.gainForTrack(ct);
                randomMode = st.optBoolean("random", false);
                try {
                    current = newPlayer(ct);
                    attachNorm(current, currentNorm, false);
                } catch (Exception e) {
                    Log.w(TAG, "restore abrir: " + e);
                    current = null;
                    currentTrack = null;
                    currentDj = "";
                    if (!queue.isEmpty()) {
                        advance();
                        return true;
                    }
                    return false;
                }
                if (pos > 0) {
                    try {
                        current.seekTo((int) Math.min(pos, Integer.MAX_VALUE));
                    } catch (Exception ignored) {
                    }
                }
                startCurrent();
                Log.i(TAG, "retomando: " + ct.id + " em " + pos + " ms"
                        + (cdj.isEmpty() ? "" : " [DJ " + cdj + "]")
                        + " (fila " + queueSize() + ")");
                return true;
            }
            Log.i(TAG, "retomando fila: " + queueSize() + " item(ns)");
            advance();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "restore: " + e);
            return false;
        }
    }

    private void releaseCurrent() {
        MediaPlayer p = current;
        current = null;
        currentFade = 1.0f;
        currentFadeSeq++;
        releaseEnh(currentEnh);
        currentEnh = null;
        if (p != null) {
            try {
                p.stop();
            } catch (Exception ignored) {
            }
            try {
                p.release();
            } catch (Exception ignored) {
            }
        }
    }
}
