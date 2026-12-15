package br.com.psdurco.localradiofun;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.util.Log;

/**
 * Turns Wi-Fi off so the device can work on the Ethernet cable alone.
 *
 * Android 10 (API 29) removed the ability for regular apps to toggle Wi-Fi:
 * WifiManager.setWifiEnabled() always returns false there. On those versions
 * this class reports STATUS_BLOCKED and the UI tells the user to turn Wi-Fi
 * off manually (or the setup script does it over adb: `svc wifi disable`).
 * On Android 9 and older the call works and is repeated whenever the Wi-Fi
 * radio is switched on again while the "cable only" option is enabled.
 */
public final class WifiOff {
    private static final String TAG = "LRF-Wifi";
    public static final String STATUS_NONE = "none";
    public static final String STATUS_OFF = "off";
    public static final String STATUS_ON = "on";
    public static final String STATUS_BLOCKED = "blocked";
    public static final String STATUS_FAILED = "failed";

    private WifiOff() {
    }

    private static WifiManager wm(Context ctx) {
        try {
            WifiManager w = (WifiManager) ctx.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (w == null) return null;
            // aparelhos sem Wi-Fi (ex.: TV Box só com Ethernet)
            if (!ctx.getPackageManager().hasSystemFeature(
                    android.content.pm.PackageManager.FEATURE_WIFI)) {
                return null;
            }
            return w;
        } catch (Exception e) {
            return null;
        }
    }

    /** true se o aparelho tem Wi-Fi. */
    public static boolean hasWifi(Context ctx) {
        return wm(ctx) != null;
    }

    /** Estado do Wi-Fi: TRUE/FALSE, ou null quando o aparelho nao tem Wi-Fi. */
    public static Boolean isEnabled(Context ctx) {
        WifiManager w = wm(ctx);
        if (w == null) return null;
        try {
            return w.isWifiEnabled();
        } catch (Exception e) {
            return null;
        }
    }

    /** Android 9 e anteriores permitem que apps desliguem o Wi-Fi; 10+ nao. */
    public static boolean canToggle() {
        return Build.VERSION.SDK_INT < 29;
    }

    /** Tenta desligar o Wi-Fi. Retorna o status resultante. */
    @SuppressWarnings("deprecation")
    public static String disable(Context ctx) {
        WifiManager w = wm(ctx);
        if (w == null) return STATUS_NONE;
        try {
            if (!w.isWifiEnabled()) return STATUS_OFF;
            if (Build.VERSION.SDK_INT >= 29) {
                Log.i(TAG, "Android 10+ nao permite desligar o Wi-Fi pelo app");
                return STATUS_BLOCKED;
            }
            boolean ok = w.setWifiEnabled(false);
            Log.i(TAG, "Wi-Fi desligando (setWifiEnabled=" + ok + ")");
            return ok ? STATUS_OFF : STATUS_FAILED;
        } catch (SecurityException e) {
            Log.w(TAG, "SecurityException ao desligar Wi-Fi", e);
            return STATUS_FAILED;
        }
    }
}
