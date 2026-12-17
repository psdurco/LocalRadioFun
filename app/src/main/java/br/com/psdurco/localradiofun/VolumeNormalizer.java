package br.com.psdurco.localradiofun;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Normalizador de volume da LRF: mede o loudness (RMS) de cada audio (MP3, WAV,
 * vinhetas e a voz do aviso de hora) e devolve o ganho linear necessario para
 * todos ficarem no mesmo nivel de broadcast (TARGET_DB dBFS RMS).
 *
 * A medicao usa amostras do arquivo (3 janelas de 4 s em 25/50/75% da duracao)
 * via MediaExtractor/MediaCodec; WAV PCM16 e lido direto (sem codec). O
 * resultado fica em cache no SharedPreferences "lrf_norm" (chave id + tamanho).
 */
public final class VolumeNormalizer {
    private static final String TAG = "LRF-Norm";
    private static final String PREFS = "lrf_norm";
    /** Alvo de loudness (RMS dBFS) para todo audio reproduzido. */
    public static final float TARGET_DB = -16.0f;
    /** Limites de ganho: -22 dB (atenuacao) a +12 dB (reforco). */
    private static final float MIN_GAIN = 0.08f;
    private static final float MAX_GAIN = 4.0f;
    /** Trechos abaixo deste nivel (RMS) sao ignorados (silencios/pausas). */
    private static final float FLOOR_DB = -50.0f;
    private static final int WINDOW_SECONDS = 4;
    private static final double[] FRACTIONS = {0.25, 0.5, 0.75};

    private final Context ctx;
    private final SharedPreferences prefs;
    private final Map<String, Float> mem = new HashMap<>();

