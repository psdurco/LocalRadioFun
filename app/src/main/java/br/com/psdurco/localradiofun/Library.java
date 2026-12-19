package br.com.psdurco.localradiofun;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Indice da biblioteca de MP3: armazenamento interno, cartao SD e SSD/USB.
 *
 * Duas fontes:
 *  - "allfiles": permissao MANAGE_EXTERNAL_STORAGE (Android 11+) -> varredura
 *    direta do sistema de arquivos em todas as raizes (inclui SD/USB).
 *  - "mediastore": apenas READ_EXTERNAL_STORAGE / READ_MEDIA_AUDIO -> consulta
 *    o MediaStore (funciona em scoped storage e em Android TV, onde nao existe
 *    a tela de "acesso a todos os arquivos").
 *
 * As duas fontes alimentam as mesmas estruturas (tracks + contagem por pasta),
 * entao a navegacao e a busca sao iguais.
 */
public final class Library {
    private static final String TAG = "LRF-Library";
    private static final int MAX_DEPTH = 12;

    public static final class Root {
        public final String id;
        public final String label;
        public final File dir;

        Root(String id, String label, File dir) {
            this.id = id;
            this.label = label;
            this.dir = dir;
        }
    }

    private final Context ctx;
    private volatile List<Root> roots = Collections.emptyList();
    private volatile List<Track> tracks = Collections.emptyList();
    private volatile Map<String, Integer> folderCounts = Collections.emptyMap();
    /**
     * v0.10.0: pastas que contem arquivos .wav (ex.: pasta de horas HH_MM.wav).
     * O .wav nao entra na biblioteca nem no sorteio, mas a pasta precisa
     * aparecer no navegador para poder ser escolhida como pasta de horas.
     */
    private volatile Map<String, Integer> wavCounts = Collections.emptyMap();
    private volatile Map<String, Track> trackIndex = Collections.emptyMap();
    private volatile long lastScan = 0L;
    private volatile String mode = "none";
    private volatile boolean lastScanFailed = false;
    private final AtomicBoolean scanning = new AtomicBoolean(false);

    public Library(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public List<Track> getTracks() {
        return tracks;
    }

    public boolean isScanning() {
        return scanning.get();
    }

    public long lastScan() {
        return lastScan;
    }

    public String mode() {
        return mode;
    }

    /** true se o ultimo scan falhou (ex.: volume ainda nao montado logo apos o boot). */
    public boolean lastScanFailed() {
        return lastScanFailed;
    }

    public int size() {
        return tracks.size();
    }

    /** Reindexa os .mp3 pela melhor fonte disponivel (ignorado se ja houver scan rodando). */
    public void scan() {
        if (!scanning.compareAndSet(false, true)) return;
        long t0 = System.currentTimeMillis();
        lastScanFailed = false;
        try {
            List<Root> rs = discoverRoots();
            List<Track> all = new ArrayList<>();
            Map<String, Integer> wavs = new HashMap<>();
            String usedMode;
            if (hasAllFilesAccess()) {
                for (Root r : rs) walk(r.dir, r, "", all, wavs, 0);
                usedMode = "allfiles";
            } else {
                mediaStoreScan(rs, all, wavs);
                usedMode = "mediastore";
            }
            Collections.sort(all, new Comparator<Track>() {
                @Override
                public int compare(Track a, Track b) {
                    return a.id.compareToIgnoreCase(b.id);
                }
            });
            Map<String, Integer> counts = new HashMap<>();
            Map<String, Track> index = new HashMap<>();
            for (Track t : all) {
                bumpCounts(counts, t.rootId, t.folder);
                index.put(t.id, t);
            }
            roots = Collections.unmodifiableList(rs);
            tracks = Collections.unmodifiableList(all);
            folderCounts = counts;
            wavCounts = wavs;
            trackIndex = index;
            mode = usedMode;
            lastScan = System.currentTimeMillis();
            Log.i(TAG, "scan(" + usedMode + "): " + rs.size() + " raiz(es), "
                    + all.size() + " mp3 em " + (lastScan - t0) + " ms");
        } catch (Exception e) {
            lastScanFailed = true;
            Log.w(TAG, "falha no scan", e);
        } finally {
            scanning.set(false);
        }
    }

    private boolean hasAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return true; // API < 30: varredura direta com READ_EXTERNAL_STORAGE
    }

