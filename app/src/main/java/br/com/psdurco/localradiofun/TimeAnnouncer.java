package br.com.psdurco.localradiofun;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Aviso de hora falado por cima da musica (funcionalidade opcional).
 *
 * Regras (v0.12.0):
 *  - Nunca entra na playlist/fila: o aviso toca em MediaPlayers proprios
 *    enquanto o PlaybackEngine abaixa a musica para 15% (duck com fade) e
 *    devolve o volume depois. A hora falada e as vinhetas saem a 80%.
 *  - Cadeia do aviso: (1) vinheta do bip da hora certa ("Vinheta da hora
 *    certa"/jingleHora) -> (2) vinheta de saudacao do periodo (bom dia / boa
 *    tarde / boa noite) -> (3) hora -> (4) vinheta depois da hora (quando
 *    "Vinheta apos a hora" esta ligada).
 *  - TUDO pre-carregado antes de comecar: o plano do slot (bip, saudacao, hora e
 *    a vinheta sorteada para depois da hora) e montado e os ganhos do
 *    normalizador sao medidos em background; os MediaPlayers sao preparados
 *    15 s antes do slot (e o proximo slot e preparado logo apos o aviso
 *    anterior). Nada de prepare/medicao no meio da execucao.
 *  - Crossfade: a proxima parte entra faltando 1 s para o fim da atual
 *    (CROSSFADE_LEAD_MS=1000; arquivos muito curtos tocam ao menos 350 ms
 *    sozinhos), com fade-out da atual e fade-in da proxima sobre a mesma
 *    janela, para nao haver espaco em branco entre as partes.
 *  - EXCECAO: a faixa da hora (estagio 2, arquivo WAV/MP3 ou TTS) NAO usa
 *    crossfade. As transicoes de/para a hora esperam a parte anterior terminar
 *    por completo (a hora nao e cortada nem sobreposta), para ser dita inteira.
 *  - Sorteio das vinhetas "depois da hora": lista em memoria (shuffle bag);
 *    cada vinheta sorteada sai da lista; quando so resta uma, ela e usada e a
 *    lista e remontada a partir da pasta de vinhetas (ciclo completo).
 *  - Fonte da hora, em ordem: arquivo HH_MM.wav/.mp3 da "pasta de horas"
 *    configurada (ex.: 00_00.wav "meia-noite", 14_00.wav) -> WAV ja gerado
 *    pelo TTS local -> TTS do sistema (inicializado so quando realmente nao ha
 *    arquivo; nada de TTS quando os arquivos existem).
 *  - O texto e o idioma da hora falada seguem o Android (Locale.getDefault()).
 *  - Habilitado, intervalo (minutos), pastas, vinheta da hora certa e "vinheta
 *    apos a hora" ficam em SharedPreferences e podem ser alterados por
 *    POST /api/time.
 */
public final class TimeAnnouncer {
    private static final String TAG = "LRF-Time";
    private static final String PREF_ENABLED = "time_enabled";
    private static final String PREF_INTERVAL = "time_interval_min";
    private static final String PREF_AUDIO_REV = "time_audio_rev";
    private static final String PREF_VIN_DIA = "time_vinheta_dia";
    private static final String PREF_VIN_TARDE = "time_vinheta_tarde";
    private static final String PREF_VIN_NOITE = "time_vinheta_noite";
    /** Pasta da biblioteca usada como fonte de vinhetas (id de pasta, ex. internal/Vinhetas). */
    private static final String PREF_JINGLE_FOLDER = "time_jingle_folder";
    /** Pasta com os arquivos de hora HH_MM.wav / HH_MM.mp3 (id de pasta da biblioteca). */
    private static final String PREF_HOUR_FOLDER = "time_hour_folder";
    /** Vinheta sorteada da pasta de vinhetas depois da hora. */
    private static final String PREF_JINGLE_AFTER = "time_jingle_after";
    /** Vinheta fixa da hora certa (id de faixa; usada quando nao ha sorteio). */
    private static final String PREF_JINGLE_HORA = "time_jingle_hora";

    /** v6: arquivos de hora na pasta, pre-carregamento e vinheta depois da hora. */
    private static final int AUDIO_REV = 6;
    /** Reforco de volume da voz (mB; 1000 mB = +10 dB). */
    private static final int VOICE_BOOST_MB = 1000;
    /** Hora falada e vinheta saem a 80% do volume (a musica fica em 15%). */
    static final float VOICE_GAIN = 0.80f;
    /** Chaves de entonacao do TextToSpeech (nao expostas no SDK). */
    private static final String KEY_RATE = "rate";
    private static final String KEY_PITCH = "pitch";
    private static final long TICK_MS = 500L;
    /** Faltando isto para o proximo slot, todas as partes ja ficam preparadas. */
    private static final long PRELOAD_LEAD_MS = 15000L;
    /**
     * v0.12.0: a proxima parte da cadeia entra faltando 1 s para o fim da atual
     * (crossfade: a atual termina de sair em fade-out enquanto a proxima entra
     * em fade-in), como no crossfade das musicas do PlaybackEngine.
     */
    private static final long CROSSFADE_LEAD_MS = 1000L;
    /** Parte muito curta (< 1,35 s) toca ao menos isso sozinha antes do crossfade. */
    private static final long MIN_SOLO_MS = 350L;
    /** Fade-in da parte que entra (limitado pelo tempo de crossfade). */
    private static final int FADE_IN_MS = 300;
    /** Depois do fim do aviso, espera isto (o duck da musica sobe) antes de preparar o proximo slot. */
    private static final long NEXT_PREPARE_DELAY_MS = 700L;
    /** Tolerancia (segundos) dentro do minuto do slot para disparar o aviso. */
    private static final int SLOT_MAX_SECOND = 2;

    private final Context ctx;
    private final PlaybackEngine engine;
    private final Library library;
    private final SharedPreferences prefs;
    private final VolumeNormalizer normalizer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService genExec = Executors.newSingleThreadExecutor();
    private final File dir;
    private final Set<String> generating = new HashSet<>();
    private final Random rnd = new Random();

    private volatile boolean enabled;
    private volatile int intervalMin;
    private volatile boolean released;
    private volatile String vinDia = "";
    private volatile String vinTarde = "";
    private volatile String vinNoite = "";
    private volatile String jingleFolder = "";
    private volatile String hourFolder = "";
    private volatile boolean jingleAfter = false;
    private volatile String jingleHora = "";

    // TTS (inicializado so sob demanda, quando nao ha arquivo de hora)
    private TextToSpeech tts;
    private volatile boolean ttsReady;
    private volatile boolean ttsUnavailable;
    private final CountDownLatch ttsInitLatch = new CountDownLatch(1);
    private volatile CountDownLatch synthLatch;
    private volatile boolean synthError;

    // Aviso: plano preparado (proximo slot) e plano em execucao
    private Plan plan;
    private Plan active;
    private String lastAfterId = "";
    /**
     * Lista em memoria das vinhetas sorteadas (shuffle bag): cada sorteio retira
     * a vinheta escolhida; quando so resta uma, ela e usada e a lista e remontada
     * a partir da pasta de vinhetas (ciclo completo).
     */
    private final List<Track> jingleBag = new ArrayList<>();
    private String jingleBagFolder = null;
    private int jinglePoolTotal = -1;
    private volatile boolean jingleBagDirty = true;
    private volatile int jingleBagRemaining = -1;
    private long lastSpokenSlot = Long.MIN_VALUE;
    private volatile String lastSpoken = "";

