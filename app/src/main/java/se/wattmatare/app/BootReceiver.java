package se.wattmatare.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts measuring again after a reboot or an update, if it was on. */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        if (Meter.get(c).enabled()) MeterService.start(c);
    }
}
