package br.com.psdurco.localradiofun;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.google.zxing.WriterException;

/**
 * Tela da LRF — Local Radio Fun (tambem e o launcher do aparelho).
 * Mostra marca, status, QR Code de acesso e o que esta tocando; o trabalho
 * pesado fica no RadioService.
 */
public class MainActivity extends Activity {
    private static final String TAG = "LRF-Main";
    private static final int RC_STORAGE = 10;
    private static final int RC_BT = 11;

    private ImageView qrImage;
    private TextView qrOffline, qrUrl, statusNet, statusLib, statusBt;
    private TextView nowTitle, nowFolder, posText, durText, queueText, versionText;
    private TextView statusWifi;
    private CheckBox chkCable;
    private boolean updatingUi = false;
    private ProgressBar progress;
    private View permOverlay;
    private Button permGrant;
    private TextView permFiles, permBt, permStatus;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private String lastQrUrl = null;
    private boolean askedStorageSettings = false;
    private boolean askedBt = false;
    private boolean storageDenied = false;
    private boolean overlayWasShown = false;

    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        applyImmersive();
        setContentView(R.layout.activity_main);

        qrImage = findViewById(R.id.qrImage);
        qrOffline = findViewById(R.id.qrOffline);
        qrUrl = findViewById(R.id.qrUrl);
        statusNet = findViewById(R.id.statusNet);
        statusLib = findViewById(R.id.statusLib);
        statusBt = findViewById(R.id.statusBt);
        statusWifi = findViewById(R.id.statusWifi);
        chkCable = findViewById(R.id.chkCable);
        nowTitle = findViewById(R.id.nowTitle);
        nowFolder = findViewById(R.id.nowFolder);
        posText = findViewById(R.id.posText);
        durText = findViewById(R.id.durText);
        queueText = findViewById(R.id.queueText);
        versionText = findViewById(R.id.versionText);
        progress = findViewById(R.id.progress);
        permOverlay = findViewById(R.id.permOverlay);
        permGrant = findViewById(R.id.permGrant);
        permFiles = findViewById(R.id.permFiles);
        permBt = findViewById(R.id.permBt);
        permStatus = findViewById(R.id.permStatus);

        // Hook de desenvolvimento: --es public_url http://IP:PORTA grava a URL
        // publica usada no QR (util no emulador, cuja rede NAT nao e alcancavel
        // pela LAN). Em uso normal o QR usa o IP local do proprio aparelho.
        applyPublicUrlExtra(getIntent());

        versionText.setText("LRF — Local Radio Fun · v" + BuildConfig.VERSION_NAME);
        qrOffline.setVisibility(View.GONE);

