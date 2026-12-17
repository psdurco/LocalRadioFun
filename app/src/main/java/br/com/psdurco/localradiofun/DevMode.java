package br.com.psdurco.localradiofun;

import android.content.Context;
import android.provider.Settings;
import android.util.Log;

/**
 * Modo desenvolvedor em um clique: Opcoes do desenvolvedor, depuracao USB,
 * ADB em rede (porta 5555) e tela sempre ligada. Usa root (su) quando existe
 * e cai para Settings.Global (WRITE_SECURE_SETTINGS) quando nao ha root.
 * A escolha fica salva em prefs ("dev_mode_enabled") para ser reaplicada no
 * boot pelo RadioService (o adbd do TX9 nao le persist.adb.tcp.port sozinho).
 */
public final class DevMode {
    private static final String TAG = "LRF-Dev";
    public static final String PREFS = "lrf";
    public static final String PREF_ENABLED = "dev_mode_enabled";

    private DevMode() {
    }

    public static boolean isEnabled(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(PREF_ENABLED, false);
    }

    /** Salva o modo dev e aplica agora. */
    public static boolean enable(Context ctx) {
        boolean ok = applyNow(ctx);
        if (ok) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(PREF_ENABLED, true).apply();
        }
        return ok;
    }

    /** Aplica as configuracoes de modo desenvolvedor imediatamente. */
    public static boolean applyNow(Context ctx) {
        String script = "settings put global development_settings_enabled 1; "
                + "settings put global adb_enabled 1; "
                + "settings put global stay_on_while_plugged_in 3; "
                + "setprop persist.sys.usb.config mtp,adb; "
                + "setprop sys.usb.config mtp,adb; "
                + "setprop persist.adb.tcp.port 5555; "
                + "setprop service.adb.tcp.port 5555; "
                + "stop adbd >/dev/null 2>&1; sleep 1; start adbd >/dev/null 2>&1; true";
        if (runRoot(script)) return true;
        try {
            Settings.Global.putInt(ctx.getContentResolver(), "development_settings_enabled", 1);
            Settings.Global.putInt(ctx.getContentResolver(), "adb_enabled", 1);
            Settings.Global.putInt(ctx.getContentResolver(), "stay_on_while_plugged_in", 3);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "dev mode: " + t);
            return false;
        }
    }

    /** Reaplica o LRF como HOME padrao (o firmware do TX9 volta ao tvlauncher no boot). */
    public static boolean enforceHome(Context ctx) {
        String pkg = ctx.getPackageName();
        String script = "cmd package set-home-activity --user 0 " + pkg + "/" + pkg + ".MainActivity; "
                + "cmd role add-role-holder --user 0 android.app.role.HOME " + pkg + "; true";
        boolean ok = runRoot(script);
        Log.i(TAG, "enforceHome: " + ok);
        return ok;
    }

    private static boolean runRoot(String script) {
        String[][] variants = new String[][]{
                {"su", "0", "sh", "-c", script},
                {"su", "-c", script}
        };
        for (String[] cmd : variants) {
            Process p = null;
            try {
                p = Runtime.getRuntime().exec(cmd);
                int code = p.waitFor();
                if (code == 0) return true;
            } catch (Exception e) {
                Log.w(TAG, "su falhou (" + cmd[0] + "): " + e);
            } finally {
                if (p != null) p.destroy();
            }
        }
        return false;
    }
}
