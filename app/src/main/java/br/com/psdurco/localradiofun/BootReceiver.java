package br.com.psdurco.localradiofun;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/**
 * Depois do boot: sobe o servico (servidor + player + Bluetooth off) e traz a
 * tela da LRF para frente. Como o app tambem e registrado como launcher (HOME),
 * o sistema o abre automaticamente em aparelhos onde ele e o home padrao.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "LRF-Boot";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        Log.i(TAG, "boot recebido (" + action + ")");
        try {
            Intent svc = new Intent(context, RadioService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(svc);
            } else {
                context.startService(svc);
            }
        } catch (Exception e) {
            Log.w(TAG, "servico no boot", e);
        }
        try {
            Intent act = new Intent(context, MainActivity.class);
            act.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(act);
        } catch (Exception e) {
            Log.w(TAG, "activity no boot", e);
        }
    }
}
