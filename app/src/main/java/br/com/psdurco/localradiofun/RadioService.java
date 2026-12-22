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
import android.media.AudioManager;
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
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
        // v0.8.0: login/QR com credenciais e modo DJ
        public String qrUrl;
        public boolean authEnabled;
        public String authUser;
        public String authPass;
        public boolean djEnabled;
        // Volume do dispositivo (v0.8.0)
        public int volumeLevel;
        public int volumeMax;
    }

    private Library library;
    private PlaybackEngine engine;
    private TimeAnnouncer timeAnnouncer;
    private DjManager djManager;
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

    // v0.8.0: configuracoes (login e modo DJ)
    private static final String KEY_AUTH_ENABLED = "auth_enabled";
    private static final String KEY_AUTH_USER = "auth_user";
    private static final String KEY_AUTH_PASS = "auth_pass";
    private static final String KEY_DJ_ENABLED = "dj_enabled";
    /** Pasta de musicas usada pelo sorteio aleatorio (id de pasta; "" = tudo). */
    private static final String KEY_MUSIC_FOLDER = "music_folder";
    public static final String[] AUTH_USERS = {"Local", "Radio", "Fun"};
    private final SecureRandom rng = new SecureRandom();
    private volatile boolean authEnabled = false;
    private volatile String authUser = "";
    private volatile String authPass = "";
    private volatile boolean djEnabled = true;
    private volatile String musicFolder = "";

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
                    final boolean refresh = refreshPoolsOnScan;
                    refreshPoolsOnScan = false;
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (refresh) {
                                // pedido explicito ("Atualizar biblioteca"): remonta as
                                // listas em memoria (musicas e vinhetas) com o acervo
                                // novo, sem interromper a reproducao
                                if (engine != null) engine.refreshRandomBag();
                                if (timeAnnouncer != null) timeAnnouncer.refreshJinglePool();
                            } else if (timeAnnouncer != null) {
                                // biblioteca reindexada: remonta as vinhetas so se a
                                // pasta/total mudou (mantem o ciclo em andamento)
                                timeAnnouncer.onLibraryUpdated();
                            }
                        }
                    });
                    handler.removeCallbacks(scanRunnable);
                    handler.postDelayed(scanRunnable,
                            library.lastScanFailed() ? 5000L : SCAN_INTERVAL_MS);
                }
            });
        }
    };
    /** true quando o proximo scan terminar deve remontar as listas do sorteio. */
    private volatile boolean refreshPoolsOnScan = false;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        wifiOnlyCable = prefs.getBoolean(KEY_WIFI_ONLY_CABLE, false);
        authEnabled = prefs.getBoolean(KEY_AUTH_ENABLED, false);
        authUser = prefs.getString(KEY_AUTH_USER, "");
        authPass = prefs.getString(KEY_AUTH_PASS, "");
        djEnabled = prefs.getBoolean(KEY_DJ_ENABLED, true);
        musicFolder = prefs.getString(KEY_MUSIC_FOLDER, "");
        if (authEnabled) ensureAuthCredentials();
        library = new Library(this);
        engine = new PlaybackEngine(this);
        engine.setRandomFolder(musicFolder);
        timeAnnouncer = new TimeAnnouncer(this, engine, library, prefs);
        djManager = new DjManager(this, library, engine);
        djManager.setEnabled(djEnabled);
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
        djManager.start();
        // Se o modo desenvolvedor foi ligado no botao das configuracoes,
        // reaplica no boot (adbd do TX9 nao le persist.adb.tcp.port sozinho).
        if (DevMode.isEnabled(this)) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    boolean ok = DevMode.applyNow(RadioService.this);
                    Log.i("LRF-Dev", "dev mode boot: " + ok);
                }
            }).start();
        }
        // O firmware do TX9 reaplica o tvlauncher como HOME a cada boot;
        // repõe o LRF como launcher padrao logo que o servico sobe.
        new Thread(new Runnable() {
            @Override
            public void run() {
                DevMode.enforceHome(RadioService.this);
            }
        }).start();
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
        if (djManager != null) djManager.release();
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

    // ------------------------------------------------- config (login / DJ / vinhetas)

    public boolean isAuthEnabled() {
        return authEnabled;
    }

    public String authUser() {
        return authUser;
    }

    public String authPass() {
        return authPass;
    }

    public boolean isDjEnabled() {
        return djEnabled;
    }

    public String timeVinheta(String period) {
        return timeAnnouncer == null ? "" : timeAnnouncer.vinhetaId(period);
    }

    /** Nome exibido da vinheta configurada (titulo da faixa ou nome do arquivo). */
    public String timeVinhetaLabel(String period) {
        String id = timeVinheta(period);
        if (id == null || id.isEmpty()) return "";
        Track t = library == null ? null : library.resolve(id);
        if (t != null) return t.title;
        int i = id.lastIndexOf('/');
        String base = i < 0 ? id : id.substring(i + 1);
        return base.toLowerCase(Locale.ROOT).endsWith(".mp3")
                ? base.substring(0, base.length() - 4) : base;
    }

    /** Todas as faixas da biblioteca (para o seletor de vinhetas nas configuracoes). */
    public List<Track> libraryTracks() {
        return library == null ? java.util.Collections.<Track>emptyList() : library.getTracks();
    }

    private static boolean isAuthUser(String u) {
        for (String x : AUTH_USERS) {
            if (x.equals(u)) return true;
        }
        return false;
    }

    private String newPassword() {
        final String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder(8);
        while (true) {
            sb.setLength(0);
            boolean letter = false;
            boolean digit = false;
            for (int i = 0; i < 8; i++) {
                char c = alphabet.charAt(rng.nextInt(alphabet.length()));
                if (Character.isDigit(c)) digit = true;
                else letter = true;
                sb.append(c);
            }
            if (letter && digit) return sb.toString();
        }
    }

    private synchronized void ensureAuthCredentials() {
        if (authUser == null || authUser.isEmpty() || !isAuthUser(authUser)) {
            authUser = AUTH_USERS[rng.nextInt(AUTH_USERS.length)];
        }
        if (authPass == null || authPass.length() != 8) authPass = newPassword();
        if (prefs != null) {
            prefs.edit().putString(KEY_AUTH_USER, authUser).putString(KEY_AUTH_PASS, authPass).apply();
        }
    }

    public synchronized void setAuthEnabled(boolean en) {
        if (en) ensureAuthCredentials();
        authEnabled = en;
        if (prefs != null) prefs.edit().putBoolean(KEY_AUTH_ENABLED, en).apply();
        Log.i(TAG, "auth_enabled=" + en + (en ? " user=" + authUser : ""));
    }

    public synchronized void setAuthUser(String user) {
        if (!isAuthUser(user)) return;
        authUser = user;
        if (authPass == null || authPass.length() != 8) authPass = newPassword();
        if (prefs != null) {
            prefs.edit().putString(KEY_AUTH_USER, authUser).putString(KEY_AUTH_PASS, authPass).apply();
        }
        Log.i(TAG, "auth_user=" + authUser);
    }

    /** Gera uma senha nova de 8 caracteres com letras e numeros. */
    public synchronized String regeneratePassword() {
        if (authUser == null || authUser.isEmpty() || !isAuthUser(authUser)) {
            authUser = AUTH_USERS[rng.nextInt(AUTH_USERS.length)];
        }
        authPass = newPassword();
        if (prefs != null) {
            prefs.edit().putString(KEY_AUTH_USER, authUser).putString(KEY_AUTH_PASS, authPass).apply();
        }
        Log.i(TAG, "auth_pass=novo");
        return authPass;
    }

    public void setDjEnabled(boolean en) {
        djEnabled = en;
        if (prefs != null) prefs.edit().putBoolean(KEY_DJ_ENABLED, en).apply();
        if (djManager != null) djManager.setEnabled(en);
        Log.i(TAG, "dj_enabled=" + en);
    }

    public void setTimeVinheta(String period, String trackId) {
        if (timeAnnouncer != null) timeAnnouncer.setVinheta(period, trackId);
    }

    /** URL que vai dentro do QR Code: com login ativo leva usuario e senha. */
    public String qrUrlNow() {
        String base = urlNow();
        if (base == null) return null;
        if (!authEnabled) return base;
        try {
            String sep = base.contains("?") ? "&" : "?";
            return base + sep + "u=" + URLEncoder.encode(authUser, "UTF-8")
                    + "&p=" + URLEncoder.encode(authPass, "UTF-8");
        } catch (Exception e) {
            return base;
        }
    }

    public Status getStatus() {
        Status s = new Status();
        s.ip = displayHost();
        s.port = port;
        s.url = urlNow();
        s.qrUrl = qrUrlNow();
        s.authEnabled = authEnabled;
        s.authUser = authUser;
        s.authPass = authPass;
        s.djEnabled = djEnabled;
        AudioManager am = audioManager();
        if (am != null) {
            s.volumeMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            s.volumeLevel = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        }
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
                item.put("auto", e.auto);
                item.put("plan", e.plan);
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
            o.put("musicFolder", musicFolder == null ? "" : musicFolder);
            o.put("randomPool", engine.randomPoolSize());
            o.put("randomRemaining", engine.randomRemaining());
            JSONObject auth = new JSONObject();
            auth.put("enabled", authEnabled);
            auth.put("user", authEnabled ? authUser : JSONObject.NULL);
            o.put("auth", auth);
            JSONObject dj = new JSONObject();
            dj.put("enabled", djEnabled);
            o.put("dj", dj);
            o.put("volume", volumeJson());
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
            // Sem modo DJ: busca restrita a pasta Musicas/Music (quando existe).
            return library.searchJson(q, !djEnabled).toString();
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
            if (req.has("enabled") || req.has("interval")) {
                boolean en = req.optBoolean("enabled", timeAnnouncer.isEnabled());
                int iv = req.optInt("interval", timeAnnouncer.intervalMin());
                timeAnnouncer.setConfig(en, iv);
            }
            JSONObject vs = req.optJSONObject("vinhetas");
            if (vs != null) {
                if (vs.has("dia")) timeAnnouncer.setVinheta("dia", vs.optString("dia", ""));
                if (vs.has("tarde")) timeAnnouncer.setVinheta("tarde", vs.optString("tarde", ""));
                if (vs.has("noite")) timeAnnouncer.setVinheta("noite", vs.optString("noite", ""));
            }
            if (req.has("jingleFolder")) {
                String norm = library.normalizeFolder(req.optString("jingleFolder", ""));
                if (norm == null) {
                    return new JSONObject().put("ok", false).put("error", "bad_folder")
                            .put("time", timeAnnouncer.statusJson()).toString();
                }
                timeAnnouncer.setJingleFolder(norm);
            }
            if (req.has("hourFolder")) {
                String raw = req.optString("hourFolder", "").trim();
                String norm = raw.isEmpty() ? "" : library.normalizeFolder(raw);
                if (norm == null) {
                    return new JSONObject().put("ok", false).put("error", "bad_folder")
                            .put("time", timeAnnouncer.statusJson()).toString();
                }
                timeAnnouncer.setHourFolder(norm);
            }
            if (req.has("jingleAfter")) {
                timeAnnouncer.setJingleAfter(req.optBoolean("jingleAfter", false));
            }
            if (req.has("jingleHora")) {
                String id = req.optString("jingleHora", "").trim();
                if (!id.isEmpty() && library.resolve(id) == null) {
                    return new JSONObject().put("ok", false).put("error", "bad_track")
                            .put("time", timeAnnouncer.statusJson()).toString();
                }
                timeAnnouncer.setJingleHora(id);
            }
            return new JSONObject().put("ok", true)
                    .put("time", timeAnnouncer.statusJson()).toString();
        } catch (JSONException e) {
            return "{\"ok\":false}";
        }
    }

    /** POST /api/settings - pasta de musicas do sorteio aleatorio. */
    @Override
    public String settings(String body) {
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            if (req.has("musicFolder")) {
                String raw = req.optString("musicFolder", "").trim();
                String norm = raw.isEmpty() ? "" : library.normalizeFolder(raw);
                if (norm == null) {
                    return new JSONObject().put("ok", false).put("error", "bad_folder")
                            .put("musicFolder", musicFolder == null ? "" : musicFolder)
                            .put("randomPool", engine.randomPoolSize()).toString();
                }
                musicFolder = norm;
                if (prefs != null) prefs.edit().putString(KEY_MUSIC_FOLDER, norm).apply();
                engine.setRandomFolder(norm);
                engine.refreshRandomBag();
                Log.i(TAG, "pasta de musicas do sorteio: "
                        + (norm.isEmpty() ? "(toda a biblioteca)" : norm)
                        + " (" + engine.randomPoolSize() + " faixas)");
            }
            return new JSONObject().put("ok", true)
                    .put("musicFolder", musicFolder == null ? "" : musicFolder)
                    .put("randomPool", engine.randomPoolSize()).toString();
        } catch (JSONException e) {
            return "{\"ok\":false}";
        }
    }

    /** GET /api/jingles[?path=pasta] - MP3s da pasta de vinhetas (inclusive subpastas). */
    @Override
    public String jingles(String folder) {
        try {
            String raw = folder == null ? "" : folder.trim();
            String f = raw.isEmpty()
                    ? (timeAnnouncer == null ? "" : timeAnnouncer.jingleFolder())
                    : library.normalizeFolder(raw);
            if (f == null) {
                return new JSONObject().put("ok", false).put("error", "bad_folder")
                        .put("tracks", new JSONArray()).toString();
            }
            JSONObject j = library.jinglesJson(f);
            j.put("ok", true);
            return j.toString();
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
        // "Atualizar biblioteca": reindexa o acervo e remonta as listas em memoria
        // do sorteio (musicas e vinhetas) quando o scan terminar, sem parar a
        // reproducao.
        refreshPoolsOnScan = true;
        scanNow();
        return "{\"ok\":true}";
    }

    // ------------------------------------------------- v0.8.0: auth + modo DJ

    @Override
    public boolean checkAuth(String user, String pass) {
        return authEnabled && authUser != null && authPass != null
                && authUser.equals(user) && authPass.equals(pass);
    }

    @Override
    public String djList() {
        return djManager == null ? "{\"playlists\":[]}" : djManager.listJson().toString();
    }

    @Override
    public String djSave(String body) {
        return djManager == null ? "{\"ok\":false}" : djManager.save(body).toString();
    }

    @Override
    public String djDelete(String body) {
        return djManager == null ? "{\"ok\":false}" : djManager.delete(body).toString();
    }

    @Override
    public String djImport(String body) {
        return djManager == null ? "{\"ok\":false}" : djManager.importText(body).toString();
    }

    @Override
    public String djExport(String body) {
        return djManager == null ? "{\"ok\":false}" : djManager.exportText(body).toString();
    }

    @Override
    public String djEnqueue(String body) {
        return djManager == null ? "{\"ok\":false}" : djManager.enqueueNow(body).toString();
    }

    // ------------------------------------------- v0.8.0: volume e tocar agora

    private AudioManager audioManager() {
        try {
            return (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        } catch (Exception e) {
            return null;
        }
    }

    private JSONObject volumeJson() {
        JSONObject v = new JSONObject();
        try {
            AudioManager am = audioManager();
            int max = am == null ? 15 : am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int cur = am == null ? 0 : am.getStreamVolume(AudioManager.STREAM_MUSIC);
            v.put("level", cur);
            v.put("max", max);
            if (am != null && Build.VERSION.SDK_INT >= 23 && am.isVolumeFixed()) v.put("fixed", true);
        } catch (Exception e) {
            try {
                v.put("level", 0);
                v.put("max", 15);
            } catch (JSONException ignored) {
            }
        }
        return v;
    }

    /** POST /api/volume {"level": n} - volume de midia do aparelho android. */
    @Override
    public String volume(String body) {
        JSONObject res = new JSONObject();
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            AudioManager am = audioManager();
            if (am == null) {
                res.put("ok", false);
                res.put("error", "no_audio");
                return res.toString();
            }
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int level = req.optInt("level", -1);
            if (level < 0) level = req.optInt("volume", -1);
            if (level < 0) {
                res.put("ok", false);
                res.put("error", "level_required");
                return res.toString();
            }
            if (level > max) level = max;
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0);
            } catch (SecurityException se) {
                res.put("ok", false);
                res.put("error", "no_permission");
                return res.toString();
            }
            Log.i(TAG, "volume=" + level + "/" + max);
            res.put("ok", true);
            res.put("volume", volumeJson());
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", "bad_request");
            } catch (JSONException ignored) {
            }
        }
        return res.toString();
    }

    /**
     * POST /api/playnow {"dj": "opcional"} - toca uma faixa qualquer agora e
     * depois retorna a programacao normal (fila/sorteio).
     */
    @Override
    public String playnow(String body) {
        JSONObject res = new JSONObject();
        try {
            JSONObject req = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            List<Track> all = library == null ? null : library.getTracks();
            if (all == null || all.isEmpty()) {
                res.put("ok", false);
                res.put("error", "empty_library");
                return res.toString();
            }
            Track cur = engine == null ? null : engine.currentTrack();
            Track pick = null;
            for (int i = 0; i < 16; i++) {
                Track c = all.get(rng.nextInt(all.size()));
                if (cur == null || !c.id.equals(cur.id)) {
                    pick = c;
                    break;
                }
            }
            if (pick == null) pick = all.get(rng.nextInt(all.size()));
            String dj = cleanDj(req.optString("dj", ""));
            String label = dj.isEmpty() ? PlaybackEngine.DJ_RADIO : dj;
            engine.playNow(pick, label);
            Log.i(TAG, "tocar agora pedido: " + pick.id + " [DJ " + label + "]");
            res.put("ok", true);
            res.put("title", pick.title);
            res.put("folder", pick.folder);
            res.put("dj", label);
        } catch (Exception e) {
            try {
                res.put("ok", false);
                res.put("error", "bad_request");
            } catch (JSONException ignored) {
            }
        }
        return res.toString();
    }
}
