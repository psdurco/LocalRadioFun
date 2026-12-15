package br.com.psdurco.localradiofun;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import android.Manifest;

/**
 * Desliga o Bluetooth do aparelho. A LRF roda ao lado de um transmissor de FM
 * de baixa potencia: o Bluetooth e desligado para nao interferir/sujar o
 * ambiente e para ninguem conectar nada por perto.
 */
public final class BluetoothOff {
    private static final String TAG = "LRF-Bluetooth";
    public static final String STATUS_NONE = "none";
    public static final String STATUS_OFF = "off";
    public static final String STATUS_ON = "on";
    public static final String STATUS_NO_PERM = "noperm";

    private BluetoothOff() {
    }

    private static BluetoothAdapter adapter(Context ctx) {
        try {
            BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
            return bm == null ? null : bm.getAdapter();
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean hasPermission(Context ctx) {
        if (Build.VERSION.SDK_INT >= 31) {
            return ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /** Estado atual: "none" (nao existe), "off", "on" ou "noperm". */
    public static String status(Context ctx) {
        BluetoothAdapter a = adapter(ctx);
        if (a == null) return STATUS_NONE;
        if (!hasPermission(ctx)) return STATUS_NO_PERM;
        try {
            return a.isEnabled() ? STATUS_ON : STATUS_OFF;
        } catch (SecurityException e) {
            return STATUS_NO_PERM;
        }
    }

    /** Tenta desligar. Retorna o status resultante ("off" quando ja estava desligado). */
    @SuppressWarnings("deprecation")
    public static String disable(Context ctx) {
        BluetoothAdapter a = adapter(ctx);
        if (a == null) {
            Log.i(TAG, "aparelho sem Bluetooth");
            return STATUS_NONE;
        }
        if (!hasPermission(ctx)) {
            Log.w(TAG, "sem permissao BLUETOOTH_CONNECT");
            return STATUS_NO_PERM;
        }
        try {
            if (!a.isEnabled()) return STATUS_OFF;
            boolean ok = a.disable();
            Log.i(TAG, "Bluetooth desligando (disable=" + ok + ")");
            return ok ? STATUS_OFF : STATUS_ON;
        } catch (SecurityException e) {
            Log.w(TAG, "SecurityException ao desligar Bluetooth", e);
            return STATUS_NO_PERM;
        }
    }
}
