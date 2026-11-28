package io.whowrites.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the listener after reboot and after an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> CoreService.start(context)
        }
    }
}
