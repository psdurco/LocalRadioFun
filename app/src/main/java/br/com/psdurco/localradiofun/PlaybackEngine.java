package br.com.psdurco.localradiofun;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Motor de reproducao da LRF.
 *
 * Regras:
 *  - A fila e FIFO e somente leitura: a faixa sai da fila quando comeca a tocar
 *    (ninguem remove). O botao de pular (skipNext) descarta a faixa atual e
 *    comeca a proxima; se a fila estiver vazia, sorteia e adiciona na playlist.
 *  - O arquivo seguinte e aberto/preparado PRELOAD_MS (10 s) antes do fim do
 *    atual (dois MediaPlayers: "current" e "next"). Na troca o player
 *    preparado ja esta pronto, sem impressao de lag.
 *  - Fila vazia na hora do preload -> sorteia um MP3 aleatorio do acervo (sem
 *    repetir o atual) e adiciona ao fim da playlist, para ser pre-carregado
 *    como qualquer item da fila (nenhum lag entre sorteios).
 *  - Cada item da fila guarda o DJ (nome de quem escolheu a musica); o
 *    sorteio aleatorio usa "DJ LRFun".
 *  - setDucked(true/false) abaixa/restaura o volume com fade para o aviso de
 *    hora falar por cima da musica (a voz nao entra na fila).
 *
 * Todos os metodos de estado rodam no thread principal (Handler main).
 */
public final class PlaybackEngine {
    private static final String TAG = "LRF-Player";
    /** Antecedencia com que a proxima faixa e aberta (dentro da faixa pedida: 5-10 s). */
    public static final long PRELOAD_MS = 10000L;
    private static final long TICK_MS = 500L;
    /** "DJ" dos sorteios automaticos (nao ha pessoa escolhendo): "DJ LRFun". */
    public static final String DJ_RADIO = "LRFun";

    /** Item da fila: a faixa + o nome de quem a escolheu (DJ). */
    public static final class Entry {
        public final Track track;
        public final String dj;
        /** true quando o item foi sorteado pelo proprio motor (fila vazia). */
        public final boolean auto;

        public Entry(Track track, String dj) {
            this(track, dj, false);
        }

        public Entry(Track track, String dj, boolean auto) {
            this.track = track;
            this.dj = dj == null ? "" : dj;
            this.auto = auto;
        }
    }

    private final Context ctx;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Entry> queue = new ArrayDeque<>();
    private final Random random = new Random();

    private volatile List<Track> library = Collections.emptyList();
    private volatile Track currentTrack;
    private volatile String currentDj = "";
    private volatile boolean randomMode = false;

    private MediaPlayer current;
    private MediaPlayer next;
    private Track nextTrack;
    private String nextDj = "";
    private boolean nextIsRandom = false;
    private long lastPrepareAttempt = 0L;
    private int failStreak = 0;
    private long lastCompletionAt = 0L;
    private boolean started = false;
    private boolean released = false;

