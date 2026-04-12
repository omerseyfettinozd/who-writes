package com.yaziyor.bildirim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            // Android doesn't allow starting accessibility services from boot directly
            // by a standard app, it's user-enabled. 
            // But we can trigger the main activity or a background service if needed.
            Log.d("BootReceiver", "Boot completed. Accessibility service should be active if enabled.");
        }
    }
}
