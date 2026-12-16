package br.com.psdurco.localradiofun;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Servico em primeiro plano da LRF: mantem no ar o servidor HTTP local, o
 * motor de reproducao, o indice da biblioteca e o Bluetooth desligado.
 * A activity so e uma tela; todo o trabalho mora aqui.
 */
public class RadioService extends Service implements HttpServer.Api {
    private static final String TAG = "LRF-Service";
    private static final String CHANNEL_ID = "lrf_radio";
    private static final int NOTIF_ID = 1;
    public static final int PREFERRED_PORT = 8090;
    private static final long SCAN_INTERVAL_MS = 60000L;
    private static final long IP_CACHE_MS = 3000L;
    private static final String PREFS = "lrf";
    private static final String KEY_WIFI_ONLY_CABLE = "wifi_only_cable";

    private static RadioService instance;

    public static RadioService get() {
        return instance;
    }

    /** Snapshot para a tela principal (montado no thread chamador). */
    public static final class Status {
        public String ip;
        public String url;
        public int port;
        public int librarySize;
        public boolean scanning;
        public String btStatus;
        public String trackTitle;
        public String folderName;
        public boolean randomMode;
        public int position;
        public int duration;
        public List<String> queue = new ArrayList<>();
        public String trackDj;
        public String iface;
        public String ifaceType;
        public boolean cableOnly;
        public Boolean wifiEnabled;
        public boolean wifiCanToggle;
    }

    private Library library;
    private PlaybackEngine engine;
    private TimeAnnouncer timeAnnouncer;
    private HttpServer server;
    private int port = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile String ip = null;
    private long ipCheckedAt = 0L;
    private volatile NetUtil.NetInfo netInfo = null;
    private boolean btReceiverRegistered = false;
    private boolean wifiReceiverRegistered = false;
    private SharedPreferences prefs;
    private volatile boolean wifiOnlyCable = false;

