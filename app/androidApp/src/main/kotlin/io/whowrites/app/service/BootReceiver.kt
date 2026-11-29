package io.whowrites.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager

/**
 * Restarts the listener after reboot / unlock / update / unsuspend, including the
 * vendor "quick boot" broadcasts (HTC, Huawei, Honor, Xiaomi use these).
 * Direct-boot aware so LOCKED_BOOT_COMPLETED is delivered; the core's data lives in
 * credential-protected storage, so the service is only started once the user is unlocked.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val unlocked = app.getSystemService(UserManager::class.java)?.isUserUnlocked != false
        if (!unlocked) return // ACTION_USER_UNLOCKED / BOOT_COMPLETED will follow.
        CoreService.startOrNotify(app)
        Watchdog.schedule(app)
    }
}
