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
    private static final String STATE_FILE = "playback_state.json";
    private static final long SAVE_EVERY_MS = 2000L;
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
    /** Normalizador de volume: todas as faixas tocam no mesmo loudness. */
    private final VolumeNormalizer normalizer;

    private volatile List<Track> library = Collections.emptyList();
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
                if (next != null) {
                    try {
                        next.release();
                    } catch (Exception ignored) {
                    }
                    releaseEnh(nextEnh);
                    nextEnh = null;
                    nextNorm = 1.0f;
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
                float v = outputGain * att;
                p.setVolume(v, v);
            } catch (Exception ignored) {
            }
        }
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
                randomMode = fromQueue ? target.auto : true;
                releaseEnh(oldEnh);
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
            releaseEnh(nextEnh);
            nextEnh = null;
            nextNorm = 1.0f;
            next = null;
            nextTrack = null;
            nextDj = "";
            nextIsRandom = false;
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
            nextNorm = normalizer.gainForTrack(t);
            attachNorm(next, nextNorm, true);
            Log.i(TAG, "preload: proxima aberta (" + (isRandom ? "sorteio" : "fila")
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
                    restoredQ.add(new Entry(t, o.optString("dj", ""), o.optBoolean("auto", false)));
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