    /** Uma parte tocavel do aviso: arquivo de hora ou vinheta, ja preparada. */
    private static final class Part {
        MediaPlayer mp;
        LoudnessEnhancer enh;
        int boostMb;
        float normGain;
        float peakVol;
        int durationMs;
        String desc;
        /** Sequencia do fade: um fade novo cancela a rampa que estiver rodando. */
        int fadeSeq;
    }

    /**
     * Tudo que o aviso de um slot precisa. Ordem (v0.12.0): bip da hora certa
     * (Time jingle) -> saudacao do periodo (bom dia / boa tarde / boa noite) ->
     * hora (arquivo HH_MM ou TTS) -> vinheta depois da hora (quando "Vinheta
     * apos a hora" esta ligada). TODAS as partes sao sorteadas, medidas
     * (normalizador) e preparadas (MediaPlayer.prepare) ANTES do aviso comecar;
     * cada parte seguinte entra faltando 1 s para o fim da atual (crossfade).
     */
    private static final class Plan {
        long slot;
        int hour;
        int minute;
        String label;
        Track bip;        // vinheta do bip da hora certa (jingleHora)
        Track greet;      // vinheta de saudacao do periodo (dia/tarde/noite)
        File hourFile;
        boolean hourFromFolder;
        File ttsTarget;
        Track after;      // vinheta sorteada no pre-carregamento (jingleAfter)
        String signature;
        Part pBip;
        Part pGreet;
        Part pHour;
        Part pAfter;
        float gainBip = 1f;
        float gainGreet = 1f;
        float gainHour = 1f;
        float gainAfter = 1f;
        boolean gainsRequested;
        boolean gainsReady;
        int currentStage = -1;
        boolean prepared;
        /** Ja devolveu a musica (duck off) antes do fim, no fade-out da ultima parte. */
        boolean unduckStarted;
        /** Runnable do crossfade agendado (fade-out da atual + entrada da proxima). */
        Runnable advance;
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (released) return;
            if (enabled) tick();
            handler.postDelayed(this, TICK_MS);
        }
    };

    public TimeAnnouncer(Context ctx, PlaybackEngine engine, Library library, SharedPreferences prefs) {
        this.ctx = ctx.getApplicationContext();
        this.engine = engine;
        this.library = library;
        this.prefs = prefs;
        this.normalizer = new VolumeNormalizer(this.ctx);
        this.dir = new File(this.ctx.getFilesDir(), "time");
        // pasta privada (nao aparece na biblioteca nem no MediaStore)
        if (!dir.isDirectory()) dir.mkdirs();
        loadConfig();
    }

    private void loadConfig() {
        vinDia = prefs.getString(PREF_VIN_DIA, "");
        vinTarde = prefs.getString(PREF_VIN_TARDE, "");
        vinNoite = prefs.getString(PREF_VIN_NOITE, "");
        jingleFolder = prefs.getString(PREF_JINGLE_FOLDER, "");
        hourFolder = prefs.getString(PREF_HOUR_FOLDER, "");
        jingleAfter = prefs.getBoolean(PREF_JINGLE_AFTER, false);
        jingleHora = prefs.getString(PREF_JINGLE_HORA, "");
    }

    /** Pasta de vinhetas configurada (id de pasta da biblioteca; "" = nao definida). */
    public String jingleFolder() {
        return jingleFolder == null ? "" : jingleFolder;
    }

    public synchronized void setJingleFolder(String folderId) {
        jingleFolder = folderId == null ? "" : folderId.trim();
        prefs.edit().putString(PREF_JINGLE_FOLDER, jingleFolder).apply();
        // a lista em memoria das vinhetas sera remontada para a nova pasta
        refreshJinglePool();
        Log.i(TAG, "hora: pasta de vinhetas = "
                + (jingleFolder.isEmpty() ? "(nenhuma)" : jingleFolder));
        invalidatePlan();
    }

    /**
     * Chamado a cada reindexacao da biblioteca: se a pasta de vinhetas (ou o
     * total de vinhetas) mudou, remonta a lista em memoria; se nada mudou o
     * ciclo em andamento e preservado.
     */
    public void onLibraryUpdated() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released || library == null) return;
                String f = jingleFolder();
                if (f.isEmpty()) return;
                List<Track> cands = library.tracksIn(f);
                if (cands.isEmpty()) {
                    jingleBag.clear();
                    jingleBagFolder = f;
                    jinglePoolTotal = 0;
                    jingleBagDirty = false;
                    jingleBagRemaining = 0;
                    return;
                }
                if (jingleBagDirty || jingleBagFolder == null || !jingleBagFolder.equals(f)
                        || jinglePoolTotal != cands.size() || jingleBag.isEmpty()) {
                    rebuildJingleBag(f, cands, "biblioteca reindexada");
                }
            }
        });
    }

    /**
     * Remonta a lista em memoria das vinhetas sorteadas com a biblioteca mais
     * atual (botao "Atualizar biblioteca" / POST /api/rescan), sem interromper
     * o aviso que ja esteja tocando.
     */
    public void refreshJinglePool() {
        jingleBagDirty = true;
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released) return;
                String f = jingleFolder();
                if (library == null || f.isEmpty()) {
                    jingleBag.clear();
                    jingleBagFolder = f;
                    jinglePoolTotal = 0;
                    jingleBagRemaining = 0;
                    return;
                }
                rebuildJingleBag(f, library.tracksIn(f), "atualizacao pedida");
            }
        });
    }

    /** Pasta com os arquivos de hora HH_MM.wav / .mp3 ("" = usa TTS). */
    public String hourFolder() {
        return hourFolder == null ? "" : hourFolder;
    }

    public synchronized void setHourFolder(String folderId) {
        hourFolder = folderId == null ? "" : folderId.trim();
        prefs.edit().putString(PREF_HOUR_FOLDER, hourFolder).apply();
        Log.i(TAG, "hora: pasta de arquivos de hora = "
                + (hourFolder.isEmpty() ? "(nenhuma - usa TTS)" : hourFolder));
        invalidatePlan();
    }

    public boolean jingleAfter() {
        return jingleAfter;
    }

    public synchronized void setJingleAfter(boolean en) {
        jingleAfter = en;
        prefs.edit().putBoolean(PREF_JINGLE_AFTER, en).apply();
        Log.i(TAG, "hora: vinheta apos a hora = " + (en ? "ligada (sorteio da pasta de vinhetas)" : "desligada"));
        invalidatePlan();
    }

    public String jingleHora() {
        return jingleHora == null ? "" : jingleHora;
    }

    public synchronized void setJingleHora(String trackId) {
        jingleHora = trackId == null ? "" : trackId.trim();
        prefs.edit().putString(PREF_JINGLE_HORA, jingleHora).apply();
        Log.i(TAG, "hora: vinheta da hora certa = " + (jingleHora.isEmpty() ? "(nenhuma)" : jingleHora));
        invalidatePlan();
    }

    /** Periodo da saudacao: dia (5-11), tarde (12-17) ou noite (18-4). */
    static String periodFor(int hour24) {
        if (hour24 >= 5 && hour24 < 12) return "dia";
        if (hour24 >= 12 && hour24 < 18) return "tarde";
        return "noite";
    }

    public synchronized void setVinheta(String period, String trackId) {
        String id = trackId == null ? "" : trackId.trim();
        if ("dia".equals(period)) {
            vinDia = id;
            prefs.edit().putString(PREF_VIN_DIA, id).apply();
        } else if ("tarde".equals(period)) {
            vinTarde = id;
            prefs.edit().putString(PREF_VIN_TARDE, id).apply();
        } else if ("noite".equals(period)) {
            vinNoite = id;
            prefs.edit().putString(PREF_VIN_NOITE, id).apply();
        } else {
            return;
        }
        Log.i(TAG, "hora: vinheta " + period + " = " + (id.isEmpty() ? "(nenhuma)" : id));
        invalidatePlan();
    }

    public String vinhetaId(String period) {
        if ("dia".equals(period)) return vinDia;
        if ("tarde".equals(period)) return vinTarde;
        if ("noite".equals(period)) return vinNoite;
        return "";
    }

    private Track resolveVinheta(int hour24) {
        if (library == null) return null;
        String id = vinhetaId(periodFor(hour24));
        if (id == null || id.isEmpty()) return null;
        return library.resolve(id);
    }

    /** Vinheta do bip da hora certa (jingleHora), tocada antes da saudacao e da hora. */
    private Track resolveBip() {
        if (library == null) return null;
        String id = jingleHora();
        if (id.isEmpty()) return null;
        return library.resolve(id);
    }

    /**
     * Sorteia a vinheta que toca DEPOIS da hora: retira uma faixa da lista em
     * memoria (sem repetir ate o ciclo completo), evitando o bip, a saudacao que
     * acabou de tocar e a ultima sorteada. Quando so resta uma vinheta na lista,
     * ela e usada e a lista e remontada a partir da pasta de vinhetas.
     */
    private Track drawAfter(Plan p) {
        if (library == null) return null;
        String f = jingleFolder();
        if (f.isEmpty()) return null;
        List<Track> cands = library.tracksIn(f);
        if (cands.isEmpty()) {
            jingleBag.clear();
            jingleBagFolder = f;
            jinglePoolTotal = 0;
            jingleBagDirty = false;
            jingleBagRemaining = 0;
            return null;
        }
        if (jingleBagDirty || jingleBagFolder == null || !jingleBagFolder.equals(f)
                || jinglePoolTotal != cands.size() || jingleBag.isEmpty()) {
            rebuildJingleBag(f, cands, "pasta/biblioteca");
        }
        // candidatas deste aviso: fora o bip e a saudacao que estao tocando
        List<Track> usable = usableJingles(p);
        // se so restaram no bag o bip/saudacao, o ciclo acabou: remonta a lista
        if (usable.isEmpty()) {
            rebuildJingleBag(f, cands, "fim do ciclo");
            usable = usableJingles(p);
        }
        if (usable.isEmpty()) usable = new ArrayList<>(jingleBag);
        Track pick;
        if (usable.size() == 1) {
            // ultima da lista em memoria: sem sorteio
            pick = usable.get(0);
            removeFromJingleBag(pick.id);
            Log.i(TAG, "hora: ultima vinheta da lista em memoria: \"" + pick.title + "\"");
        } else {
            int idx = rnd.nextInt(usable.size());
            for (int i = 0; i < 8 && usable.get(idx).id.equals(lastAfterId); i++) {
                idx = rnd.nextInt(usable.size());
            }
            pick = usable.get(idx);
            removeFromJingleBag(pick.id);
            Log.i(TAG, "hora: vinheta sorteada da lista em memoria: \"" + pick.title
                    + "\" (restam " + jingleBag.size() + " de " + jinglePoolTotal + ")");
        }
        lastAfterId = pick.id;
        jingleBagRemaining = jingleBag.size();
        if (jingleBag.isEmpty() || usableJingles(p).isEmpty()) {
            // a ultima vinheta sorteavel saiu: remonta a lista para o proximo ciclo
            rebuildJingleBag(f, cands, "ultima vinheta sorteada");
        }
        return pick;
    }

    /** Vinhetas do bag que podem tocar depois deste aviso (fora bip e saudacao). */
    private List<Track> usableJingles(Plan p) {
        List<Track> usable = new ArrayList<>();
        for (Track c : jingleBag) {
            if (p.bip != null && c.id.equals(p.bip.id)) continue;
            if (p.greet != null && c.id.equals(p.greet.id)) continue;
            usable.add(c);
        }
        return usable;
    }

    private void removeFromJingleBag(String id) {
        for (int i = 0; i < jingleBag.size(); i++) {
            if (jingleBag.get(i).id.equals(id)) {
                jingleBag.remove(i);
                return;
            }
        }
    }

    /** (Re)monta a lista em memoria das vinhetas (ordem embaralhada). */
    private void rebuildJingleBag(String folder, List<Track> cands, String why) {
        jingleBag.clear();
        jingleBag.addAll(cands);
        Collections.shuffle(jingleBag, rnd);
        jingleBagFolder = folder;
        jinglePoolTotal = cands.size();
        jingleBagDirty = false;
        jingleBagRemaining = jingleBag.size();
        if (!cands.isEmpty()) {
            Log.i(TAG, "hora: lista de vinhetas em memoria montada (" + why + "): "
                    + jingleBag.size() + " vinheta(s)");
        }
    }

    /**
     * Arquivo HH_MM.wav ou HH_MM.mp3 da pasta de horas configurada (ex.: 14_00.wav
     * para 14:00). WAV tem preferencia sobre MP3. Devolve null se nao existe.
     */
    private File findHourFile(int hour, int minute) {
        String folder = hourFolder();
        if (folder.isEmpty() || library == null) return null;
        File d = library.folderDir(folder);
        if (d == null) return null;
        File[] fs = d.listFiles();
        if (fs == null) return null;
        String base = String.format(Locale.US, "%02d_%02d", hour, minute);
        File wav = null;
        File mp3 = null;
        for (File f : fs) {
            if (!f.isFile()) continue;
            String n = f.getName();
            int dot = n.lastIndexOf('.');
            if (dot <= 0) continue;
            if (!n.substring(0, dot).equals(base)) continue;
            String ext = n.substring(dot + 1).toLowerCase(Locale.US);
            if ("wav".equals(ext)) wav = f;
            else if ("mp3".equals(ext)) mp3 = f;
        }
        return wav != null ? wav : mp3;
    }

    private int countHourFiles() {
        String folder = hourFolder();
        if (folder.isEmpty() || library == null) return 0;
        File d = library.folderDir(folder);
        if (d == null) return 0;
        File[] fs = d.listFiles();
        if (fs == null) return 0;
        int n = 0;
        for (File f : fs) {
            if (!f.isFile()) continue;
            String name = f.getName();
            int dot = name.lastIndexOf('.');
            if (dot != 5) continue;
            String ext = name.substring(dot + 1).toLowerCase(Locale.US);
            if (!"wav".equals(ext) && !"mp3".equals(ext)) continue;
            if (Character.isDigit(name.charAt(0)) && Character.isDigit(name.charAt(1))
                    && name.charAt(2) == '_'
                    && Character.isDigit(name.charAt(3)) && Character.isDigit(name.charAt(4))) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ ciclo

    public void start() {
        enabled = prefs.getBoolean(PREF_ENABLED, false);
        intervalMin = clampInterval(prefs.getInt(PREF_INTERVAL, 10));
        purgeOldAudioOnce();
        // ao iniciar: monta a lista em memoria das vinhetas sorteadas (se houver pasta)
        final String jf0 = jingleFolder();
        if (library != null && !jf0.isEmpty()) {
            rebuildJingleBag(jf0, library.tracksIn(jf0), "inicio");
        }
        handler.post(ticker);
        if (enabled) {
            final long nowSlot = Math.floorDiv(System.currentTimeMillis(), 60000L);
            requestGenerate(nextSlotIndex(nowSlot), null);
            Log.i(TAG, "hora: ativo a cada " + intervalMin + " min (TTS so quando nao ha arquivo na pasta de horas)");
        }
    }

    public void release() {
        released = true;
        handler.removeCallbacks(ticker);
        handler.post(new Runnable() {
            @Override
            public void run() {
                cancelActive();
                releasePlan(plan);
                plan = null;
            }
        });
        engine.setDucked(false);
        try {
            if (tts != null) tts.shutdown();
        } catch (Exception ignored) {
        }
        tts = null;
        genExec.shutdownNow();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int intervalMin() {
        return intervalMin;
    }

    private static int clampInterval(int v) {
        if (v < 1) return 10;
        if (v > 120) return 120;
        return v;
    }

    /** Uma vez por revisao: apaga os audios de hora gerados pelas versoes anteriores. */
    private void purgeOldAudioOnce() {
        int rev = prefs.getInt(PREF_AUDIO_REV, 1);
        if (rev >= AUDIO_REV) return;
        File[] old = dir.listFiles();
        int n = 0;
        if (old != null) {
            for (File f : old) {
                if (f.isFile() && f.delete()) n++;
            }
        }
        prefs.edit().putInt(PREF_AUDIO_REV, AUDIO_REV).apply();
        Log.i(TAG, "hora: " + n + " audio(s) antigo(s) apagado(s)");
    }

    /** Liga/desliga e muda o intervalo (minutos); persiste em SharedPreferences. */
    public void setConfig(boolean en, int interval) {
        int iv = clampInterval(interval);
        boolean wasEnabled = enabled;
        enabled = en;
        intervalMin = iv;
        prefs.edit().putBoolean(PREF_ENABLED, en).putInt(PREF_INTERVAL, iv).apply();
        if (!en) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    cancelActive();
                }
            });
            Log.i(TAG, "hora: desligado");
            return;
        }
        if (!wasEnabled) lastSpokenSlot = Long.MIN_VALUE;
        invalidatePlan();
        final long nowSlot = Math.floorDiv(System.currentTimeMillis(), 60000L);
        requestGenerate(nextSlotIndex(nowSlot), null);
        Log.i(TAG, "hora: ligado a cada " + iv + " min");
    }

    // ---------------------------------------------------------------- disparo

    private void tick() {
        long now = System.currentTimeMillis();
        long nowSlot = Math.floorDiv(now, 60000L);
        // Pre-carrega o proximo aviso quando faltar pouco (cobre mudancas de config).
        long next = nextSlotIndex(nowSlot);
        long msToNext = next * 60000L - now;
        if (msToNext <= PRELOAD_LEAD_MS) ensurePlan(next);

        int interval = intervalMin;
        if (interval <= 0) return;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        int sec = cal.get(Calendar.SECOND);
        if ((nowSlot % interval) == 0 && sec <= SLOT_MAX_SECOND && nowSlot != lastSpokenSlot) {
            lastSpokenSlot = nowSlot;
            announceSlot(nowSlot);
        }
    }

    private void announceSlot(final long slotMinuteIdx) {
        if (released || !enabled) return;
        long nowSlot = Math.floorDiv(System.currentTimeMillis(), 60000L);
        if (nowSlot != slotMinuteIdx) return;
        ensurePlan(slotMinuteIdx);
        if (plan == null || plan.slot != slotMinuteIdx) return;
        if (!plan.prepared && plan.hourFile != null) {
            // emergencia (ex.: aviso ligado em cima da hora): mede os ganhos e
            // prepara agora mesmo, sem esperar o proximo tick
            if (!plan.gainsReady) {
                measureGainsNow(plan);
            }
            if (prepareParts(plan)) plan.prepared = true;
        }
        if (!plan.prepared) {
            if (plan.hourFile == null) {
                Log.i(TAG, "hora: slot " + plan.label + " sem audio pronto; gerando TTS agora");
                requestGenerate(slotMinuteIdx, new Runnable() {
                    @Override
                    public void run() {
                        if (released || !enabled) return;
                        long ns = Math.floorDiv(System.currentTimeMillis(), 60000L);
                        if (ns != slotMinuteIdx) return;
                        if (active != null) return;
                        releasePlan(plan);
                        plan = null;
                        ensurePlan(slotMinuteIdx);
                        if (plan != null && plan.prepared) {
                            startPlan(plan);
                        } else {
                            Log.w(TAG, "hora: sem audio para " + hhmmForSlot(slotMinuteIdx));
                        }
                    }
                });
            }
            return;
        }
        startPlan(plan);
    }

    /**
     * Garante que o plano do slot esta montado com TODAS as partes preparadas
     * antes do aviso comecar: bip, saudacao, hora e a vinheta sorteada depois
     * da hora. O sorteio acontece aqui (pre-carregamento) e os ganhos do
     * normalizador sao medidos em background (pode levar segundos no TV Box,
     * por isso nunca no meio da execucao). Se faltar o TTS, pede a geracao e
     * tenta de novo no proximo tick.
     */
    private void ensurePlan(long slot) {
        if (released) return;
        if (plan != null && plan.slot != slot) {
            if (plan == active) return; // nao mexe no que esta tocando
            releasePlan(plan);
            plan = null;
        }
        if (plan == null) {
            Plan p = buildPlan(slot);
            plan = p;
            if (p.hourFile == null) {
                requestGenerate(slot, null);
                return;
            }
            prewarmGains(p);
            return;
        }
        Plan p = plan;
        if (p.prepared) return;
        if (p.hourFile == null) {
            // TTS deste slot pode ter ficado pronto agora
            File tt = p.ttsTarget;
            if (tt != null && tt.isFile() && tt.length() > 44) {
                p.hourFile = tt;
                p.hourFromFolder = false;
                prewarmGains(p);
            } else {
                requestGenerate(slot, null);
            }
            return;
        }
        if (!p.gainsReady) {
            prewarmGains(p);
            return; // medindo ganhos em background; o tick chama de novo
        }
        if (prepareParts(p)) {
            p.prepared = true;
            Log.i(TAG, "hora: pre-carregado slot " + p.label + " (" + describePlan(p) + ")");
        } else {
            releasePlan(p);
            plan = null;
        }
    }

    /** Mede os ganhos do normalizador em background (fora da thread principal). */
    private void prewarmGains(final Plan p) {
        if (p.gainsRequested) return;
        p.gainsRequested = true;
        genExec.execute(new Runnable() {
            @Override
            public void run() {
                final long t0 = SystemClock.elapsedRealtime();
                final float gb = p.bip != null ? normalizer.gainForTrack(p.bip) : 1f;
                final float gg = p.greet != null ? normalizer.gainForTrack(p.greet) : 1f;
                final float gh = p.hourFile != null ? normalizer.gainForFile(p.hourFile) : 1f;
                final float ga = p.after != null ? normalizer.gainForTrack(p.after) : 1f;
                final long ms = SystemClock.elapsedRealtime() - t0;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (plan != p) return;
                        p.gainBip = gb;
                        p.gainGreet = gg;
                        p.gainHour = gh;
                        p.gainAfter = ga;
                        p.gainsReady = true;
                        Log.i(TAG, "hora: ganhos do slot " + p.label + " pre-medidos em " + ms
                                + " ms (background: bip=" + String.format(Locale.US, "%.2f", gb)
                                + ", saudacao=" + String.format(Locale.US, "%.2f", gg)
                                + ", hora=" + String.format(Locale.US, "%.2f", gh)
                                + ", depois=" + String.format(Locale.US, "%.2f", ga) + ")");
                    }
                });
            }
        });
    }

    private void measureGainsNow(Plan p) {
        p.gainsRequested = true;
        p.gainBip = p.bip != null ? normalizer.gainForTrack(p.bip) : 1f;
        p.gainGreet = p.greet != null ? normalizer.gainForTrack(p.greet) : 1f;
        p.gainHour = p.hourFile != null ? normalizer.gainForFile(p.hourFile) : 1f;
        p.gainAfter = p.after != null ? normalizer.gainForTrack(p.after) : 1f;
        p.gainsReady = true;
    }

    private void invalidatePlan() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (plan != null && plan != active) {
                    releasePlan(plan);
                    plan = null;
                }
            }
        });
    }

    private Plan buildPlan(long slot) {
        Plan p = new Plan();
        p.slot = slot;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(slot * 60000L + 500L);
        p.hour = c.get(Calendar.HOUR_OF_DAY);
        p.minute = c.get(Calendar.MINUTE);
        p.label = hhmm(p.hour, p.minute);
        p.bip = resolveBip();
        p.greet = resolveVinheta(p.hour);
        p.hourFile = findHourFile(p.hour, p.minute);
        p.hourFromFolder = p.hourFile != null;
        if (p.hourFile == null) {
            String lang = phraseLang(Locale.getDefault());
            File f = fileFor(p.hour, p.minute, lang, p.greet != null);
            p.ttsTarget = f;
            if (f.isFile() && f.length() > 44) p.hourFile = f;
        }
        // a vinheta depois da hora e sorteada ja no pre-carregamento (v0.12.0)
        // para estar preparada antes de o aviso comecar
        if (jingleAfter) {
            p.after = drawAfter(p);
            if (p.after != null) {
                Log.i(TAG, "hora: vinheta depois da hora sorteada no pre-carregamento: \""
                        + p.after.title + "\"");
            }
        }
        p.signature = (p.bip == null ? "-" : p.bip.id) + "|"
                + (p.greet == null ? "-" : p.greet.id) + "|"
                + (p.hourFile == null ? "tts" : p.hourFile.getAbsolutePath()) + "|"
                + (p.after == null ? "-" : p.after.id);
        return p;
    }

    private String describePlan(Plan p) {
        String bip = p.bip == null ? "nenhum" : "\"" + p.bip.title + "\"";
        String greet = p.greet == null ? "nenhuma" : "\"" + p.greet.title + "\"";
        String hour = p.hourFile == null ? "TTS (gerando)"
                : (p.hourFromFolder ? "arquivo da pasta " : "TTS ") + p.hourFile.getName();
        String after = p.after != null ? "\"" + p.after.title + "\""
                : (jingleAfter ? "sem vinheta na pasta" : "desligada");
        return "bip=" + bip + ", saudacao=" + greet + ", hora=" + hour + ", vinheta depois=" + after;
    }

    // ------------------------------------------------------------- preparo

    private boolean prepareParts(Plan p) {
        p.pBip = null;
        p.pGreet = null;
        p.pHour = null;
        p.pAfter = null;
        if (p.bip != null) {
            p.pBip = prepareTrack(p.bip, "bip da hora certa", p.gainBip);
        }
        if (p.greet != null && (p.bip == null || !p.greet.id.equals(p.bip.id))) {
            p.pGreet = prepareTrack(p.greet, "saudacao", p.gainGreet);
        }
        if (p.hourFile == null) return false;
        p.pHour = prepareFile(p.hourFile, "hora", p.gainHour);
        if (p.pHour == null) return false;
        if (p.after != null && (p.bip == null || !p.after.id.equals(p.bip.id))
                && (p.greet == null || !p.after.id.equals(p.greet.id))) {
            p.pAfter = prepareTrack(p.after, "vinheta depois", p.gainAfter);
        }
        attachFallback(p, p.pBip, 0);
        attachFallback(p, p.pGreet, 1);
        attachFallback(p, p.pHour, 2);
        attachFallback(p, p.pAfter, 3);
        p.currentStage = -1;
        return true;
    }

    /**
     * O avanco normal e por tempo (crossfade agendado em playStage). O
     * onCompletion fica so como rede de seguranca: se o fim chegar antes do
     * agendado, dispara o mesmo avanco uma unica vez.
     */
    private void attachFallback(final Plan p, final Part part, final int stageIdx) {
        if (part == null) return;
        part.mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer m) {
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (active == p && p.currentStage == stageIdx && p.advance != null) {
                            Runnable r = p.advance;
                            p.advance = null;
                            handler.removeCallbacks(r);
                            r.run();
                        }
                    }
                });
            }
        });
        part.mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer m, int what, int extra) {
                Log.w(TAG, "hora: erro ao tocar " + part.desc + " (" + what + "," + extra + ")");
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (active != p) return;
                        if (p.advance != null) {
                            handler.removeCallbacks(p.advance);
                            p.advance = null;
                        }
                        playStage(p, stageIdx + 1);
                    }
                });
                return true;
            }
        });
    }

    private Part prepareFile(File f, String what, float normGain) {
        Part pt = new Part();
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            pt.mp = mp;
            pt.desc = what + " " + f.getName();
            configurePart(pt, normGain, true);
            return pt;
        } catch (Exception e) {
            Log.w(TAG, "hora: falha ao preparar " + what + " " + f.getName(), e);
            releasePart(pt);
            return null;
        }
    }

    private Part prepareTrack(Track t, String what, float normGain) {
        Part pt = new Part();
        try {
            MediaPlayer mp = new MediaPlayer();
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
            pt.mp = mp;
            pt.desc = what + " \"" + t.title + "\"";
            configurePart(pt, normGain, false);
            return pt;
        } catch (Exception e) {
            Log.w(TAG, "hora: falha ao preparar " + what + " " + t.title, e);
            releasePart(pt);
            return null;
        }
    }

    /** Aplica normalizador + LoudnessEnhancer e calcula o pico (80% do volume). */
    private void configurePart(Part pt, float normGain, boolean isVoice) {
        pt.normGain = normGain;
        int boostMb = VolumeNormalizer.enhancerGainMb(normGain);
        if (boostMb <= 0 && isVoice && normGain >= 0.999f) {
            // medicao indisponivel: mantem o reforco antigo para a voz
            boostMb = VOICE_BOOST_MB;
        }
        pt.boostMb = boostMb;
        float base = boostMb > 0 ? 1.0f : Math.max(0.02f, Math.min(1.0f, normGain));
        pt.peakVol = VOICE_GAIN * base;
        if (boostMb > 0) {
            try {
                pt.enh = new LoudnessEnhancer(pt.mp.getAudioSessionId());
                pt.enh.setTargetGain(boostMb);
                pt.enh.setEnabled(true);
            } catch (Throwable t) {
                pt.enh = null;
                Log.w(TAG, "hora: LoudnessEnhancer indisponivel: " + t);
            }
        }
        pt.durationMs = pt.mp.getDuration();
        pt.mp.setVolume(0f, 0f);
    }

    private void releasePart(Part pt) {
        if (pt == null) return;
        if (pt.enh != null) {
            try {
                pt.enh.setEnabled(false);
            } catch (Exception ignored) {
            }
            try {
                pt.enh.release();
            } catch (Exception ignored) {
            }
            pt.enh = null;
        }
        if (pt.mp != null) {
            try {
                pt.mp.reset();
            } catch (Exception ignored) {
            }
            try {
                pt.mp.release();
            } catch (Exception ignored) {
            }
            pt.mp = null;
        }
    }

    private void releasePlan(Plan p) {
        if (p == null) return;
        if (p.advance != null) {
            handler.removeCallbacks(p.advance);
            p.advance = null;
        }
        releasePart(p.pBip);
        releasePart(p.pGreet);
        releasePart(p.pHour);
        releasePart(p.pAfter);
        p.pBip = null;
        p.pGreet = null;
        p.pHour = null;
        p.pAfter = null;
        p.prepared = false;
        p.currentStage = -1;
        p.unduckStarted = false;
    }

    private void startPlan(final Plan p) {
        if (active != null) cancelActive();
        active = p;
        lastSpoken = p.label;
        lastSpokenSlot = p.slot;
        engine.setDucked(true);
        Log.i(TAG, "hora: anunciando " + p.label + " [" + describePlan(p)
                + "] por cima da musica (musica em " + Math.round(0.15f * 100)
                + "%, hora e vinheta em " + Math.round(VOICE_GAIN * 100) + "%; tudo pre-carregado)");
        playStage(p, 0);
    }

    private static Part partAt(Plan p, int stage) {
        if (stage == 0) return p.pBip;
        if (stage == 1) return p.pGreet;
        if (stage == 2) return p.pHour;
        if (stage == 3) return p.pAfter;
        return null;
    }

    private static boolean hasPartFrom(Plan p, int stage) {
        for (int s = stage; s <= 3; s++) {
            if (partAt(p, s) != null) return true;
        }
        return false;
    }

    /**
     * Estagios do aviso: 0 = bip da hora certa, 1 = saudacao do periodo,
     * 2 = hora, 3 = vinheta depois da hora. Todas as partes ja estao
     * preparadas; a proxima entra faltando 1 s para o fim da atual (crossfade:
     * a atual sai em fade-out durante o lead, a proxima entra em fade-in).
     */
    private void playStage(final Plan p, final int stage) {
        if (released || !enabled || active != p) return;
        Part part = partAt(p, stage);
        if (stage > 3) {
            finishPlan(p);
            return;
        }
        if (part == null) {
            playStage(p, stage + 1);
            return;
        }
        p.currentStage = stage;
        int nextStage = -1;
        for (int s = stage + 1; s <= 3; s++) {
            if (partAt(p, s) != null) {
                nextStage = s;
                break;
            }
        }
        // A faixa da hora (estagio 2: WAV/MP3 da pasta de horas ou TTS) nao pode
        // ser cortada nem sobreposta: transicoes de/para a hora nao usam crossfade.
        final boolean noCross = (stage == 2) || (nextStage == 2);
        try {
            part.mp.setVolume(0f, 0f);
            part.mp.start();
            final long dur = part.durationMs > 0 ? part.durationMs : 1000L;
            final long lead = noCross ? 0L
                    : Math.min(CROSSFADE_LEAD_MS, Math.max(0L, dur - MIN_SOLO_MS));
            final int fadeOutMs = noCross ? 0 : (int) Math.max(120L, lead);
            final int fadeInMs = noCross ? 80
                    : (int) Math.max(80L, Math.min(FADE_IN_MS, lead > 0 ? lead : 150L));
            Log.i(TAG, "hora: tocando " + part.desc + " (" + dur + " ms; ganho "
                    + String.format(Locale.US, "%.2f", part.normGain) + " = "
                    + String.format(Locale.US, "%.1f", VolumeNormalizer.gainToDb(part.normGain))
                    + " dB; enhancer " + part.boostMb + " mB; volume "
                    + Math.round(VOICE_GAIN * 100) + "%; "
                    + (noCross
                            ? "SEM crossfade (faixa da hora): a proxima comeca quando esta terminar, fade-in "
                                    + fadeInMs + " ms)"
                            : "crossfade: proxima entra faltando " + lead + " ms, fade-in "
                                    + fadeInMs + " ms, fade-out " + fadeOutMs + " ms)"));
            fadePart(part, 0f, part.peakVol, fadeInMs);
            final Runnable adv = new Runnable() {
                @Override
                public void run() {
                    if (released || !enabled || active != p || p.currentStage != stage) return;
                    p.advance = null;
                    if (fadeOutMs > 0) fadePart(part, part.peakVol, 0f, fadeOutMs);
                    if (hasPartFrom(p, stage + 1)) {
                        playStage(p, stage + 1);
                    } else {
                        // ultima parte: devolve a musica JA no inicio do fade-out,
                        // para ela subir enquanto o jingle sai (sem buraco no fim)
                        if (!p.unduckStarted) {
                            p.unduckStarted = true;
                            engine.setDucked(false);
                            Log.i(TAG, "hora: ultima parte em fade-out; musica voltando (duck off)");
                        }
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (active == p) finishPlan(p);
                            }
                        }, fadeOutMs);
                    }
                }
            };
            if (p.advance != null) handler.removeCallbacks(p.advance);
            p.advance = adv;
            // sem crossfade o avanco vem do onCompletion (fim natural) e este
            // postDelayed fica apenas como rede de seguranca
            handler.postDelayed(adv, noCross ? (dur + 1200L) : Math.max(0L, dur - lead));
        } catch (Exception e) {
            Log.w(TAG, "hora: falha ao tocar " + part.desc, e);
            if (p.advance != null) {
                handler.removeCallbacks(p.advance);
                p.advance = null;
            }
            playStage(p, stage + 1);
        }
    }

    private void finishPlan(Plan p) {
        if (active != p) return;
        boolean unduck = p.unduckStarted;
        active = null;
        releasePlan(p);
        if (plan == p) plan = null;
        if (!unduck) engine.setDucked(false);
        final long next = nextSlotIndex(p.slot);
        Log.i(TAG, "hora: aviso " + p.label + " concluido; pre-carregando o proximo ("
                + hhmmForSlot(next) + ")");
        if (!released && enabled) {
            // deixa o duck da musica subir antes de gastar a thread principal
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (released || !enabled) return;
                    if (active == null) ensurePlan(next);
                }
            }, NEXT_PREPARE_DELAY_MS);
        }
    }

    private void fadePart(final Part part, final float from, final float to, final int ms) {
        final int seq = ++part.fadeSeq;
        final long t0 = SystemClock.elapsedRealtime();
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (active == null || part.fadeSeq != seq) return;
                float k = Math.min(1f, (SystemClock.elapsedRealtime() - t0) / (float) Math.max(1, ms));
                float v = from + (to - from) * k;
                try {
                    part.mp.setVolume(v, v);
                } catch (Exception ignored) {
                }
                if (k < 1f) handler.postDelayed(this, 40L);
            }
        });
    }

    private void cancelActive() {
        if (active != null) {
            Plan p = active;
            active = null;
            releasePlan(p);
            if (plan == p) plan = null;
        }
        engine.setDucked(false);
    }

    // ------------------------------------------------------------- sintese

    private long nextSlotIndex(long fromSlot) {
        int interval = Math.max(1, intervalMin);
        return ((fromSlot / interval) + 1) * interval;
    }

    private File fileFor(int hour, int minute, String lang, boolean timeOnly) {
        return new File(dir, String.format(Locale.US, "%02d%02d_%s%s.wav", hour, minute, lang,
                timeOnly ? "_h" : ""));
    }

    private static String hhmm(int hour, int minute) {
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    /** Idioma do texto: pt (pt-BR/pt-PT) ou en (qualquer outro cai em en). */
    static String phraseLang(Locale l) {
        return "pt".equals(l.getLanguage()) ? "pt" : "en";
    }

    private static Locale ttsLocale(String lang, Locale sys) {
        if ("pt".equals(lang)) {
            return "pt".equals(sys.getLanguage()) ? sys : new Locale("pt", "BR");
        }
        return "en".equals(sys.getLanguage()) ? sys : Locale.US;
    }

    /**
     * Frase da hora no idioma pedido: hora local 12h com saudacao e pontuacao
     * (mais animada), variando por periodo do dia.
     */
    static String phraseFor(String lang, int hour24, int minute) {
        return phraseFor(lang, hour24, minute, true);
    }

    /**
     * Frase da hora no idioma pedido: hora local 12h com pontuacao, variando por
     * periodo do dia. Com withGreeting=false (modo vinheta) fala so as horas.
     */
    static String phraseFor(String lang, int hour24, int minute, boolean withGreeting) {
        if ("pt".equals(lang)) {
            String greet = hour24 >= 5 && hour24 < 12 ? "Bom dia"
                    : hour24 >= 12 && hour24 < 18 ? "Boa tarde" : "Boa noite";
            String body;
            if (hour24 == 0 && minute == 0) {
                body = "meia-noite";
            } else if (hour24 == 12 && minute == 0) {
                body = "meio-dia";
            } else {
                int h12 = hour24 % 12;
                if (h12 == 0) h12 = 12;
                String horas = h12 == 1 ? "uma hora" : h12 + " horas";
                body = minute == 0 ? "São " + horas
                        : "São " + horas + " e " + (minute == 1 ? "um minuto" : minute + " minutos");
            }
            if (withGreeting) return greet + "! " + body + "!";
            return capitalize(body) + "!";
        }
        String greet = hour24 >= 5 && hour24 < 12 ? "Good morning"
                : hour24 >= 12 && hour24 < 18 ? "Good afternoon" : "Good evening";
        int h12 = hour24 % 12;
        if (h12 == 0) h12 = 12;
        String ap = hour24 < 12 ? "AM" : "PM";
        String body;
        if (minute == 0) {
            body = "The time is " + h12 + " " + ap;
        } else {
            String mm = minute < 10 ? "oh " + minute : String.valueOf(minute);
            body = "The time is " + h12 + " " + mm + " " + ap;
        }
        if (withGreeting) return greet + "! " + body + "!";
        return body + "!";
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * Tom da voz por periodo: madrugada e manha mais brandos; tarde e noite com
     * vigor de locucao de radio (o volume alto vem do LoudnessEnhancer +10 dB).
     */
    static Bundle voiceParams(int hour24, int minute) {
        float rate;
        float pitch;
        if (hour24 < 5) {
            // madrugada: bem mais brando
            rate = 0.98f;
            pitch = 1.00f;
        } else if (hour24 < 12) {
            // manha: brando, ainda claro
            rate = 1.05f;
            pitch = 1.08f;
        } else if (hour24 < 18) {
            // tarde: vigor
            rate = 1.12f;
            pitch = 1.17f;
        } else {
            // noite: vigor
            rate = 1.10f;
            pitch = 1.15f;
        }
        int v = (hour24 * 7 + minute) % 3 - 1;
        rate += v * 0.02f;
        pitch += v * 0.04f;
        Bundle b = new Bundle();
        b.putFloat(KEY_RATE, rate);
        b.putFloat(KEY_PITCH, pitch);
        b.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
        return b;
    }

    /** Escolhe o primeiro idioma aceito pelo motor TTS (fallback para idioma base). */
    private Locale pickLanguage(TextToSpeech t, String lang, Locale sys) {
        java.util.ArrayList<Locale> cands = new java.util.ArrayList<>();
        if (lang.equals(sys.getLanguage())) cands.add(sys);
        if ("pt".equals(lang)) {
            cands.add(new Locale("pt", "BR"));
            cands.add(new Locale("pt", "PT"));
            cands.add(new Locale("pt"));
        } else {
            cands.add(Locale.US);
            cands.add(Locale.UK);
            cands.add(Locale.ENGLISH);
        }
        for (Locale c : cands) {
            int r = t.setLanguage(c);
            if (r >= TextToSpeech.LANG_AVAILABLE) {
                Log.i(TAG, "hora: TTS idioma " + c + " (code " + r + ")");
                return c;
            }
            Log.w(TAG, "hora: TTS sem suporte para " + c + " (code " + r + ")");
        }
        return null;
    }

    /**
     * Gera o WAV do slot com o TTS do sistema SO se nao houver arquivo na pasta
     * de horas nem WAV gerado antes (caminho normal: arquivos HH_MM.wav/.mp3,
     * sem TTS nenhum).
     */
    private void requestGenerate(final long slotMinuteIdx, final Runnable onDone) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(slotMinuteIdx * 60000L + 500L);
        final int hour = c.get(Calendar.HOUR_OF_DAY);
        final int minute = c.get(Calendar.MINUTE);
        if (findHourFile(hour, minute) != null) {
            if (onDone != null) handler.post(onDone);
            return;
        }
        final Locale sys = Locale.getDefault();
        final String lang = phraseLang(sys);
        final boolean timeOnly = resolveVinheta(hour) != null;
        final File f = fileFor(hour, minute, lang, timeOnly);
        if (f.isFile() && f.length() > 44) {
            if (onDone != null) handler.post(onDone);
            return;
        }
        final String name = f.getName();
        synchronized (generating) {
            if (!generating.add(name)) {
                if (onDone != null) handler.postDelayed(onDone, 1200L);
                return;
            }
        }
        genExec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    synthesize(f, hour, minute, sys, lang, timeOnly);
                } finally {
                    synchronized (generating) {
                        generating.remove(name);
                    }
                    if (onDone != null) handler.post(onDone);
                }
            }
        });
    }

    private boolean synthesize(File out, int hour, int minute, Locale sysLocale, String lang, boolean timeOnly) {
        if (!ensureTtsReady()) {
            Log.w(TAG, "hora: TTS indisponivel (sem motor de voz neste aparelho)");
            return false;
        }
        TextToSpeech t = tts;
        if (t == null) return false;
        Locale target = pickLanguage(t, lang, sysLocale);
        if (target == null) {
            Log.w(TAG, "hora: TTS sem suporte/dados para " + ttsLocale(lang, sysLocale));
            return false;
        }
        String text = phraseFor(lang, hour, minute, !timeOnly);
        Bundle params = voiceParams(hour, minute);
        File tmp = new File(out.getParentFile(), out.getName() + ".tmp");
        if (tmp.exists()) tmp.delete();
        CountDownLatch latch = new CountDownLatch(1);
        synthLatch = latch;
        synthError = false;
        int ret = t.synthesizeToFile(text, params, tmp, "lrf-time-" + System.nanoTime());
        if (ret != TextToSpeech.SUCCESS) {
            Log.w(TAG, "hora: synthesizeToFile retornou " + ret);
            return false;
        }
        boolean ok;
        try {
            ok = latch.await(25, TimeUnit.SECONDS) && !synthError;
        } catch (InterruptedException e) {
            ok = false;
        }
        if (!ok || !tmp.isFile() || tmp.length() <= 44) {
            Log.w(TAG, "hora: sintese falhou (ok=" + ok
                    + (tmp.isFile() ? ", " + tmp.length() + " B" : ", sem arquivo")
                    + ") texto=\"" + text + "\"");
            if (tmp.exists()) tmp.delete();
            return false;
        }
        if (out.exists()) out.delete();
        if (!tmp.renameTo(out)) {
            Log.w(TAG, "hora: rename falhou para " + out.getName());
            return false;
        }
        Log.i(TAG, "hora: arquivo TTS gerado " + out.getName() + " (" + out.length()
                + " B, " + target + ", pitch=" + params.getFloat(KEY_PITCH)
                + ", rate=" + params.getFloat(KEY_RATE)
                + ") texto=\"" + text + "\"");
        return true;
    }

    private boolean ensureTtsReady() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                initTtsIfNeeded();
            }
        });
        try {
            if (!ttsInitLatch.await(10, TimeUnit.SECONDS)) return false;
        } catch (InterruptedException e) {
            return false;
        }
        return ttsReady;
    }

    private void initTtsIfNeeded() {
        if (tts != null || ttsUnavailable) return;
        try {
            tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    if (status == TextToSpeech.SUCCESS && tts != null) {
                        ttsReady = true;
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override
                            public void onStart(String utteranceId) {
                            }

                            @Override
                            public void onDone(String utteranceId) {
                                CountDownLatch l = synthLatch;
                                if (l != null) l.countDown();
                            }

                            @Override
                            public void onError(String utteranceId) {
                                synthError = true;
                                CountDownLatch l = synthLatch;
                                if (l != null) l.countDown();
                            }

                            @Override
                            public void onError(String utteranceId, int errorCode) {
                                synthError = true;
                                CountDownLatch l = synthLatch;
                                if (l != null) l.countDown();
                            }
                        });
                        Log.i(TAG, "hora: TTS pronto (" + tts.getDefaultEngine() + ")");
                    } else {
                        ttsUnavailable = true;
                        ttsReady = false;
                        Log.w(TAG, "hora: TTS init falhou (status=" + status + ")");
                    }
                    ttsInitLatch.countDown();
                }
            });
        } catch (Exception e) {
            ttsUnavailable = true;
            ttsInitLatch.countDown();
            Log.w(TAG, "hora: TTS indisponivel: " + e);
        }
    }

    private static String hhmmForSlot(long slotMinuteIdx) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(slotMinuteIdx * 60000L + 500L);
        return hhmm(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    // ------------------------------------------------------------------ status

    public JSONObject statusJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("enabled", enabled);
            o.put("interval", intervalMin);
            long nowSlot = Math.floorDiv(System.currentTimeMillis(), 60000L);
            long nextSlot = nextSlotIndex(nowSlot);
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(nextSlot * 60000L + 500L);
            int nh = c.get(Calendar.HOUR_OF_DAY);
            int nm = c.get(Calendar.MINUTE);
            o.put("next", hhmm(nh, nm));
            File hourNext = findHourFile(nh, nm);
            File wavNext = fileFor(nh, nm, phraseLang(Locale.getDefault()), resolveVinheta(nh) != null);
            if (hourNext != null) {
                o.put("nextReady", true);
                o.put("nextSource", "folder");
                o.put("nextFile", hourNext.getName());
            } else if (wavNext.isFile() && wavNext.length() > 44) {
                o.put("nextReady", true);
                o.put("nextSource", "tts_cache");
                o.put("nextFile", wavNext.getName());
            } else {
                o.put("nextReady", false);
                o.put("nextSource", "tts");
                o.put("nextFile", wavNext.getName());
            }
            o.put("last", lastSpoken);
            o.put("ttsReady", ttsReady);
            o.put("ttsUnavailable", ttsUnavailable);
            o.put("zone", TimeZone.getDefault().getID());
            o.put("locale", Locale.getDefault().toLanguageTag());
            o.put("dir", dir.getAbsolutePath());
            o.put("jingleFolder", jingleFolder());
            o.put("hourFolder", hourFolder());
            o.put("hourFiles", countHourFiles());
            o.put("jingleAfter", jingleAfter);
            o.put("jingleHora", jingleHora());
            String jf = jingleFolder();
            int afterCandidates = 0;
            if (library != null && !jf.isEmpty()) afterCandidates = library.tracksIn(jf).size();
            o.put("afterCandidates", afterCandidates);
            o.put("afterRemaining", jingleBagRemaining);
            Calendar now = Calendar.getInstance();
            JSONObject v = new JSONObject();
            v.put("dia", vinDia);
            v.put("tarde", vinTarde);
            v.put("noite", vinNoite);
            v.put("active", resolveVinheta(now.get(Calendar.HOUR_OF_DAY)) != null);
            v.put("period", periodFor(now.get(Calendar.HOUR_OF_DAY)));
            o.put("vinhetas", v);
            JSONArray lib = new JSONArray();
            if (library != null && !jf.isEmpty()) {
                String prefix = jf + "/";
                for (Track t : library.getTracks()) {
                    if (t.rootId.equals(jf) || t.id.startsWith(prefix)) {
                        lib.put(library.trackJson(t));
                    }
                }
            }
            // lista curta so com id/titulo/pasta das vinhetas da pasta configurada
            JSONArray opts = new JSONArray();
            for (int i = 0; i < lib.length(); i++) {
                JSONObject t = lib.optJSONObject(i);
                if (t == null) continue;
                opts.put(new JSONObject().put("id", t.optString("id"))
                        .put("title", t.optString("title"))
                        .put("folder", t.optString("folder")));
            }
            v.put("options", opts);
        } catch (JSONException ignored) {
        }
        return o;
    }
}