    public VolumeNormalizer(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Ganho linear (1.0 = sem mudanca) para normalizar a faixa da biblioteca. */
    public synchronized float gainForTrack(Track t) {
        if (t == null) return 1.0f;
        Float cachedMem = mem.get("t:" + t.id);
        if (cachedMem != null) return cachedMem;
        File f = t.absPath == null ? null : new File(t.absPath);
        long len = (f != null && f.isFile()) ? f.length() : 0L;
        String key = "t:" + t.id;
        Float cached = readCache(key, len);
        if (cached != null) {
            mem.put(key, cached);
            return cached;
        }
        float db;
        if (f != null && f.isFile() && isWav(f)) {
            db = measureWavFile(f);
        } else if (t.uri != null) {
            db = measureExtractor(Uri.parse(t.uri), null);
        } else if (f != null && f.isFile()) {
            db = measureExtractor(null, f.getAbsolutePath());
        } else {
            db = Float.NaN;
        }
        float gain = gainFromDb(db);
        if (!Float.isNaN(db)) writeCache(key, len, gain);
        mem.put(key, gain);
        Log.i(TAG, "faixa \"" + t.title + "\": rms=" + fmtDb(db) + " -> ganho "
                + fmtDb(gainToDb(gain)) + " dB (x" + String.format(Locale.US, "%.2f", gain) + ")");
        return gain;
    }

    /** Ganho linear para normalizar um arquivo qualquer (ex.: WAV da voz do TTS). */
    public synchronized float gainForFile(File f) {
        if (f == null || !f.isFile()) return 1.0f;
        long len = f.length();
        String key = "f:" + f.getAbsolutePath();
        Float cachedMem = mem.get(key + "@" + len);
        if (cachedMem != null) return cachedMem;
        Float cached = readCache(key, len);
        if (cached != null) {
            mem.put(key + "@" + len, cached);
            return cached;
        }
        float db = isWav(f) ? measureWavFile(f) : measureExtractor(null, f.getAbsolutePath());
        float gain = gainFromDb(db);
        if (!Float.isNaN(db)) writeCache(key, len, gain);
        mem.put(key + "@" + len, gain);
        Log.i(TAG, "arquivo \"" + f.getName() + "\": rms=" + fmtDb(db) + " -> ganho "
                + fmtDb(gainToDb(gain)) + " dB");
        return gain;
    }

    /** Converte loudness medida (dBFS RMS) em ganho linear dentro dos limites. */
    public static float gainFromDb(float db) {
        if (Float.isNaN(db) || Float.isInfinite(db)) return 1.0f;
        double g = Math.pow(10.0, (TARGET_DB - db) / 20.0);
        if (g < MIN_GAIN) g = MIN_GAIN;
        if (g > MAX_GAIN) g = MAX_GAIN;
        return (float) g;
    }

    /** Ganho do LoudnessEnhancer (em mB) para a parte do ganho acima de 1.0. */
    public static int enhancerGainMb(float gain) {
        if (gain <= 1.001f) return 0;
        int mb = (int) Math.round(20.0 * Math.log10(gain) * 100.0);
        if (mb < 0) mb = 0;
        if (mb > 1200) mb = 1200; // +12 dB
        return mb;
    }

    public static float gainToDb(float gain) {
        if (gain <= 0f) return -120f;
        return (float) (20.0 * Math.log10(gain));
    }

    private static String fmtDb(float v) {
        if (Float.isNaN(v)) return "n/d";
        return String.format(Locale.US, "%.1f", v);
    }

    // ------------------------------------------------------------- cache

    private Float readCache(String key, long len) {
        String s = prefs.getString(key, "");
        if (s == null || !s.startsWith(len + ":")) return null;
        try {
            float g = Float.parseFloat(s.substring(s.indexOf(':') + 1));
            return (g > 0f && g < 100f) ? g : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String key, long len, float gain) {
        prefs.edit().putString(key, len + ":" + gain).apply();
    }

    private static boolean isWav(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".wav")) return true;
        try {
            RandomAccessFile raf = new RandomAccessFile(f, "r");
            try {
                byte[] h = new byte[12];
                raf.readFully(h);
                return h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                        && h[8] == 'W' && h[9] == 'A' && h[10] == 'V' && h[11] == 'E';
            } finally {
                raf.close();
            }
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------- medicao

    private static final class Energy {
        double sumSq = 0;
        long count = 0;

        void add(ShortBuffer sb) {
            int c = 0;
            double sq = 0;
            while (sb.hasRemaining()) {
                double v = sb.get() / 32768.0;
                sq += v * v;
                c++;
                if (c >= 4096) {
                    flush(sq, c);
                    sq = 0;
                    c = 0;
                }
            }
            flush(sq, c);
        }

        void add(FloatBuffer fb) {
            int c = 0;
            double sq = 0;
            while (fb.hasRemaining()) {
                double v = fb.get();
                sq += v * v;
                c++;
                if (c >= 4096) {
                    flush(sq, c);
                    sq = 0;
                    c = 0;
                }
            }
            flush(sq, c);
        }

        void flush(double sq, int c) {
            if (c <= 0) return;
            double ms = sq / c;
            double db = 10.0 * Math.log10(ms + 1e-12);
            if (db > FLOOR_DB) {
                sumSq += sq;
                count += c;
            }
        }

        float db() {
            if (count <= 0 || sumSq <= 0) return Float.NaN;
            return (float) (10.0 * Math.log10(sumSq / count + 1e-12));
        }
    }

    private float measureExtractor(Uri uri, String path) {
        MediaExtractor ex = null;
        MediaCodec codec = null;
        try {
            ex = new MediaExtractor();
            if (uri != null) {
                ex.setDataSource(ctx, uri, null);
            } else {
                ex.setDataSource(path);
            }
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0 || fmt == null) return Float.NaN;
            ex.selectTrack(track);
            long durUs = -1;
            try {
                durUs = fmt.getLong(MediaFormat.KEY_DURATION);
            } catch (Exception ignored) {
            }
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(fmt, null, null, 0);
            codec.start();
            Energy acc = new Energy();
            for (int w = 0; w < FRACTIONS.length; w++) {
                if (w > 0) {
                    try {
                        codec.flush();
                    } catch (Exception ignored) {
                    }
                }
                long at = durUs > 0 ? (long) (durUs * FRACTIONS[w]) : 0L;
                if (at > 0) ex.seekTo(at, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                decodeWindow(codec, ex, acc, WINDOW_SECONDS * 1_000_000L);
            }
            float db = acc.db();
            Log.i(TAG, "medido " + (path != null ? new File(path).getName() : String.valueOf(uri))
                    + ": rms=" + fmtDb(db) + " amostras=" + acc.count);
            return db;
        } catch (Exception e) {
            Log.w(TAG, "falha ao medir loudness: " + e);
            return Float.NaN;
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignored) {
                }
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }
            if (ex != null) {
                try {
                    ex.release();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static void decodeWindow(MediaCodec codec, MediaExtractor ex, Energy acc, long maxUs) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean inputDone = false;
        boolean outputDone = false;
        boolean pcmFloat = false;
        long firstPts = -1;
        int idle = 0;
        long deadline = SystemClock.elapsedRealtime() + 3000L;
        while (!outputDone) {
            if (SystemClock.elapsedRealtime() > deadline) break;
            if (!inputDone) {
                int inIdx = codec.dequeueInputBuffer(10000);
                if (inIdx >= 0) {
                    ByteBuffer buf = codec.getInputBuffer(inIdx);
                    int size = ex.readSampleData(buf, 0);
                    if (size < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        long pts = ex.getSampleTime();
                        codec.queueInputBuffer(inIdx, 0, size, pts, 0);
                        ex.advance();
                    }
                }
            }
            int outIdx = codec.dequeueOutputBuffer(info, 10000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                try {
                    MediaFormat of = codec.getOutputFormat();
                    int enc = of.getInteger(MediaFormat.KEY_PCM_ENCODING, 2);
                    pcmFloat = (enc == 4); // AudioFormat.ENCODING_PCM_FLOAT
                } catch (Exception ignored) {
                }
            } else if (outIdx >= 0) {
                if (info.size > 0) {
                    ByteBuffer out = codec.getOutputBuffer(outIdx);
                    if (out != null) {
                        out.position(info.offset);
                        out.limit(info.offset + info.size);
                        out.order(ByteOrder.LITTLE_ENDIAN);
                        if (pcmFloat) acc.add(out.asFloatBuffer());
                        else acc.add(out.asShortBuffer());
                    }
                }
                if (firstPts < 0 && info.presentationTimeUs > 0) firstPts = info.presentationTimeUs;
                boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                codec.releaseOutputBuffer(outIdx, false);
                if (eos) {
                    outputDone = true;
                } else if (firstPts >= 0 && info.presentationTimeUs - firstPts >= maxUs) {
                    outputDone = true;
                }
                idle = 0;
            } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (inputDone) {
                    idle++;
                    if (idle > 40) outputDone = true;
                }
            }
        }
    }

    private static float measureWavFile(File f) {
        try {
            RandomAccessFile raf = new RandomAccessFile(f, "r");
            try {
                long fileLen = raf.length();
                byte[] hdr = new byte[12];
                raf.readFully(hdr);
                if (!(hdr[0] == 'R' && hdr[1] == 'I' && hdr[2] == 'F' && hdr[3] == 'F'
                        && hdr[8] == 'W' && hdr[9] == 'A' && hdr[10] == 'V' && hdr[11] == 'E')) {
                    return Float.NaN;
                }
                int channels = 1;
                int rate = 44100;
                long dataOff = -1;
                long dataLen = 0;
                while (raf.getFilePointer() + 8 <= fileLen) {
                    byte[] ch = new byte[8];
                    raf.readFully(ch);
                    String id = new String(ch, 0, 4, "US-ASCII");
                    long sz = readU32(ch, 4);
                    long pos = raf.getFilePointer();
                    if ("fmt ".equals(id)) {
                        byte[] fmt = new byte[(int) Math.min(sz, 40)];
                        raf.readFully(fmt);
                        int audioFormat = readU16(fmt, 0);
                        channels = Math.max(1, readU16(fmt, 2));
                        rate = (int) readU32(fmt, 4);
                        int bits = readU16(fmt, 14);
                        if (audioFormat != 1 || bits != 16) return Float.NaN;
                    } else if ("data".equals(id)) {
                        dataOff = pos;
                        dataLen = Math.min(sz, fileLen - pos);
                        break;
                    } else {
                        long skip = sz + (sz & 1L);
                        if (pos + skip > fileLen) break;
                        raf.seek(pos + skip);
                    }
                }
                if (dataOff < 0 || dataLen <= 0) return Float.NaN;
                raf.seek(dataOff);
                Energy acc = new Energy();
                byte[] buf = new byte[8192];
                long remaining = dataLen;
                double sq = 0;
                int c = 0;
                int block = Math.max(1, (rate * channels) / 10); // ~0.1 s
                while (remaining > 0) {
                    int r = raf.read(buf, 0, (int) Math.min(buf.length, remaining));
                    if (r <= 0) break;
                    remaining -= r;
                    for (int i = 0; i + 1 < r; i += 2) {
                        short s = (short) ((buf[i + 1] << 8) | (buf[i] & 0xFF));
                        double v = s / 32768.0;
                        sq += v * v;
                        c++;
                        if (c >= block) {
                            acc.flush(sq, c);
                            sq = 0;
                            c = 0;
                        }
                    }
                }
                acc.flush(sq, c);
                float db = acc.db();
                Log.i(TAG, "medido wav " + f.getName() + ": rms=" + fmtDb(db) + " amostras=" + acc.count);
                return db;
            } finally {
                raf.close();
            }
        } catch (Exception e) {
            Log.w(TAG, "falha ao medir wav " + f.getName() + ": " + e);
            return Float.NaN;
        }
    }

    private static int readU16(byte[] b, int o) {
        if (o + 1 >= b.length) return 0;
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }

    private static long readU32(byte[] b, int o) {
        if (o + 3 >= b.length) return 0;
        return (b[o] & 0xFFL) | ((b[o + 1] & 0xFFL) << 8) | ((b[o + 2] & 0xFFL) << 16)
                | ((b[o + 3] & 0xFFL) << 24);
    }
}