    /** Volume atual do player (0..1); abaixado (duck) enquanto o aviso de hora fala. */
    private volatile float outputGain = 1.0f;
    private int gainSeq = 0;
    /** Volume da musica enquanto a voz do aviso de hora esta por cima. */
    private static final float DUCK_GAIN = 0.08f;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (released) return;
            try {
                if (current != null && next == null) {
                    int dur = current.getDuration();
                    int pos = current.getCurrentPosition();
                    if (dur > 0 && (dur - pos) <= PRELOAD_MS) prepareNext();
                }
            } catch (IllegalStateException ignored) {
                // player em transicao
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    public PlaybackEngine(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public void start() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (started || released) return;
                started = true;
                if (currentTrack == null) advance();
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
                releaseCurrent();
                if (next != null) {
                    try {
                        next.release();
                    } catch (Exception ignored) {
                    }
                    next = null;
                    nextTrack = null;
                    nextDj = "";
                    nextIsRandom = false;
                }
            }
        });
    }

    /** Chamado pela thread de scan sempre que a biblioteca e reindexada. */
    public void setLibrary(List<Track> lib) {
        library = lib == null ? Collections.<Track>emptyList() : lib;
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (started && !released && currentTrack == null && !library.isEmpty()) {
                    advance();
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
                    advance();
                }
            }
        });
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
                p.setVolume(outputGain, outputGain);
            } catch (Exception ignored) {
            }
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
                current = next;
                currentTrack = nextTrack;
                currentDj = nextDj;
                next = null;
                nextTrack = null;
                nextDj = "";
                nextIsRandom = false;
                randomMode = fromQueue ? target.auto : true;
                Log.i(TAG, "troca (preload): " + currentTrack.id
                        + (currentDj.isEmpty() ? "" : " [DJ " + currentDj + "]"));
                if (old != null) {
                    try {
                        old.release();
                    } catch (Exception ignored) {
                    }
                }
                startCurrent();
                return;
            }
            // O alvo mudou (ex.: fila recebeu item no lugar do sorteio): descarta.
            try {
                next.release();
            } catch (Exception ignored) {
            }
            next = null;
            nextTrack = null;
            nextDj = "";
            nextIsRandom = false;
        }

        if (fromQueue) {
            randomMode = target.auto;
            currentTrack = target.track;
            currentDj = target.dj;
            Log.i(TAG, "fila: " + currentTrack.id + " [DJ " + currentDj + "] (restam "
                    + queueSize() + ")");
        } else {
            Track r = pickRandom(currentTrack);
            if (r == null) {
                releaseCurrent();
                currentTrack = null;
                currentDj = "";
                return;
            }
            currentTrack = r;
            currentDj = DJ_RADIO;
            randomMode = true;
            Log.i(TAG, "sorteio: " + r.id);
        }

        releaseCurrent();
        try {
            current = newPlayer(currentTrack);
        } catch (Exception e) {
            Log.w(TAG, "falha ao abrir " + currentTrack.id, e);
            current = null;
            currentTrack = null;
            currentDj = "";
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
        if (lastCompletionAt > 0L) {
            Log.i(TAG, "troca executada em " + (SystemClock.elapsedRealtime() - lastCompletionAt)
                    + " ms apos o fim da faixa anterior");
            lastCompletionAt = 0L;
        }
        // Faixas curtas (<= PRELOAD_MS) ja precisam da proxima preparada agora.
        try {
            int dur = current.getDuration();
            if (dur > 0 && dur <= PRELOAD_MS) prepareNext();
        } catch (IllegalStateException ignored) {
        }
    }

    /** Abre a proxima faixa (proximo da fila ou sorteio) e deixa o player pronto. */
    private void prepareNext() {
        if (released || next != null) return;
        Entry head;
        synchronized (queue) {
            head = queue.peekFirst();
            if (head == null) {
                // Fila vazia: sorteia e ja adiciona na playlist (FIFO). Assim a
                // faixa e pre-carregada como qualquer item da fila e a troca no
                // fim do atual nao tem lag.
                Track r = pickRandom(currentTrack);
                if (r != null) {
                    head = new Entry(r, DJ_RADIO, true);
                    queue.addLast(head);
                    Log.i(TAG, "sorteio adicionado a playlist: " + r.id);
                }
            }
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
            Log.i(TAG, "preload: proxima aberta (" + (isRandom ? "sorteio" : "fila")
                    + ") " + t.id + (dj.isEmpty() ? "" : " [DJ " + dj + "]"));
        } catch (Exception e) {
            Log.w(TAG, "preload falhou: " + t.id, e);
            next = null;
            nextTrack = null;
            nextDj = "";
            nextIsRandom = false;
            if (isRandom) {
                // Sorteio ruim (arquivo ilegivel): tira da fila para sortear outro.
                synchronized (queue) {
                    if (queue.peekFirst() == head) queue.pollFirst();
                }
            }
        }
    }

    private Track pickRandom(Track exclude) {
        List<Track> lib = library;
        int n = lib.size();
        if (n == 0) return null;
        if (n == 1) return lib.get(0);
        for (int i = 0; i < 16; i++) {
            Track t = lib.get(random.nextInt(n));
            if (exclude == null || !t.id.equals(exclude.id)) return t;
        }
        return lib.get(random.nextInt(n));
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

    private void releaseCurrent() {
        MediaPlayer p = current;
        current = null;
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
