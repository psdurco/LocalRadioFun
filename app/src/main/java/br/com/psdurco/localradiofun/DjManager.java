package br.com.psdurco.localradiofun;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Modo DJ: playlists com horario de INICIO (HH:MM, diario) que sao pontuais e
 * interrompem a programacao em execucao quando chega a hora; a playlist
 * termina quando suas faixas terminam. Import/export em texto puro; busca de
 * faixas na biblioteca.
 */
public final class DjManager {
    private static final String TAG = "LRF-DJ";
    private static final String FILE_NAME = "dj_playlists.json";
    private static final long TICK_MS = 15000L;
    private static final Pattern TIME_RE = Pattern.compile("(\\d{1,2})\\s*[:hH]\\s*(\\d{2})");

    public static final class Item {
        public String id = "";
        public String ref = "";
        public String title = "";
        public String folder = "";
    }

    public static final class Playlist {
        public String id = "";
        public String name = "";
        public String start = "";
        public String fired = "";
        public final List<Item> items = new ArrayList<>();
    }

    private final Context ctx;
    private final Library library;
    private final PlaybackEngine engine;
    private final File file;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Playlist> playlists = new ArrayList<>();
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            try {
                tick();
                scheduleNext();
            } catch (Exception e) {
                Log.w(TAG, "tick: " + e);
            }
            handler.postDelayed(this, TICK_MS);
        }
    };
    /** Dispara exatamente no horario de inicio da proxima playlist (pontualidade). */
    private final Runnable dueTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            try {
                tick();
            } catch (Exception e) {
                Log.w(TAG, "due: " + e);
            }
            scheduleNext();
        }
    };
    private long dueAt = 0L;
    private volatile boolean running;
    private volatile boolean enabled;

    public DjManager(Context ctx, Library library, PlaybackEngine engine) {
        this.ctx = ctx.getApplicationContext();
        this.library = library;
        this.engine = engine;
        this.file = new File(this.ctx.getFilesDir(), FILE_NAME);
        load();
    }

    public void setEnabled(boolean en) {
        enabled = en;
    }

    public void start() {
        running = true;
        handler.post(ticker);
        scheduleNext();
    }

    public void release() {
        running = false;
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(dueTask);
        persist();
    }

    // ------------------------------------------------------------ persistencia

    private synchronized void load() {
        playlists.clear();
        if (!file.isFile()) return;
        try {
            String txt = readFile(file);
            JSONObject root = new JSONObject(txt);
            JSONArray arr = root.optJSONArray("playlists");
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Playlist p = new Playlist();
                p.id = o.optString("id", "");
                p.name = o.optString("name", "");
                p.start = normalizeTime(o.optString("start", "00:00")) == null ? "00:00"
                        : normalizeTime(o.optString("start", "00:00"));
                p.fired = o.optString("fired", "");
                JSONArray its = o.optJSONArray("items");
                if (its != null) {
                    for (int k = 0; k < its.length(); k++) {
                        JSONObject io = its.optJSONObject(k);
                        if (io == null) continue;
                        Item it = new Item();
                        it.id = io.optString("id", "");
                        it.ref = io.optString("ref", "");
                        it.title = io.optString("title", "");
                        it.folder = io.optString("folder", "");
                        p.items.add(it);
                    }
                }
                if (!p.id.isEmpty()) playlists.add(p);
            }
        } catch (Exception e) {
            Log.w(TAG, "load: " + e);
        }
    }

    private synchronized void persist() {
        try {
            JSONObject root = new JSONObject();
            JSONArray arr = new JSONArray();
            for (Playlist p : playlists) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("start", p.start);
                o.put("fired", p.fired);
                JSONArray its = new JSONArray();
                for (Item it : p.items) {
                    JSONObject io = new JSONObject();
                    io.put("id", it.id);
                    io.put("ref", it.ref);
                    io.put("title", it.title);
                    io.put("folder", it.folder);
                    its.put(io);
                }
                o.put("items", its);
                arr.put(o);
            }
            root.put("playlists", arr);
            File tmp = new File(ctx.getFilesDir(), FILE_NAME + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            try {
                fos.write(root.toString().getBytes("UTF-8"));
                fos.flush();
            } finally {
                fos.close();
            }
            if (!tmp.renameTo(file)) {
                // rename falhou: copia direta
                FileOutputStream out = new FileOutputStream(file);
                try {
                    out.write(root.toString().getBytes("UTF-8"));
                } finally {
                    out.close();
                }
                tmp.delete();
            }
        } catch (Exception e) {
            Log.w(TAG, "persist: " + e);
        }
    }

    private static String readFile(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int r;
            while ((r = in.read(tmp)) != -1) buf.write(tmp, 0, r);
            return new String(buf.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

    // ------------------------------------------------------------------- API

    public synchronized JSONObject listJson() {
        JSONObject out = new JSONObject();
        try {
            JSONArray arr = new JSONArray();
            for (Playlist p : playlists) arr.put(playlistJson(p));
            out.put("playlists", arr);
        } catch (JSONException ignored) {
        }
        return out;
    }

    public synchronized JSONObject save(String body) {
        JSONObject res = new JSONObject();
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            String id = req.optString("id", "").trim();
            Playlist p = null;
            if (!id.isEmpty()) {
                for (Playlist x : playlists) {
                    if (x.id.equals(id)) {
                        p = x;
                        break;
                    }
                }
            }
            boolean isNew = (p == null);
            if (isNew) {
                p = new Playlist();
                p.id = newId();
            }
            String name = cleanName(req.optString("name", ""));
            if (name.isEmpty()) {
                res.put("ok", false);
                res.put("error", "name_required");
                return res;
            }
            String st = normalizeTime(req.optString("start", ""));
            if (st == null) {
                res.put("ok", false);
                res.put("error", "bad_time");
                return res;
            }
            boolean scheduleChanged = !st.equals(p.start);
            p.name = name;
            p.start = st;
            if (scheduleChanged) p.fired = "";
            p.items.clear();
            HashSet<String> seenIds = new HashSet<String>();
            JSONArray its = req.optJSONArray("items");
            if (its != null) {
                for (int k = 0; k < its.length(); k++) {
                    JSONObject io = its.optJSONObject(k);
                    if (io == null) continue;
                    String iid = io.optString("id", "");
                    String iref = io.optString("ref", "");
                    Item item = resolveItem(iid, iref);
                    if (item == null) continue;
                    if (item.id != null && !item.id.isEmpty() && !seenIds.add(item.id)) continue;
                    p.items.add(item);
                }
            }
            if (isNew) playlists.add(p);
            int enq = maybeFireNow(p);
            persist();
            scheduleNext();
            res.put("ok", true);
            res.put("playlist", playlistJson(p));
            res.put("enqueued", enq);
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", "bad_request");
            } catch (JSONException ignored) {
            }
            Log.w(TAG, "save: " + e);
        }
        return res;
    }

    public synchronized JSONObject delete(String body) {
        JSONObject res = new JSONObject();
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            String id = req.optString("id", "").trim();
            boolean removed = false;
            for (int i = playlists.size() - 1; i >= 0; i--) {
                if (playlists.get(i).id.equals(id)) {
                    playlists.remove(i);
                    removed = true;
                }
            }
            persist();
            scheduleNext();
            res.put("ok", removed);
            if (!removed) res.put("error", "not_found");
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", "bad_request");
            } catch (JSONException ignored) {
            }
        }
        return res;
    }

    public synchronized JSONObject enqueueNow(String body) {
        JSONObject res = new JSONObject();
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            String id = req.optString("id", "").trim();
            Playlist p = findById(id);
            if (p == null) {
                res.put("ok", false);
                res.put("error", "not_found");
                return res;
            }
            int added = enqueuePlaylist(p);
            if (added > 0 && startNow(p)) p.fired = startKey(p);
            persist();
            scheduleNext();
            res.put("ok", true);
            res.put("added", added);
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", "bad_request");
            } catch (JSONException ignored) {
            }
        }
        return res;
    }

    /**
     * Importa playlist de texto puro:
     *   nome: Nome da playlist
     *   inicio: 18:00
     *   <um arquivo/faixa por linha, ex.: Artista - Musica.mp3>
     * Resolve as faixas na biblioteca e, se o horario de inicio for agora
     * (mesmo minuto), dispara a playlist.
     */
    public synchronized JSONObject importText(String body) {
        JSONObject res = new JSONObject();
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            String text = req.optString("text", "");
            String name = "Playlist importada";
            String st = "00:00";
            List<String> refs = new ArrayList<>();
            for (String raw : text.split("\\r?\\n")) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String low = line.toLowerCase(Locale.ROOT);
                String rest = afterColon(line);
                if (rest != null && (low.startsWith("nome:") || low.startsWith("name:"))) {
                    name = cleanName(rest);
                } else if (rest != null && (low.startsWith("inicio:") || low.startsWith("start:"))) {
                    String t = normalizeTime(rest);
                    if (t != null) st = t;
                } else if (rest != null && (low.startsWith("fim:") || low.startsWith("end:"))) {
                    // compatibilidade com arquivos antigos: o fim agora e o fim das faixas
                    continue;
                } else if (low.equals("faixas:") || low.equals("tracks:") || low.equals("faixas")) {
                    continue;
                } else {
                    line = line.replaceFirst("^\\s*\\d+\\s*[\\.\\)\\-]\\s*", "");
                    line = line.replaceFirst("^\\s*[-*•]\\s*", "").trim();
                    if (!line.isEmpty()) refs.add(line);
                }
            }
            if (name.isEmpty()) name = "Playlist importada";
            Playlist p = new Playlist();
            p.id = newId();
            p.name = name;
            p.start = st;
            JSONArray missing = new JSONArray();
            HashSet<String> seenIds = new HashSet<String>();
            for (String ref : refs) {
                Item item = resolveItem("", ref);
                if (item != null && item.id != null && !item.id.isEmpty()) {
                    if (!seenIds.add(item.id)) continue;
                    p.items.add(item);
                } else {
                    Item miss = new Item();
                    miss.ref = ref;
                    miss.title = stripExt(baseName(ref));
                    p.items.add(miss);
                    missing.put(ref);
                }
            }
            playlists.add(p);
            int enq = maybeFireNow(p);
            persist();
            scheduleNext();
            int found = p.items.size() - missing.length();
            res.put("ok", true);
            res.put("playlist", playlistJson(p));
            res.put("found", found);
            res.put("missing", missing);
            res.put("enqueued", enq);
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", "bad_request");
            } catch (JSONException ignored) {
            }
            Log.w(TAG, "import: " + e);
        }
        return res;
    }

    public synchronized JSONObject exportText(String body) {
        JSONObject res = new JSONObject();
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            String id = req.optString("id", "").trim();
            Playlist p = findById(id);
            if (p == null) {
                res.put("ok", false);
                res.put("error", "not_found");
                return res;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("# LRF — Local Radio Fun — DJ playlist\n");
            sb.append("nome: ").append(p.name).append('\n');
            sb.append("inicio: ").append(p.start).append('\n');
            sb.append("# faixas (arquivo: Artista - Musica.mp3)\n");
            for (Item it : p.items) {
                if (it.id != null && !it.id.isEmpty()) {
                    String title = it.title.isEmpty() ? stripExt(baseName(it.id)) : it.title;
                    sb.append(title).append(".mp3\n");
                } else if (it.ref != null && !it.ref.isEmpty()) {
                    sb.append(it.ref).append('\n');
                }
            }
            String safe = p.name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
            if (safe.isEmpty()) safe = "playlist";
            res.put("ok", true);
            res.put("filename", safe + ".txt");
            res.put("text", sb.toString());
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", "bad_request");
            } catch (JSONException ignored) {
            }
        }
        return res;
    }

    // ------------------------------------------------------------- agendamento

    /**
     * Dispara as playlists cujo horario de inicio e o minuto atual. Chamado pelo
     * ticker (15 s) e pelo agendador exato (dueTask, no segundo 0 do minuto).
     * A playlist e pontual: ao disparar, interrompe o que estiver tocando
     * (inclusive outra playlist agendada) e suas faixas assumem a fila; ela
     * termina quando a ultima faixa termina.
     */
    public synchronized void tick() {
        if (!enabled) return;
        boolean changed = false;
        for (Playlist p : playlists) {
            if (p.items.isEmpty()) continue;
            if (!startNow(p)) continue;
            String key = startKey(p);
            if (key.equals(p.fired)) continue;
            if (isPlaylistActive(p)) {
                // Playlist retomada do snapshot (pos-reboot/restart): evita duplicar itens.
                p.fired = key;
                changed = true;
                Log.i(TAG, "DJ: playlist \"" + p.name + "\" ja esta tocando/na fila; marcada [" + key + "]");
                continue;
            }
            int added = firePlaylist(p);
            if (added > 0) {
                p.fired = key;
                changed = true;
                Log.i(TAG, "DJ: playlist \"" + p.name + "\" disparou pontualmente as " + p.start
                        + " (" + added + " faixa(s)) [" + key + "]");
            }
        }
        if (changed) {
            persist();
            scheduleNext();
        }
    }

    private int maybeFireNow(Playlist p) {
        if (!startNow(p)) return 0;
        String key = startKey(p);
        if (key.equals(p.fired)) return 0;
        if (isPlaylistActive(p)) {
            p.fired = key;
            return 0;
        }
        int added = firePlaylist(p);
        if (added > 0) {
            p.fired = key;
            Log.i(TAG, "DJ: playlist \"" + p.name + "\" disparou agora (" + added
                    + " faixa(s)) [" + key + "]");
        }
        return added;
    }

    /** Toca a playlist agora: interrompe a programacao atual e enfileira as faixas. */
    private int firePlaylist(Playlist p) {
        String dj = cleanDj(p.name);
        List<Track> tracks = new ArrayList<>();
        for (Item it : p.items) {
            if (it.id == null || it.id.isEmpty()) continue;
            Track t = library.resolve(it.id);
            if (t != null) tracks.add(t);
        }
        if (tracks.isEmpty()) return 0;
        return engine.playScheduledNow(dj, tracks);
    }

    private boolean isPlaylistActive(Playlist p) {
        String dj = cleanDj(p.name);
        if (dj == null || dj.isEmpty()) return false;
        if (dj.equals(engine.currentDj())) return true;
        List<PlaybackEngine.Entry> snap = engine.queueSnapshot();
        for (PlaybackEngine.Entry e : snap) {
            if (e.plan && e.dj != null && dj.equals(e.dj)) return true;
        }
        return false;
    }

    private int enqueuePlaylist(Playlist p) {
        String dj = cleanDj(p.name);
        int added = 0;
        for (Item it : p.items) {
            if (it.id == null || it.id.isEmpty()) continue;
            Track t = library.resolve(it.id);
            if (t == null) continue;
            engine.addToQueue(t, dj);
            added++;
        }
        return added;
    }

    /** Agenda um disparo exato no proximo horario de inicio (pontualidade). */
    private void scheduleNext() {
        if (!running) return;
        handler.removeCallbacks(dueTask);
        long now = System.currentTimeMillis();
        long best = Long.MAX_VALUE;
        Playlist bestPl = null;
        for (Playlist p : playlists) {
            if (p.items.isEmpty()) continue;
            long t = nextStartMillis(p.start, now);
            if (t > 0 && t < best) {
                best = t;
                bestPl = p;
            }
        }
        if (best == Long.MAX_VALUE) return;
        long delay = Math.max(0L, best - now);
        handler.postDelayed(dueTask, delay);
        Log.i(TAG, "DJ: proxima playlist \"" + (bestPl == null ? "?" : bestPl.name)
                + "\" as " + (bestPl == null ? "?" : bestPl.start) + " em " + delay + " ms");
    }

    private static long nextStartMillis(String hhmm, long now) {
        int mins = parseMinutes(hhmm);
        if (mins < 0) return -1L;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, mins / 60);
        c.set(Calendar.MINUTE, mins % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    private static boolean startNow(Playlist p) {
        int st = parseMinutes(p.start);
        return st >= 0 && nowMinutes() == st;
    }

    private static int nowMinutes() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    private static String startKey(Playlist p) {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%04d%02d%02d", c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)) + "-" + p.start;
    }

    private static int parseMinutes(String hhmm) {
        String t = normalizeTime(hhmm);
        if (t == null) return -1;
        return Integer.parseInt(t.substring(0, 2)) * 60 + Integer.parseInt(t.substring(3, 5));
    }

    static String normalizeTime(String raw) {
        if (raw == null) return null;
        Matcher m = TIME_RE.matcher(raw.trim());
        if (!m.find()) return null;
        try {
            int h = Integer.parseInt(m.group(1));
            int mi = Integer.parseInt(m.group(2));
            if (h < 0 || h > 23 || mi < 0 || mi > 59) return null;
            return String.format(Locale.US, "%02d:%02d", h, mi);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------- itens

    private Item resolveItem(String id, String ref) {
        if (id != null && !id.isEmpty()) {
            Track t = library.resolve(id);
            if (t != null) {
                Item it = new Item();
                it.id = t.id;
                it.title = t.title;
                it.folder = t.folder;
                return it;
            }
        }
        if (ref != null && !ref.trim().isEmpty()) {
            Track t = findTrack(ref.trim());
            if (t != null) {
                Item it = new Item();
                it.id = t.id;
                it.ref = ref.trim();
                it.title = t.title;
                it.folder = t.folder;
                return it;
            }
            Item miss = new Item();
            miss.ref = ref.trim();
            miss.title = stripExt(baseName(ref.trim()));
            return miss;
        }
        return null;
    }

    private Track findTrack(String ref) {
        if (ref == null) return null;
        String r = ref.trim();
        if (r.isEmpty()) return null;
        if (r.contains("/")) {
            Track t = library.resolve(r);
            if (t != null) return t;
        }
        String nr = norm(r);
        if (nr.endsWith(".mp3")) nr = nr.substring(0, nr.length() - 4);
        String base = baseName(nr);
        Track partial = null;
        for (Track t : library.getTracks()) {
            String nt = norm(t.title);
            String nf = norm(t.folder);
            if (nt.equals(nr) || nt.equals(base)) return t;
            if ((nf + "/" + nt).equals(nr)) return t;
            if (partial == null && (nt.contains(nr) || nt.contains(base))) partial = t;
        }
        return partial;
    }

    private static String baseName(String s) {
        int i = s.lastIndexOf('/');
        return i < 0 ? s : s.substring(i + 1);
    }

    private static String stripExt(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).endsWith(".mp3") ? s.substring(0, s.length() - 4) : s;
    }

    private static String afterColon(String line) {
        int i = line.indexOf(':');
        if (i < 0) return null;
        return line.substring(i + 1).trim();
    }

    private static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }

    private static String cleanName(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("[\\p{Cntrl}]", "").trim();
        s = s.replaceAll("\\s+", " ");
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s;
    }

    private static String cleanDj(String raw) {
        String s = cleanName(raw);
        if (s.length() > 24) s = s.substring(0, 24).trim();
        return s.isEmpty() ? "DJ" : s;
    }

    private static String newId() {
        return "p" + System.currentTimeMillis() + Integer.toHexString(
                (int) (Math.random() * 0xFFFF));
    }

    private Playlist findById(String id) {
        if (id == null) return null;
        for (Playlist p : playlists) {
            if (p.id.equals(id)) return p;
        }
        return null;
    }

    private JSONObject playlistJson(Playlist p) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", p.id);
        o.put("name", p.name);
        o.put("start", p.start);
        JSONArray arr = new JSONArray();
        int resolved = 0;
        for (Item it : p.items) {
            JSONObject io = new JSONObject();
            boolean found = it.id != null && !it.id.isEmpty() && library.resolve(it.id) != null;
            if (found) resolved++;
            io.put("id", it.id == null ? "" : it.id);
            io.put("ref", it.ref == null ? "" : it.ref);
            io.put("title", it.title == null ? "" : it.title);
            io.put("folder", it.folder == null ? "" : it.folder);
            io.put("found", found);
            arr.put(io);
        }
        o.put("items", arr);
        o.put("count", p.items.size());
        o.put("resolved", resolved);
        return o;
    }
}
