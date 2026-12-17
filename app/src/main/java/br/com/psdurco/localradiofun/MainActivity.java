package br.com.psdurco.localradiofun;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.WriterException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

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
    private TextView qrOffline, qrUrl, qrCreds, statusNet, statusLib, statusBt;
    private TextView nowTitle, nowFolder, posText, durText, queueText, versionText;
    private TextView statusWifi;
    private CheckBox chkCable;
    private Button settingsBtn;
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
        qrCreds = findViewById(R.id.qrCreds);
        settingsBtn = findViewById(R.id.settingsBtn);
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

        settingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings();
            }
        });
        // Navegacao por controle remoto (D-pad) / teclado: o botao comeca focavel
        settingsBtn.setFocusable(true);
        settingsBtn.setFocusableInTouchMode(true);
        settingsBtn.requestFocus();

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
        if (hasFocus) {
            applyImmersive();
            if (getCurrentFocus() == null && settingsBtn != null) settingsBtn.requestFocus();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // D-pad/teclado: se nada estiver focado, o foco vai para o botao de configuracoes
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (getCurrentFocus() == null && settingsBtn != null) {
                    settingsBtn.requestFocus();
                    return true;
                }
                break;
            default:
                break;
        }
        return super.onKeyDown(keyCode, event);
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

    // ------------------------------------------------------------ configuracoes

    private static int indexOfUser(String u) {
        for (int i = 0; i < RadioService.AUTH_USERS.length; i++) {
            if (RadioService.AUTH_USERS[i].equals(u)) return i;
        }
        return 0;
    }

    private static String passText(RadioService svc) {
        String p = svc.authPass();
        return (p == null || p.isEmpty()) ? "—" : p;
    }

    private void setVinLabel(TextView v, String label) {
        v.setText(label == null || label.isEmpty()
                ? getString(R.string.settings_vinheta_none) : label);
    }

    private static String foldText(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}", "");
        return n.toLowerCase(java.util.Locale.ROOT);
    }

    private void openSettings() {
        final RadioService svc = RadioService.get();
        if (svc == null) {
            Toast.makeText(this, R.string.settings_no_service, Toast.LENGTH_SHORT).show();
            return;
        }
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(R.layout.dialog_settings);

        final CheckBox chkAuth = dlg.findViewById(R.id.chkAuth);
        final Spinner spUser = dlg.findViewById(R.id.spAuthUser);
        final TextView txtPass = dlg.findViewById(R.id.txtAuthPass);
        final Button btnNewPass = dlg.findViewById(R.id.btnNewPass);
        final CheckBox chkDj = dlg.findViewById(R.id.chkDj);
        final TextView vinDia = dlg.findViewById(R.id.vinDiaVal);
        final TextView vinTarde = dlg.findViewById(R.id.vinTardeVal);
        final TextView vinNoite = dlg.findViewById(R.id.vinNoiteVal);
        Button btnVinDia = dlg.findViewById(R.id.btnVinDia);
        Button btnVinTarde = dlg.findViewById(R.id.btnVinTarde);
        Button btnVinNoite = dlg.findViewById(R.id.btnVinNoite);
        Button btnClose = dlg.findViewById(R.id.btnSettingsClose);
        Button btnAndroidConf = dlg.findViewById(R.id.btnAndroidConf);
        Button btnDevMode = dlg.findViewById(R.id.btnDevMode);
        final TextView txtDevStatus = dlg.findViewById(R.id.txtDevStatus);
        final ScrollView settingsScroll = dlg.findViewById(R.id.settingsScroll);
        Button btnFixIp = dlg.findViewById(R.id.btnFixIp);
        final TextView txtIpNow = dlg.findViewById(R.id.txtIpNow);
        final TextView txtFixIpStatus = dlg.findViewById(R.id.txtFixIpStatus);

        ArrayAdapter<String> ad = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, RadioService.AUTH_USERS);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spUser.setAdapter(ad);
        spUser.setSelection(indexOfUser(svc.authUser()), false);

        final boolean[] loading = {true};
        chkAuth.setChecked(svc.isAuthEnabled());
        txtPass.setText(passText(svc));
        chkDj.setChecked(svc.isDjEnabled());
        setVinLabel(vinDia, svc.timeVinhetaLabel("dia"));
        setVinLabel(vinTarde, svc.timeVinhetaLabel("tarde"));
        setVinLabel(vinNoite, svc.timeVinhetaLabel("noite"));
        loading[0] = false;

        chkAuth.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                if (loading[0]) return;
                svc.setAuthEnabled(checked);
                txtPass.setText(passText(svc));
                spUser.setSelection(indexOfUser(svc.authUser()), false);
            }
        });
        spUser.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (loading[0]) return;
                svc.setAuthUser(RadioService.AUTH_USERS[pos]);
                txtPass.setText(passText(svc));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        btnNewPass.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                svc.regeneratePassword();
                txtPass.setText(passText(svc));
            }
        });
        chkDj.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                svc.setDjEnabled(checked);
            }
        });
        btnVinDia.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickVinheta(svc, "dia", vinDia);
            }
        });
        btnVinTarde.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickVinheta(svc, "tarde", vinTarde);
            }
        });
        btnVinNoite.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickVinheta(svc, "noite", vinNoite);
            }
        });
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        btnAndroidConf.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                openAndroidSettings();
            }
        });
        btnDevMode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnDevMode.setEnabled(false);
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = enableDeveloperMode();
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                btnDevMode.setEnabled(true);
                                String msg = getString(ok ? R.string.settings_dev_mode_ok
                                        : R.string.settings_dev_mode_fail);
                                if (ok) {
                                    String net = currentNetworkLabel();
                                    if (net != null && !net.isEmpty()) {
                                        msg = msg + "\n" + getString(R.string.settings_dev_mode_net, net);
                                    }
                                }
                                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                                if (txtDevStatus != null) {
                                    txtDevStatus.setText(msg);
                                    txtDevStatus.setVisibility(View.VISIBLE);
                                    if (settingsScroll != null) {
                                        settingsScroll.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                settingsScroll.fullScroll(View.FOCUS_DOWN);
                                            }
                                        });
                                    }
                                }
                            }
                        });
                    }
                }).start();
            }
        });
        if (txtIpNow != null) {
            txtIpNow.setText(getString(R.string.settings_fix_ip_now, currentNetworkLabel()));
        }
        if (btnFixIp != null) {
            btnFixIp.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(final View v) {
                    v.setEnabled(false);
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            final NetworkFixer.Result res = NetworkFixer.fix(getApplicationContext());
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    v.setEnabled(true);
                                    String msg;
                                    if (res.ok) {
                                        if (res.needReboot) {
                                            msg = getString(R.string.settings_fix_ip_saved, res.summary)
                                                    + "\n" + getString(R.string.settings_fix_ip_reboot);
                                        } else {
                                            msg = getString(R.string.settings_fix_ip_ok, res.summary);
                                        }
                                    } else if (res.noActive) {
                                        msg = getString(R.string.settings_fix_ip_none);
                                    } else {
                                        msg = getString(R.string.settings_fix_ip_fail);
                                    }
                                    Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                                    if (txtFixIpStatus != null) {
                                        txtFixIpStatus.setText(msg);
                                        txtFixIpStatus.setVisibility(View.VISIBLE);
                                    }
                                    if (txtIpNow != null) {
                                        txtIpNow.setText(getString(R.string.settings_fix_ip_now,
                                                currentNetworkLabel()));
                                    }
                                    if (settingsScroll != null) {
                                        settingsScroll.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                settingsScroll.fullScroll(View.FOCUS_DOWN);
                                            }
                                        });
                                    }
                                }
                            });
                        }
                    }).start();
                }
            });
        }

        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int wpx = Math.min((int) (760 * dm.density), (int) (dm.widthPixels * 0.92f));
            int hpx = (int) (dm.heightPixels * 0.90f);
            w.setLayout(wpx, hpx);
        }
        // Foco inicial para navegar com D-pad/controle remoto
        chkAuth.setFocusable(true);
        chkAuth.requestFocus();
    }

    /** Descricao da rede atual para o aviso do modo desenvolvedor. */
    private String currentNetworkLabel() {
        RadioService svc = RadioService.get();
        String type = null;
        String ip = null;
        if (svc != null) {
            RadioService.Status st = svc.getStatus();
            if (st.ifaceType != null) type = st.ifaceType;
            if (st.ip != null && !st.ip.isEmpty()) ip = st.ip;
        }
        String wifi = wifiConnectionLabel();
        StringBuilder sb = new StringBuilder();
        if (type != null) {
            if ("wifi".equalsIgnoreCase(type)) {
                String ssid = wifiSsidOnly();
                sb.append("Wi-Fi");
                if (ssid != null) sb.append(" · ").append(ssid);
                if (ip != null) {
                    sb.append(" · ").append(ip);
                    return sb.toString();
                }
                if (wifi != null) return wifi;
                return sb.toString();
            }
            sb.append("ethernet".equalsIgnoreCase(type) ? "Ethernet" : type);
            if (ip != null) sb.append(" · ").append(ip);
        }
        if (wifi != null) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append(wifi);
        }
        return sb.length() > 0 ? sb.toString() : "lan";
    }

    /** SSID conectado (quando o Android permite ler), ou null. */
    private String wifiSsidOnly() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return null;
            WifiInfo wi = wm.getConnectionInfo();
            if (wi == null || wi.getSSID() == null) return null;
            String ssid = wi.getSSID().replace("\"", "");
            if (ssid.isEmpty() || ssid.equals("<unknown ssid>")) return null;
            return ssid;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** "Wi-Fi · SSID · IP" se houver Wi-Fi conectado; senao null. */
    private String wifiConnectionLabel() {
        String ssid = null;
        String sip = null;
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getSSID() != null) {
                    ssid = wi.getSSID().replace("\"", "");
                    if (ssid.isEmpty() || ssid.equals("<unknown ssid>")) ssid = null;
                }
            }
        } catch (Exception ignored) {
        }
        // IP do wlan0 via NetworkInterface (nao depende de permissao de localizacao)
        try {
            java.util.Enumeration<java.net.NetworkInterface> nis =
                    java.net.NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                java.net.NetworkInterface ni = nis.nextElement();
                String name = ni.getName();
                if (name == null || !name.startsWith("wlan")) continue;
                java.util.Enumeration<java.net.InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    java.net.InetAddress a = addrs.nextElement();
                    if (a instanceof java.net.Inet4Address && !a.isLoopbackAddress()) {
                        sip = a.getHostAddress();
                        break;
                    }
                }
                if (sip != null) break;
            }
        } catch (Exception ignored) {
        }
        if (ssid == null && sip == null) return null;
        StringBuilder sb = new StringBuilder("Wi-Fi");
        if (ssid != null) sb.append(" · ").append(ssid);
        if (sip != null) sb.append(" · ").append(sip);
        return sb.toString();
    }

    /** Botao "modo desenvolvedor": liga Opcoes do desenvolvedor, depuracao USB e
     * ADB em rede (porta 5555) em um clique. Tenta root (su) e, se nao houver,
     * grava Settings.Global direto (precisa WRITE_SECURE_SETTINGS).
     */
    private boolean enableDeveloperMode() {
        return DevMode.enable(getApplicationContext());
    }

    /** Abre as configuracoes do Android (botao "Android Conf"). */
    private void openAndroidSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.resolveActivity(getPackageManager()) != null) {
                startActivity(i);
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "android settings (ACTION_SETTINGS): " + e);
        }
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage("com.android.tv.settings");
            if (launch == null) {
                launch = getPackageManager().getLaunchIntentForPackage("com.android.settings");
            }
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "android settings (launch): " + e);
        }
        Toast.makeText(this, R.string.settings_android_conf_fail, Toast.LENGTH_SHORT).show();
    }

    private void pickVinheta(final RadioService svc, final String period, final TextView valView) {
        List<Track> sorted = new ArrayList<Track>(svc.libraryTracks());
        Collections.sort(sorted, new Comparator<Track>() {
            @Override
            public int compare(Track a, Track b) {
                boolean va = foldText(a.folder).contains("vinheta");
                boolean vb = foldText(b.folder).contains("vinheta");
                if (va != vb) return va ? -1 : 1;
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        final String[] labels = new String[sorted.size() + 1];
        labels[0] = getString(R.string.settings_vinheta_no_jingle);
        for (int i = 0; i < sorted.size(); i++) {
            Track t = sorted.get(i);
            labels[i + 1] = t.title + (t.folder.isEmpty() ? "" : "  —  " + t.folder);
        }
        String cur = svc.timeVinheta(period);
        int checked = -1;
        if (cur != null && !cur.isEmpty()) {
            for (int i = 0; i < sorted.size(); i++) {
                if (sorted.get(i).id.equals(cur)) {
                    checked = i + 1;
                    break;
                }
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_vinheta_chooser)
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            svc.setTimeVinheta(period, "");
                            valView.setText(R.string.settings_vinheta_none);
                        } else {
                            Track t = sorted.get(which - 1);
                            svc.setTimeVinheta(period, t.id);
                            valView.setText(t.title);
                        }
                        d.dismiss();
                    }
                })
                .setNegativeButton(R.string.settings_close, null)
                .show();
    }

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
            String qrPayload = st.qrUrl != null ? st.qrUrl : st.url;
            if (!qrPayload.equals(lastQrUrl)) {
                try {
                    Bitmap bmp = QrUtil.encode(qrPayload, 640);
                    qrImage.setImageBitmap(bmp);
                    lastQrUrl = qrPayload;
                } catch (WriterException e) {
                    Log.w(TAG, "qr", e);
                }
            }
            qrImage.setVisibility(View.VISIBLE);
            qrOffline.setVisibility(View.GONE);
            qrUrl.setText(st.url);
            if (st.authEnabled && st.authUser != null && st.authPass != null
                    && !st.authUser.isEmpty() && !st.authPass.isEmpty()) {
                qrCreds.setText(getString(R.string.qr_creds, st.authUser, st.authPass));
                qrCreds.setVisibility(View.VISIBLE);
            } else {
                qrCreds.setVisibility(View.GONE);
            }
        } else {
            if (lastQrUrl != null) {
                qrImage.setImageBitmap(null);
                lastQrUrl = null;
            }
            qrImage.setVisibility(View.GONE);
            qrOffline.setVisibility(View.VISIBLE);
            qrUrl.setText(R.string.waiting_network);
            qrCreds.setVisibility(View.GONE);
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
