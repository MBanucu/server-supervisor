package io.github.mbanucu.serversupervisor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Starts the supervisor foreground service after boot. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Intent s = new Intent(context, SupervisorService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(s);
            } else {
                context.startService(s);
            }
        }
    }
}
