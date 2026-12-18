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
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Aviso de hora falado por cima da musica (funcionalidade opcional).
 *
 * Regras:
 *  - Nunca entra na playlist/fila: a voz toca num MediaPlayer proprio enquanto
 *    o PlaybackEngine abaixa o volume da musica (duck com fade) e o devolve
 *    depois (fade-in/fade-out).
 *  - O texto e o idioma seguem o Android (Locale.getDefault()): pt ou en.
 *  - O audio e sintetizado com o TextToSpeech do sistema para um WAV em
 *    arquivos privados do app (files/time/HHMM_<lang>.wav), fora da playlist e
 *    fora da biblioteca. Os arquivos ja gerados nunca sao apagados.
 *  - Sempre que o ultimo aviso termina de ser falado, o proximo horario e
 *    gerado em background (fica pronto antes de tocar).
 *  - Habilitado/intervalo (minutos) ficam em SharedPreferences e podem ser
 *    alterados pela API POST /api/time.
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

    /** v5: frases so com as horas (modo vinheta) e tons por periodo. */
    private static final int AUDIO_REV = 5;
    /** Reforco de volume da voz (mB; 1000 mB = +10 dB). */
    private static final int VOICE_BOOST_MB = 1000;
    /** Chaves de entonacao do TextToSpeech (nao expostas no SDK). */
    private static final String KEY_RATE = "rate";
    private static final String KEY_PITCH = "pitch";
    private static final long TICK_MS = 500L;
    private static final int FADE_IN_MS = 400;
    private static final int FADE_OUT_MS = 300;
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

    private volatile boolean enabled;
    private volatile int intervalMin;
    private volatile boolean released;
    private volatile String vinDia = "";
    private volatile String vinTarde = "";
    private volatile String vinNoite = "";
    private volatile String jingleFolder = "";

    // TTS (inicializado sob demanda, no thread principal)
    private TextToSpeech tts;
    private volatile boolean ttsReady;
    private volatile boolean ttsUnavailable;
    private final CountDownLatch ttsInitLatch = new CountDownLatch(1);
    private volatile CountDownLatch synthLatch;
    private volatile boolean synthError;

    // Voz
    private MediaPlayer voice;
    private LoudnessEnhancer enhancer;
    private Runnable voiceFadeOut;
    private long lastSpokenSlot = Long.MIN_VALUE;
    private volatile String lastSpoken = "";

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (released) return;
            if (enabled) checkNow();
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
        loadVinhetas();
    }

    private void loadVinhetas() {
        vinDia = prefs.getString(PREF_VIN_DIA, "");
        vinTarde = prefs.getString(PREF_VIN_TARDE, "");
        vinNoite = prefs.getString(PREF_VIN_NOITE, "");
        jingleFolder = prefs.getString(PREF_JINGLE_FOLDER, "");
    }

    /** Pasta de vinhetas configurada (id de pasta da biblioteca; "" = nao definida). */
    public String jingleFolder() {
        return jingleFolder == null ? "" : jingleFolder;
    }

    public synchronized void setJingleFolder(String folderId) {
        jingleFolder = folderId == null ? "" : folderId.trim();
        prefs.edit().putString(PREF_JINGLE_FOLDER, jingleFolder).apply();
        Log.i(TAG, "hora: pasta de vinhetas = "
                + (jingleFolder.isEmpty() ? "(nenhuma)" : jingleFolder));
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

    // ------------------------------------------------------------------ ciclo

    public void start() {
        enabled = prefs.getBoolean(PREF_ENABLED, false);
        intervalMin = clampInterval(prefs.getInt(PREF_INTERVAL, 10));
        purgeOldAudioOnce();
        handler.post(ticker);
        if (enabled) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    initTtsIfNeeded();
                }
            });
            final long nowSlot = Math.floorDiv(System.currentTimeMillis(), 60000L);
            requestGenerate(nextSlotIndex(nowSlot), null);
            Log.i(TAG, "hora: ativo a cada " + intervalMin + " min");
        }
    }

    public void release() {
        released = true;
        handler.removeCallbacks(ticker);
        stopVoice();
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
                    stopVoice();
                    engine.setDucked(false);
                }
            });
            Log.i(TAG, "hora: desligado");
            return;
        }
        if (!wasEnabled) lastSpokenSlot = Long.MIN_VALUE;
        handler.post(new Runnable() {
            @Override
            public void run() {
                initTtsIfNeeded();
            }
        });
        final long nowSlot = Math.floorDiv(System.currentTimeMillis(), 60000L);
        requestGenerate(nextSlotIndex(nowSlot), null);
        Log.i(TAG, "hora: ligado a cada " + iv + " min");
    }

    // ---------------------------------------------------------------- disparo

    private void checkNow() {
        long now = System.currentTimeMillis();
        long minuteIdx = Math.floorDiv(now, 60000L);
        int interval = intervalMin;
        if (interval <= 0) return;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        int sec = cal.get(Calendar.SECOND);
        if ((minuteIdx % interval) == 0 && sec <= SLOT_MAX_SECOND && minuteIdx != lastSpokenSlot) {
            lastSpokenSlot = minuteIdx;
            announceSlot(minuteIdx);
        }
    }

    private void announceSlot(final long slotMinuteIdx) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(slotMinuteIdx * 60000L + 500L);
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int minute = c.get(Calendar.MINUTE);
        final String label = hhmm(hour, minute);
        final String lang = phraseLang(Locale.getDefault());
        final boolean timeOnly = resolveVinheta(hour) != null;
        final File f = fileFor(hour, minute, lang, timeOnly);
        Log.i(TAG, "hora: slot " + label + " -> " + f.getName()
                + (f.isFile() && f.length() > 44 ? " (arquivo pronto)" : " (gerando agora)")
                + (timeOnly ? " [vinheta + fala das horas]" : " [fala com saudacao]")
                + " [" + TimeZone.getDefault().getID() + ", " + Locale.getDefault().toLanguageTag() + "]");
        if (f.isFile() && f.length() > 44) {
            play(f, slotMinuteIdx, label, timeOnly);
            return;
        }
        requestGenerate(slotMinuteIdx, new Runnable() {
            @Override
            public void run() {
                if (released || !enabled) return;
                long nowSlot = Math.floorDiv(System.currentTimeMillis(), 60000L);
                if (nowSlot != slotMinuteIdx) return;
                if (f.isFile() && f.length() > 44) {
                    play(f, slotMinuteIdx, label, timeOnly);
                } else {
                    Log.w(TAG, "hora: sem audio para " + label + " (sintese indisponivel)");
                }
            }
        });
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

    private void requestGenerate(final long slotMinuteIdx, final Runnable onDone) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(slotMinuteIdx * 60000L + 500L);
        final int hour = c.get(Calendar.HOUR_OF_DAY);
        final int minute = c.get(Calendar.MINUTE);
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
        Log.i(TAG, "hora: arquivo gerado " + out.getName() + " (" + out.length()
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

    // ------------------------------------------------------------- reproducao

    private void play(final File f, final long slotMinuteIdx, final String label, final boolean timeOnly) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (released || !enabled) return;
                stopVoice();
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(slotMinuteIdx * 60000L + 500L);
                int hour = c.get(Calendar.HOUR_OF_DAY);
                Track vin = timeOnly ? resolveVinheta(hour) : null;
                lastSpoken = label;
                lastSpokenSlot = slotMinuteIdx;
                engine.setDucked(true);
                if (vin != null) {
                    Log.i(TAG, "hora: anunciando " + label + " - vinheta \"" + vin.title
                            + "\" + fala das horas (" + f.getName() + ")");
                    playPart(vin, f, slotMinuteIdx, label, false);
                } else {
                    Log.i(TAG, "hora: anunciando " + label + " (" + f.getName()
                            + ") por cima da musica (voz +" + (VOICE_BOOST_MB / 100)
                            + " dB, musica em " + Math.round(0.08f * 100) + "%)");
                    playPart(null, f, slotMinuteIdx, label, true);
                }
            }
        });
    }

    /**
     * Toca uma parte do aviso: a vinheta (isVoice=false) ou a fala das horas
     * (isVoice=true). Se ha vinheta, a fala entra em seguida automaticamente.
     */
    private void playPart(final Track vin, final File voiceFile, final long slotMinuteIdx,
                          final String label, final boolean isVoice) {
        if (released || !enabled) return;
        try {
            final MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(isVoice ? AudioAttributes.CONTENT_TYPE_SPEECH
                            : AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            if (isVoice) {
                mp.setDataSource(voiceFile.getAbsolutePath());
            } else if (vin.uri != null) {
                mp.setDataSource(ctx, Uri.parse(vin.uri));
            } else {
                mp.setDataSource(vin.absPath);
            }
            mp.prepare();
            mp.setVolume(0f, 0f);
            voice = mp;
            // Normalizador de volume: vinheta e voz TTS no mesmo loudness das musicas.
            float normGain = isVoice ? normalizer.gainForFile(voiceFile)
                    : (vin != null ? normalizer.gainForTrack(vin) : 1.0f);
            int boostMb = VolumeNormalizer.enhancerGainMb(normGain);
            if (boostMb <= 0 && isVoice && normGain >= 0.999f) {
                // medicao indisponivel: mantem o reforco antigo para a voz
                boostMb = VOICE_BOOST_MB;
            }
            final float peakVol = boostMb > 0 ? 1.0f
                    : Math.max(0.02f, Math.min(1.0f, normGain));
            if (boostMb > 0) {
                try {
                    enhancer = new LoudnessEnhancer(mp.getAudioSessionId());
                    enhancer.setTargetGain(boostMb);
                    enhancer.setEnabled(true);
                } catch (Throwable t) {
                    enhancer = null;
                    Log.w(TAG, "hora: LoudnessEnhancer indisponivel: " + t);
                }
            }
            final int dur = mp.getDuration();
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    if (voice != m) return;
                    if (!isVoice) {
                        cleanupPlayer();
                        playPart(vin, voiceFile, slotMinuteIdx, label, true);
                    } else {
                        voiceDone(slotMinuteIdx);
                    }
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer m, int what, int extra) {
                    Log.w(TAG, "hora: erro ao tocar " + (isVoice ? "aviso" : "vinheta")
                            + " (" + what + "," + extra + ")");
                    if (voice == m) {
                        if (!isVoice) {
                            cleanupPlayer();
                            playPart(vin, voiceFile, slotMinuteIdx, label, true);
                        } else {
                            voiceDone(slotMinuteIdx);
                        }
                    }
                    return true;
                }
            });
            mp.start();
            if (isVoice) {
                Log.i(TAG, "hora: fala das horas " + label + " (" + voiceFile.getName() + ", "
                        + dur + " ms) por cima da musica (normalizado: ganho "
                        + String.format(Locale.US, "%.2f", normGain) + " = "
                        + String.format(Locale.US, "%.1f", VolumeNormalizer.gainToDb(normGain))
                        + " dB; enhancer " + boostMb + " mB; musica em "
                        + Math.round(0.08f * 100) + "%)");
            } else {
                Log.i(TAG, "hora: vinheta \"" + vin.title + "\" (" + dur + " ms) normalizada: ganho "
                        + String.format(Locale.US, "%.2f", normGain) + " = "
                        + String.format(Locale.US, "%.1f", VolumeNormalizer.gainToDb(normGain))
                        + " dB; enhancer " + boostMb + " mB");
            }
            fadeVoice(mp, 0f, peakVol, FADE_IN_MS);
            final Runnable fadeOut = new Runnable() {
                @Override
                public void run() {
                    if (voice == mp) fadeVoice(mp, peakVol, 0f, FADE_OUT_MS);
                }
            };
            voiceFadeOut = fadeOut;
            handler.postDelayed(fadeOut, Math.max(0L, dur - FADE_OUT_MS));
        } catch (Exception e) {
            Log.w(TAG, "hora: falha ao tocar " + (isVoice ? voiceFile.getName() : vin.title), e);
            cleanupPlayer();
            if (!isVoice) {
                playPart(vin, voiceFile, slotMinuteIdx, label, true);
            } else {
                engine.setDucked(false);
                requestGenerate(nextSlotIndex(slotMinuteIdx), null);
            }
        }
    }

    private void fadeVoice(final MediaPlayer mp, final float from, final float to, final int ms) {
        final long t0 = SystemClock.elapsedRealtime();
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (voice != mp) return;
                float k = Math.min(1f, (SystemClock.elapsedRealtime() - t0) / (float) Math.max(1, ms));
                float v = from + (to - from) * k;
                try {
                    mp.setVolume(v, v);
                } catch (Exception ignored) {
                }
                if (k < 1f) handler.postDelayed(this, 40L);
            }
        });
    }

    private void releaseEnhancer() {
        if (enhancer != null) {
            try {
                enhancer.setEnabled(false);
            } catch (Exception ignored) {
            }
            try {
                enhancer.release();
            } catch (Exception ignored) {
            }
            enhancer = null;
        }
    }

    private void cleanupPlayer() {
        MediaPlayer mp = voice;
        voice = null;
        releaseEnhancer();
        if (voiceFadeOut != null) {
            handler.removeCallbacks(voiceFadeOut);
            voiceFadeOut = null;
        }
        if (mp != null) {
            try {
                mp.stop();
            } catch (Exception ignored) {
            }
            try {
                mp.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void voiceDone(long slotMinuteIdx) {
        cleanupPlayer();
        engine.setDucked(false);
        Log.i(TAG, "hora: aviso concluido; gerando o proximo (" + hhmmForSlot(nextSlotIndex(slotMinuteIdx)) + ")");
        requestGenerate(nextSlotIndex(slotMinuteIdx), null);
    }

    private void stopVoice() {
        cleanupPlayer();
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
            o.put("nextReady", fileFor(nh, nm, phraseLang(Locale.getDefault()), resolveVinheta(nh) != null).isFile());
            o.put("last", lastSpoken);
            o.put("ttsReady", ttsReady);
            o.put("ttsUnavailable", ttsUnavailable);
            o.put("zone", TimeZone.getDefault().getID());
            o.put("locale", Locale.getDefault().toLanguageTag());
            o.put("dir", dir.getAbsolutePath());
            Calendar now = Calendar.getInstance();
            JSONObject v = new JSONObject();
            v.put("dia", vinDia);
            v.put("tarde", vinTarde);
            v.put("noite", vinNoite);
            v.put("active", resolveVinheta(now.get(Calendar.HOUR_OF_DAY)) != null);
            v.put("period", periodFor(now.get(Calendar.HOUR_OF_DAY)));
            o.put("vinhetas", v);
            o.put("jingleFolder", jingleFolder());
            JSONArray lib = new JSONArray();
            String jf = jingleFolder();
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