    // ------------------------------------------------------------------ fontes

    private void walk(File dir, Root root, String rel, List<Track> all,
                      Map<String, Integer> wavs, int depth) {
        if (depth > MAX_DEPTH) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            String name = f.getName();
            if (name.startsWith(".")) continue;
            String low = name.toLowerCase(Locale.ROOT);
            if (f.isDirectory()) {
                if (isJunkDir(name)) continue;
                walk(f, root, rel.isEmpty() ? name : rel + "/" + name, all, wavs, depth + 1);
            } else if (low.endsWith(".mp3")) {
                all.add(new Track(root.id, root.label, root.dir,
                        rel.isEmpty() ? name : rel + "/" + name));
            } else if (low.endsWith(".wav")) {
                bumpCounts(wavs, root.id, rel);
            }
        }
    }

    /** Consulta o MediaStore de audio (todos os volumes externos: interno, SD, USB). */
    private void mediaStoreScan(List<Root> rs, List<Track> all, Map<String, Integer> wavs) {
        ContentResolver cr = ctx.getContentResolver();
        String[] proj = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.DISPLAY_NAME,
        };
        Cursor c = null;
        try {
            c = cr.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, null, null, null);
            if (c == null) {
                Log.w(TAG, "MediaStore: cursor nulo");
                return;
            }
            Log.i(TAG, "MediaStore: " + c.getCount() + " linhas de audio");
            int colId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
            int colData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA);
            int colName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME);
            int logged = 0;
            while (c.moveToNext()) {
                String data = c.getString(colData);
                String name = c.getString(colName);
                if (name == null) name = data;
                if (data == null || name == null) continue;
                if (logged < 3) {
                    Log.i(TAG, "MediaStore linha: data=" + data + " name=" + name);
                    logged++;
                }
                String lowName = name.toLowerCase(Locale.ROOT);
                boolean isWav = lowName.endsWith(".wav");
                if (!lowName.endsWith(".mp3") && !isWav) continue;
                Root root = rootForPath(rs, data);
                if (root == null) {
                    root = adhocRoot(rs, data);
                    if (root == null) continue;
                }
                String rootPath = canon(root.dir);
                if (!data.startsWith(rootPath + "/")) continue;
                String rel = data.substring(rootPath.length() + 1);
                if (isWav) {
                    int sl = rel.lastIndexOf('/');
                    bumpCounts(wavs, root.id, sl < 0 ? "" : rel.substring(0, sl));
                    continue;
                }
                String uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        String.valueOf(c.getLong(colId))).toString();
                all.add(new Track(root.id, root.label, root.dir, rel, uri));
            }
        } catch (Exception e) {
            Log.w(TAG, "MediaStore: " + e);
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private Root rootForPath(List<Root> rs, String path) {
        Root best = null;
        int bestLen = -1;
        for (Root r : rs) {
            String rp = canon(r.dir);
            if (path.startsWith(rp + "/") && rp.length() > bestLen) {
                best = r;
                bestLen = rp.length();
            }
        }
        return best;
    }

    /** Volume visto pelo MediaStore mas nao listado antes (ex.: SD/USB montado depois). */
    private Root adhocRoot(List<Root> rs, String path) {
        // /storage/<volume>/... ou /mnt/...: usa o primeiro e segundo segmentos
        String[] seg = path.split("/");
        if (seg.length < 4) return null;
        String base = "/" + seg[1] + "/" + seg[2];
        String key = canon(new File(base));
        int n = rs.size() + 1;
        Root r = new Root("ext" + n, labelFor(seg[2]), new File(base));
        rs.add(r);
        Log.i(TAG, "raiz ad-hoc: " + key + " -> " + r.id);
        return r;
    }

    private static void bumpCounts(Map<String, Integer> counts, String rootId, String folderRel) {
        String key = rootId;
        Integer v = counts.get(key);
        counts.put(key, v == null ? 1 : v + 1);
        if (folderRel.isEmpty()) return;
        for (String seg : folderRel.split("/")) {
            key = key + "/" + seg;
            v = counts.get(key);
            counts.put(key, v == null ? 1 : v + 1);
        }
    }

    private List<Root> discoverRoots() {
        LinkedHashMap<String, Root> map = new LinkedHashMap<>();
        File ext = Environment.getExternalStorageDirectory();
        if (ext != null && ext.isDirectory()) {
            map.put(canon(ext), new Root("internal", ctx.getString(R.string.root_internal), ext));
        }
        List<File> candidates = new ArrayList<>();
        // Volumes externos que o sistema entregou ao app (cartao SD / SSD USB).
        File[] dirs = ctx.getExternalFilesDirs(null);
        if (dirs != null) {
            for (File d : dirs) {
                if (d == null) continue;
                String p = d.getAbsolutePath();
                int idx = p.indexOf("/Android/data/");
                if (idx > 0) p = p.substring(0, idx);
                candidates.add(new File(p));
            }
        }
        // Volumes montados em /storage (ex.: XXXX-XXXX, usbdrive).
        File[] kids = new File("/storage").listFiles();
        if (kids != null) {
            for (File k : kids) {
                String name = k.getName();
                if (name.equals("emulated") || name.equals("self") || name.equals("sdcard0")) continue;
                candidates.add(k);
            }
        }
        Collections.sort(candidates, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getAbsolutePath().compareTo(b.getAbsolutePath());
            }
        });
        int n = 1;
        for (File c : candidates) {
            String key = canon(c);
            if (map.containsKey(key) || !c.isDirectory() || !c.canRead()) continue;
            map.put(key, new Root("ext" + n, labelFor(c.getName()), c));
            n++;
        }
        return new ArrayList<>(map.values());
    }

    private String labelFor(String volumeName) {
        if (volumeName.matches("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) {
            return ctx.getString(R.string.root_sd_usb, volumeName);
        }
        String low = volumeName.toLowerCase(Locale.ROOT);
        if (low.contains("usb") || low.contains("ssd")) {
            return ctx.getString(R.string.root_usb, volumeName);
        }
        return ctx.getString(R.string.root_volume, volumeName);
    }

    private static String canon(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    private static boolean isJunkDir(String name) {
        return name.equals("Android") || name.equals("LOST.DIR")
                || name.equalsIgnoreCase("System Volume Information")
                || name.equalsIgnoreCase("$RECYCLE.BIN");
    }

    private Root rootById(String id) {
        for (Root r : roots) {
            if (r.id.equals(id)) return r;
        }
        return null;
    }

    // ----------------------------------------------------------------- API JSON

    public JSONObject rootsJson() throws JSONException {
        JSONArray arr = new JSONArray();
        for (Root r : roots) {
            arr.put(rootJson(r));
        }
        return new JSONObject().put("roots", arr);
    }

    private JSONObject rootJson(Root r) throws JSONException {
        JSONObject f = new JSONObject();
        f.put("id", r.id);
        f.put("path", r.id);
        f.put("name", r.label);
        f.put("root", true);
        Integer c = folderCounts.get(r.id);
        f.put("count", c == null ? 0 : c);
        return f;
    }

    /** Navega a arvore indexada: "" lista as raizes; "internal/Eletronica" lista a pasta. */
    public JSONObject browseJson(String path) throws JSONException {
        if (path == null) path = "";
        path = path.trim();
        while (path.startsWith("/")) path = path.substring(1);
        while (path.endsWith("/") && path.length() > 0) path = path.substring(0, path.length() - 1);

        JSONObject out = new JSONObject();
        JSONArray folders = new JSONArray();
        JSONArray files = new JSONArray();
        if (path.isEmpty()) {
            for (Root r : roots) folders.put(rootJson(r));
            out.put("path", "");
            out.put("parent", JSONObject.NULL);
            out.put("folders", folders);
            out.put("tracks", files);
            return out;
        }

        int slash = path.indexOf('/');
        String rootId = slash < 0 ? path : path.substring(0, slash);
        String rel = slash < 0 ? "" : path.substring(slash + 1);
        if (rootById(rootId) == null) throw new IllegalArgumentException("raiz desconhecida");

        // subpastas diretas: chaves de folderCounts/wavCounts imediatamente abaixo deste caminho
        String prefix = rootId + (rel.isEmpty() ? "" : "/" + rel);
        Map<String, String> kids = new LinkedHashMap<>();
        for (String key : folderCounts.keySet()) {
            if (key.equals(prefix) || !key.startsWith(prefix + "/")) continue;
            String rest = key.substring(prefix.length() + 1);
            if (rest.indexOf('/') >= 0) continue;
            kids.put(key, rest);
        }
        for (String key : wavCounts.keySet()) {
            if (key.equals(prefix) || !key.startsWith(prefix + "/") || kids.containsKey(key)) continue;
            String rest = key.substring(prefix.length() + 1);
            if (rest.indexOf('/') >= 0) continue;
            kids.put(key, rest);
        }
        List<String[]> children = new ArrayList<>();
        for (Map.Entry<String, String> e : kids.entrySet()) {
            String key = e.getKey();
            Integer cnt = folderCounts.get(key);
            Integer wv = wavCounts.get(key);
            children.add(new String[]{e.getValue(), key,
                    String.valueOf(cnt == null ? 0 : cnt),
                    String.valueOf(wv == null ? 0 : wv)});
        }
        Collections.sort(children, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return a[0].compareToIgnoreCase(b[0]);
            }
        });
        for (String[] ch : children) {
            JSONObject f = new JSONObject();
            f.put("id", ch[1]);
            f.put("path", ch[1]);
            f.put("name", ch[0]);
            f.put("root", false);
            f.put("count", Integer.parseInt(ch[2]));
            f.put("wav", Integer.parseInt(ch[3]));
            folders.put(f);
        }

        for (Track t : tracks) {
            if (t.rootId.equals(rootId) && t.folder.equals(rel)) files.put(trackJson(t));
        }

        int lastSlash = path.lastIndexOf('/');
        out.put("path", path);
        out.put("parent", lastSlash < 0 ? "" : path.substring(0, lastSlash));
        out.put("folders", folders);
        out.put("tracks", files);
        return out;
    }

    public JSONObject searchJson(String q) throws JSONException {
        return searchJson(q, false);
    }

    /**
     * Normaliza um caminho de pasta digitado pelo usuario (ex.: "Vinhetas",
     * "internal/Vinhetas", "/Musicas/vinhetas/") para o id de pasta da
     * biblioteca ("internal/Vinhetas"), sem diferenciar maiusculas. Devolve ""
     * para entrada vazia e null se a pasta nao existir na biblioteca.
     */
    public String normalizeFolder(String raw) {
        if (raw == null) return null;
        String s = raw.trim().replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) return "";
        String low = s.toLowerCase(Locale.ROOT);
        String exact = null;
        String suffix = null;
        String bare = null;
        Set<String> keys = new HashSet<>(folderCounts.keySet());
        keys.addAll(wavCounts.keySet());
        for (String key : keys) {
            String lk = key.toLowerCase(Locale.ROOT);
            if (lk.equals(low)) {
                if (exact == null || key.startsWith("internal")) exact = key;
            }
            if (lk.endsWith("/" + low)) {
                if (low.indexOf('/') >= 0) {
                    if (suffix == null || key.startsWith("internal")) suffix = key;
                } else {
                    if (bare == null || (key.startsWith("internal") && !bare.startsWith("internal"))) {
                        bare = key;
                    }
                }
            }
        }
        if (exact != null) return exact;
        if (low.indexOf('/') >= 0) return suffix;
        return bare;
    }

    /** Faixas abaixo de uma pasta (inclusive subpastas), em ordem de titulo. */
    public List<Track> tracksIn(String folderId) {
        List<Track> list = new ArrayList<>();
        if (folderId != null && !folderId.isEmpty()) {
            String prefix = folderId + "/";
            for (Track t : tracks) {
                if (t.rootId.equals(folderId) || t.id.startsWith(prefix)) list.add(t);
            }
            Collections.sort(list, new Comparator<Track>() {
                @Override
                public int compare(Track a, Track b) {
                    return a.title.compareToIgnoreCase(b.title);
                }
            });
        }
        return list;
    }

    public JSONObject jinglesJson(String folderId) throws JSONException {
        JSONArray arr = new JSONArray();
        if (folderId != null && !folderId.isEmpty()) {
            for (Track t : tracksIn(folderId)) arr.put(trackJson(t));
        }
        return new JSONObject().put("folder", folderId == null ? "" : folderId)
                .put("tracks", arr);
    }

    /**
     * Diretorio fisico de uma pasta da biblioteca (ex.: "internal/Vinhetas" ->
     * /storage/emulated/0/Vinhetas). Devolve null se a raiz/pasta nao existir.
     */
    public File folderDir(String folderId) {
        if (folderId == null || folderId.isEmpty()) return null;
        int slash = folderId.indexOf('/');
        String rootId = slash < 0 ? folderId : folderId.substring(0, slash);
        String rel = slash < 0 ? "" : folderId.substring(slash + 1);
        Root r = rootById(rootId);
        if (r == null) return null;
        File d = rel.isEmpty() ? r.dir : new File(r.dir, rel);
        return d.isDirectory() ? d : null;
    }

    /**
     * Busca faixas/pastas. Com musicOnly=true a busca fica restrita a pasta
     * Musicas/Music (quando ela existe na biblioteca; ex.: /sdcard/Musicas).
     */
    public JSONObject searchJson(String q, boolean musicOnly) throws JSONException {
        JSONObject out = new JSONObject();
        if (q == null) q = "";
        String nq = norm(q);
        JSONArray folders = new JSONArray();
        JSONArray files = new JSONArray();
        boolean restrict = musicOnly && hasMusicFolder();
        if (!nq.isEmpty()) {
            List<String> fkeys = new ArrayList<>();
            for (String key : folderCounts.keySet()) {
                int slash = key.indexOf('/');
                if (slash < 0) continue;
                String relPart = key.substring(slash + 1);
                if (restrict && !isUnderMusicFolder(relPart)) continue;
                String name = relPart.substring(relPart.lastIndexOf('/') + 1);
                if (norm(name).contains(nq) || norm(relPart).contains(nq)) fkeys.add(key);
            }
            Collections.sort(fkeys, String.CASE_INSENSITIVE_ORDER);
            for (String key : fkeys) {
                if (folders.length() >= 60) break;
                String relPart = key.substring(key.indexOf('/') + 1);
                JSONObject f = new JSONObject();
                f.put("id", key);
                f.put("path", key);
                f.put("name", relPart.substring(relPart.lastIndexOf('/') + 1));
                f.put("root", false);
                f.put("count", folderCounts.get(key));
                folders.put(f);
            }
            for (Track t : tracks) {
                if (files.length() >= 150) break;
                if (restrict && !isUnderMusicFolder(t.folder)) continue;
                if (norm(t.title).contains(nq) || norm(t.folder).contains(nq)) {
                    files.put(trackJson(t));
                }
            }
        }
        out.put("q", q);
        out.put("folders", folders);
        out.put("tracks", files);
        return out;
    }

    /** Nome da pasta raiz de musicas em pt/en ("Musicas", "Músicas", "Music"). */
    public static boolean isMusicFolderName(String s) {
        String n = norm(s);
        return n.equals("musicas") || n.equals("music");
    }

    private static String topSegment(String relFolder) {
        if (relFolder == null || relFolder.isEmpty()) return "";
        int i = relFolder.indexOf('/');
        return i < 0 ? relFolder : relFolder.substring(0, i);
    }

    private static boolean isUnderMusicFolder(String relFolder) {
        return isMusicFolderName(topSegment(relFolder));
    }

    private boolean hasMusicFolder() {
        for (Track t : tracks) {
            if (isUnderMusicFolder(t.folder)) return true;
        }
        return false;
    }

    public JSONObject trackJson(Track t) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", t.id);
        o.put("title", t.title);
        o.put("folder", t.folder);
        o.put("folderName", t.folderName);
        return o;
    }

    /** Resolve um id da API pelo indice do scan (ids desconhecidos sao recusados). */
    public Track resolve(String id) {
        if (id == null) return null;
        Track t = trackIndex.get(id);
        if (t == null) return null;
        if (t.uri == null && !new File(t.absPath).isFile()) return null;
        return t;
    }

    private static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT);
    }
}