        chkCable.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (updatingUi) return;
                RadioService svc = RadioService.get();
                if (svc != null) svc.setWifiOnlyCable(isChecked);
            }
        });

        permGrant.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestStoragePermission();
            }
        });

        Intent svc = new Intent(this, RadioService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
        } catch (Exception e) {
            Log.w(TAG, "start service", e);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyPublicUrlExtra(intent);
    }

    private void applyPublicUrlExtra(Intent intent) {
        if (intent == null) return;
        String pu = intent.getStringExtra("public_url");
        if (pu == null) return;
        pu = pu.trim();
        if (!pu.startsWith("http://") && !pu.startsWith("https://")) return;
        try {
            java.io.File dir = getExternalFilesDir(null);
            if (dir == null) return;
            java.io.File f = new java.io.File(dir, "public_url.txt");
            java.io.FileWriter w = new java.io.FileWriter(f, false);
            try {
                w.write(pu + "\n");
            } finally {
                w.close();
            }
            Log.i(TAG, "public_url gravado: " + pu);
            RadioService svc = RadioService.get();
            if (svc != null) svc.onPermissionsChanged();
        } catch (Exception e) {
            Log.w(TAG, "public_url", e);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersive();
        ui.removeCallbacks(refreshRunnable);
        ui.post(refreshRunnable);
        ensurePermissions();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refreshRunnable);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersive();
    }

    @Override
    public void onBackPressed() {
        // Launcher: BACK nao sai da radio.
    }

    private void applyImmersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // -------------------------------------------------------------- permissoes

    private boolean hasMediaRuntimePermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private boolean hasAllFilesAccess() {
        return Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager();
    }

    /** Acesso aos MP3: "todos os arquivos" (se concedido) ou permissao de midia. */
    private boolean hasStorageAccess() {
        return hasAllFilesAccess() || hasMediaRuntimePermission();
    }

    private boolean hasBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void ensurePermissions() {
        boolean storage = hasStorageAccess();
        boolean bt = hasBluetoothPermission();
        if (storage && bt) {
            if (overlayWasShown) {
                overlayWasShown = false;
                RadioService svc = RadioService.get();
                if (svc != null) svc.onPermissionsChanged();
            }
            permOverlay.setVisibility(View.GONE);
            return;
        }
        permOverlay.setVisibility(View.VISIBLE);
        overlayWasShown = true;
        if (!storage) {
            permFiles.setVisibility(View.VISIBLE);
            permBt.setVisibility(View.VISIBLE);
            permGrant.setVisibility(View.VISIBLE);
            permStatus.setText(!askedStorageSettings ? ""
                    : storageDenied ? getString(R.string.permission_denied)
                    : getString(R.string.permission_waiting));
            if (!askedStorageSettings) permGrant.requestFocus();
        } else {
            permFiles.setVisibility(View.GONE);
            permGrant.setVisibility(View.GONE);
            permStatus.setText("");
            if (!askedBt) {
                askedBt = true;
                requestBtPermissions();
            }
        }
    }

    private void requestBtPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        if (Build.VERSION.SDK_INT >= 31) {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(new String[]{
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.POST_NOTIFICATIONS}, RC_BT);
            } else {
                requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, RC_BT);
            }
        }
    }

    /** No Android 11+ tenta a tela de "todos os arquivos"; sem ela (Android TV), pede midia. */
    private void requestStoragePermission() {
        askedStorageSettings = true;
        if (Build.VERSION.SDK_INT >= 30 && !hasAllFilesAccess() && openAllFilesSettings()) {
            permStatus.setText(R.string.permission_waiting);
            return;
        }
        requestMediaPermission();
    }

    private boolean openAllFilesSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            if (i.resolveActivity(getPackageManager()) != null) {
                startActivity(i);
                return true;
            }
        } catch (Exception e) {
            Log.w(TAG, "all files settings", e);
        }
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
            if (i.resolveActivity(getPackageManager()) != null) {
                startActivity(i);
                return true;
            }
        } catch (Exception e) {
            Log.w(TAG, "manage all files settings", e);
        }
        return false;
    }

    private void requestMediaPermission() {
        if (Build.VERSION.SDK_INT < 23) return;
        String perm = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) {
            ensurePermissions();
            return;
        }
        permStatus.setText(R.string.permission_waiting);
        requestPermissions(new String[]{perm}, RC_STORAGE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == RC_STORAGE) {
            storageDenied = grantResults.length > 0
                    && grantResults[0] != PackageManager.PERMISSION_GRANTED;
            if (!storageDenied) storageDenied = false;
        }
        ensurePermissions();
    }

    // --------------------------------------------------------------------- UI

    private void refresh() {
        RadioService svc = RadioService.get();
        if (svc == null) {
            statusNet.setText(R.string.status_offline);
            return;
        }
        RadioService.Status st = svc.getStatus();
        boolean online = st.ip != null;

        String ifaceLabel = ifaceLabel(st.ifaceType);
        statusNet.setText(online ? getString(R.string.status_online) + " · " + st.ip
                + (ifaceLabel.isEmpty() ? "" : " · " + ifaceLabel)
                : getString(R.string.status_offline));
        statusNet.setTextColor(getResources().getColor(online ? R.color.lrf_green
                : R.color.lrf_text_dim));
        statusLib.setText(getString(R.string.library_label) + ": " + st.librarySize + " MP3"
                + (st.scanning ? getString(R.string.scanning_suffix) : ""));
        statusBt.setText(btLabel(st.btStatus));
        statusWifi.setText(wifiLabel(st));
        updatingUi = true;
        chkCable.setChecked(st.cableOnly);
        updatingUi = false;
        chkCable.setVisibility(st.wifiEnabled == null && !st.cableOnly ? View.GONE : View.VISIBLE);

        if (online && st.url != null) {
            if (!st.url.equals(lastQrUrl)) {
                try {
                    Bitmap bmp = QrUtil.encode(st.url, 640);
                    qrImage.setImageBitmap(bmp);
                    lastQrUrl = st.url;
                } catch (WriterException e) {
                    Log.w(TAG, "qr", e);
                }
            }
            qrImage.setVisibility(View.VISIBLE);
            qrOffline.setVisibility(View.GONE);
            qrUrl.setText(st.url);
        } else {
            if (lastQrUrl != null) {
                qrImage.setImageBitmap(null);
                lastQrUrl = null;
            }
            qrImage.setVisibility(View.GONE);
            qrOffline.setVisibility(View.VISIBLE);
            qrUrl.setText(R.string.waiting_network);
        }

        if (st.trackTitle != null) {
            nowTitle.setText(st.trackTitle);
            nowFolder.setText(st.folderName + (st.randomMode ? getString(R.string.mode_radio_suffix) : ""));
            int p = st.duration > 0
                    ? (int) Math.min(1000L, (long) st.position * 1000L / st.duration) : 0;
            progress.setProgress(p);
            posText.setText(fmt(st.position));
            durText.setText(fmt(st.duration));
        } else {
            nowTitle.setText(R.string.nothing_playing);
            nowFolder.setText("");
            progress.setProgress(0);
            posText.setText("0:00");
            durText.setText("0:00");
        }

        if (st.queue.isEmpty()) {
            queueText.setText(R.string.queue_empty);
        } else {
            StringBuilder sb = new StringBuilder();
            int n = Math.min(2, st.queue.size());
            for (int i = 0; i < n; i++) {
                if (i > 0) sb.append('\n');
                sb.append(i + 1).append(". ").append(st.queue.get(i));
            }
            if (st.queue.size() > n) {
                sb.append('\n').append(getString(R.string.queue_more, st.queue.size() - n));
            }
            queueText.setText(sb.toString());
        }
    }

    private String ifaceLabel(String type) {
        if ("ethernet".equals(type)) return getString(R.string.net_type_ethernet);
        if ("wifi".equals(type)) return getString(R.string.net_type_wifi);
        return "";
    }

    private String wifiLabel(RadioService.Status st) {
        if (st.wifiEnabled == null) return getString(R.string.status_wifi_none);
        if (!st.wifiEnabled) return getString(R.string.status_wifi_off);
        if (st.cableOnly && !st.wifiCanToggle) return getString(R.string.status_wifi_manual);
        return getString(R.string.status_wifi_on);
    }

    private String btLabel(String bt) {
        if (BluetoothOff.STATUS_NONE.equals(bt)) return getString(R.string.status_no_bluetooth);
        if (BluetoothOff.STATUS_ON.equals(bt)) return getString(R.string.status_bluetooth_on);
        if (BluetoothOff.STATUS_NO_PERM.equals(bt)) return getString(R.string.permission_bt);
        return getString(R.string.status_bluetooth_off);
    }

    private static String fmt(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000;
        int m = s / 60;
        int r = s % 60;
        return m + ":" + (r < 10 ? "0" : "") + r;
    }
}