    /** Wi-Fi religado com a opcao "so cabo" ativa: tenta desligar de novo. */
    private final BroadcastReceiver wifiReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !WifiManager.WIFI_STATE_CHANGED_ACTION.equals(intent.getAction())) return;
            int state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, -1);
            if (wifiOnlyCable && (state == WifiManager.WIFI_STATE_ENABLED
                    || state == WifiManager.WIFI_STATE_ENABLING)) {
                Log.i(TAG, "Wi-Fi religado com 'so cabo' ativo — tentando desligar de novo");
                WifiOff.disable(RadioService.this);
            }
        }
    };

    private boolean mediaReceiverRegistered = false;

    /** Volumes montados/desmontados e fim de indexacao: reindexa a biblioteca. */
    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent == null ? null : intent.getAction();
            Log.i(TAG, "midia mudou (" + action + ") — reindexando");
            handler.removeCallbacks(scanRunnable);
            handler.postDelayed(scanRunnable, 1500);
        }
    };

    private final BroadcastReceiver btReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction())) return;
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1);
            if (state == BluetoothAdapter.STATE_ON || state == BluetoothAdapter.STATE_TURNING_ON) {
                Log.i(TAG, "Bluetooth religado — desligando de novo");
                BluetoothOff.disable(RadioService.this);
            }
        }
    };

    private final Runnable scanRunnable = new Runnable() {
        @Override
        public void run() {
            io.execute(new Runnable() {
                @Override
                public void run() {
                    library.scan();
                    engine.setLibrary(library.getTracks());
                    handler.removeCallbacks(scanRunnable);
                    handler.postDelayed(scanRunnable,
                            library.lastScanFailed() ? 5000L : SCAN_INTERVAL_MS);
                }
            });
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        wifiOnlyCable = prefs.getBoolean(KEY_WIFI_ONLY_CABLE, false);
        library = new Library(this);
        engine = new PlaybackEngine(this);
        timeAnnouncer = new TimeAnnouncer(this, engine, prefs);
        server = new HttpServer(this, this);
        port = server.start(PREFERRED_PORT);

        createNotificationChannel();
        startInForeground();

        BluetoothOff.disable(this);
        if (wifiOnlyCable) WifiOff.disable(this);
        registerBtReceiver();
        registerWifiReceiver();
        registerMediaReceiver();
        engine.start();
        timeAnnouncer.start();
        scanNow();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        BluetoothOff.disable(this);
        if (wifiOnlyCable) WifiOff.disable(this);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
        handler.removeCallbacks(scanRunnable);
        if (btReceiverRegistered) {
            try {
                unregisterReceiver(btReceiver);
            } catch (Exception ignored) {
            }
            btReceiverRegistered = false;
        }
        if (mediaReceiverRegistered) {
            try {
                unregisterReceiver(mediaReceiver);
            } catch (Exception ignored) {
            }
            mediaReceiverRegistered = false;
        }
        if (wifiReceiverRegistered) {
            try {
                unregisterReceiver(wifiReceiver);
            } catch (Exception ignored) {
            }
            wifiReceiverRegistered = false;
        }
        if (timeAnnouncer != null) timeAnnouncer.release();
        if (engine != null) engine.release();
        if (server != null) server.stop();
        io.shutdownNow();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------ ciclo de vida

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                getString(R.string.service_channel_name), NotificationManager.IMPORTANCE_LOW);
        ch.setDescription(getString(R.string.service_channel_desc));
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                        : PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(R.drawable.ic_stat_lrf)
                .setContentTitle(getString(R.string.service_notif_title))
                .setContentText(getString(R.string.service_notif_text, port > 0 ? port : 0))
                .setContentIntent(pi)
                .setOngoing(true);
        if (Build.VERSION.SDK_INT >= 21) b.setCategory(Notification.CATEGORY_TRANSPORT);
        return b.build();
    }

    private void startInForeground() {
        Notification n = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            Log.w(TAG, "startForeground falhou", e);
        }
    }

    private void registerMediaReceiver() {
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_MEDIA_MOUNTED);
            f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
            f.addAction(Intent.ACTION_MEDIA_SCANNER_FINISHED);
            f.addAction(Intent.ACTION_MEDIA_EJECT);
            f.addDataScheme("file");
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(mediaReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(mediaReceiver, f);
            }
            mediaReceiverRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "nao registrei receiver de midia", e);
        }
    }

    private void registerWifiReceiver() {
        try {
            IntentFilter f = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(wifiReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(wifiReceiver, f);
            }
            wifiReceiverRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "nao registrei receiver de Wi-Fi", e);
        }
    }

    private void registerBtReceiver() {
        try {
            IntentFilter f = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(btReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(btReceiver, f);
            }
            btReceiverRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "nao registrei receiver de Bluetooth", e);
        }
    }

    // ------------------------------------------------------------------ biblioteca

    public void scanNow() {
        handler.removeCallbacks(scanRunnable);
        scanRunnable.run();
    }

    /** Chamado pela tela depois que o usuario concede as permissoes. */
    public void onPermissionsChanged() {
        BluetoothOff.disable(this);
        scanNow();
    }

    /**
     * URL publica opcional para o QR Code (modo desenvolvimento/emulador):
     * arquivo public_url.txt em getExternalFilesDir(null) com algo como
     * http://192.0.2.10:8090. Em uso normal (aparelho na propria LAN) o QR
     * usa o IP local do aparelho.
     */
    private String publicUrlOverride() {
        try {
            File f = new File(getExternalFilesDir(null), "public_url.txt");
            if (f.isFile() && f.length() > 0 && f.length() < 512) {
                BufferedReader r = new BufferedReader(new FileReader(f));
                String line;
                try {
                    line = r.readLine();
                } finally {
                    r.close();
                }
                if (line != null) {
                    line = line.trim();
                    if (line.startsWith("http://") || line.startsWith("https://")) return line;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String urlNow() {
        String override = publicUrlOverride();
        if (override != null) return override;
        String ipLocal = ipNow();
        return (ipLocal != null && port > 0) ? ("http://" + ipLocal + ":" + port) : null;
    }

    /** Host que aparece na tela/QR: o do override (se houver) ou o IP local do aparelho. */
    private String displayHost() {
        String override = publicUrlOverride();
        if (override != null) {
            try {
                String host = Uri.parse(override).getHost();
                if (host != null && !host.isEmpty()) return host;
            } catch (Exception ignored) {
            }
        }
        return ipNow();
    }

    private NetUtil.NetInfo netInfo() {
        long now = System.currentTimeMillis();
        if (now - ipCheckedAt > IP_CACHE_MS || netInfo == null) {
            netInfo = NetUtil.findLan(wifiOnlyCable);
            ip = netInfo == null ? null : netInfo.ip;
            ipCheckedAt = now;
        }
        return netInfo;
    }

    private String ipNow() {
        NetUtil.NetInfo ni = netInfo();
        return ni == null ? null : ni.ip;
    }

    /** Opcao "usar so cabo": desliga o Wi-Fi (quando permitido) e so usa Ethernet. */
    public boolean isWifiOnlyCable() {
        return wifiOnlyCable;
    }

    public void setWifiOnlyCable(boolean value) {
        wifiOnlyCable = value;
        if (prefs != null) prefs.edit().putBoolean(KEY_WIFI_ONLY_CABLE, value).apply();
        ipCheckedAt = 0L;
        netInfo = null;
        if (value) WifiOff.disable(this);
        Log.i(TAG, "wifi_only_cable=" + value);
    }

    public Status getStatus() {
        Status s = new Status();
        s.ip = displayHost();
        s.port = port;
        s.url = urlNow();
        NetUtil.NetInfo ni = netInfo();
        s.iface = ni == null ? null : ni.iface;
        s.ifaceType = ni == null ? null : ni.type();
        s.cableOnly = wifiOnlyCable;
        s.wifiEnabled = WifiOff.isEnabled(this);
        s.wifiCanToggle = WifiOff.canToggle();
        s.librarySize = library.size();
        s.scanning = library.isScanning();
        s.btStatus = BluetoothOff.status(this);
        Track t = engine.currentTrack();
        if (t != null) {
            s.trackDj = engine.currentDj();
            s.trackTitle = displayTitle(t.title, s.trackDj);
            s.folderName = t.folderName;
        }
        s.randomMode = engine.isRandomMode();
        s.position = engine.position();
        s.duration = engine.duration();
        for (PlaybackEngine.Entry e : engine.queueSnapshot()) {
            s.queue.add(displayTitle(e.track.title, e.dj));
        }
        return s;
    }

    // ----------------------------------------------------------------- API HTTP

    @Override
    public String state() {
        try {
            JSONObject o = new JSONObject();
            o.put("playing", engine.isPlaying());
            o.put("mode", engine.isRandomMode() ? "random" : "queue");
            Track cur = engine.currentTrack();
            if (cur != null) {
                JSONObject c = library.trackJson(cur);
                c.put("position", engine.position());
                c.put("duration", engine.duration());
                c.put("dj", engine.currentDj());
                o.put("current", c);
            } else {
                o.put("current", JSONObject.NULL);
            }
            JSONArray q = new JSONArray();
            for (PlaybackEngine.Entry e : engine.queueSnapshot()) {
                JSONObject item = library.trackJson(e.track);
                item.put("dj", e.dj);
                q.put(item);
            }
            o.put("queue", q);

            JSONObject lib = new JSONObject();
            lib.put("tracks", library.size());
            lib.put("scanning", library.isScanning());
            lib.put("source", library.mode());
            lib.put("lastScan", library.lastScan());
            lib.put("roots", library.rootsJson().getJSONArray("roots"));
            o.put("library", lib);

            String host = displayHost();
            JSONObject net = new JSONObject();
            net.put("ip", host == null ? JSONObject.NULL : host);
            net.put("port", port);
            String url = urlNow();
            net.put("url", url == null ? JSONObject.NULL : url);
            NetUtil.NetInfo ni = netInfo();
            net.put("interface", ni == null ? JSONObject.NULL : ni.iface);
            net.put("type", ni == null ? JSONObject.NULL : ni.type());
            o.put("net", net);

            JSONObject wifi = new JSONObject();
            Boolean we = WifiOff.isEnabled(this);
            wifi.put("enabled", we == null ? JSONObject.NULL : we);
            wifi.put("onlyCable", wifiOnlyCable);
            wifi.put("canToggle", WifiOff.canToggle());
            o.put("wifi", wifi);

            o.put("time", timeAnnouncer.statusJson());
            o.put("bt", BluetoothOff.status(this));
            o.put("device", Build.MODEL);
            o.put("version", BuildConfig.VERSION_NAME);
            return o.toString();
        } catch (JSONException e) {
            Log.w(TAG, "state json", e);
            return "{\"error\":\"json\"}";
        }
    }

    @Override
    public String browse(String path) {
        try {
            return library.browseJson(path).toString();
        } catch (IllegalArgumentException e) {
            try {
                return new JSONObject().put("error", e.getMessage()).toString();
            } catch (JSONException ignored) {
                return "{\"error\":\"pasta\"}";
            }
        } catch (JSONException e) {
            return "{\"error\":\"json\"}";
        }
    }

    @Override
    public String search(String q) {
        try {
            return library.searchJson(q).toString();
        } catch (JSONException e) {
            return "{\"error\":\"json\"}";
        }
    }

    /** "Titulo - DJ Nome" (sem DJ, so o titulo). */
    static String displayTitle(String title, String dj) {
        if (dj == null || dj.isEmpty()) return title;
        return title + " - DJ " + dj;
    }

    @Override
    public String add(String body) {
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            String id = req.optString("id", null);
            String dj = cleanDj(req.optString("dj", ""));
            if (dj.isEmpty()) {
                return new JSONObject().put("ok", false).put("error", "dj_required").toString();
            }
            Track t = library.resolve(id);
            if (t == null) {
                return new JSONObject().put("ok", false)
                        .put("error", "faixa nao encontrada").toString();
            }
            engine.addToQueue(t, dj);
            return new JSONObject().put("ok", true)
                    .put("title", t.title)
                    .put("dj", dj)
                    .put("queue", engine.queueSize()).toString();
        } catch (JSONException e) {
            return "{\"ok\":false}";
        }
    }

    @Override
    public String skip() {
        engine.skipNext();
        try {
            return new JSONObject().put("ok", true).toString();
        } catch (JSONException e) {
            return "{\"ok\":false}";
        }
    }

    @Override
    public String time(String body) {
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            boolean en = req.optBoolean("enabled", timeAnnouncer.isEnabled());
            int iv = req.optInt("interval", timeAnnouncer.intervalMin());
            timeAnnouncer.setConfig(en, iv);
            return new JSONObject().put("ok", true)
                    .put("time", timeAnnouncer.statusJson()).toString();
        } catch (JSONException e) {
            return "{\"ok\":false}";
        }
    }

    /** Limpa o nome do DJ: sem controles, espacos colapsados, maximo 24 caracteres. */
    private static String cleanDj(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < raw.length() && sb.length() < 24; i++) {
            char c = raw.charAt(i);
            if (Character.isISOControl(c)) continue;
            if (Character.isWhitespace(c)) {
                space = sb.length() > 0;
                continue;
            }
            if (space) {
                sb.append(' ');
                space = false;
                if (sb.length() >= 24) break;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }

    @Override
    public String wifi(String body) {
        try {
            JSONObject j = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            if (j.has("onlyCable")) setWifiOnlyCable(j.optBoolean("onlyCable"));
            return new JSONObject().put("ok", true)
                    .put("onlyCable", wifiOnlyCable)
                    .put("canToggle", WifiOff.canToggle()).toString();
        } catch (JSONException e) {
            return "{\"ok\":false}";
        }
    }

    @Override
    public String rescan() {
        scanNow();
        return "{\"ok\":true}";
    }
}
