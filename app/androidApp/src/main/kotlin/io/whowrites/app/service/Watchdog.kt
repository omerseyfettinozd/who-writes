package io.whowrites.app.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import io.whowrites.app.core.CoreHost
import java.util.concurrent.TimeUnit

/** WorkManager safety net: every 15 min (and once on app start) make sure the listener is alive. */
class WatchdogWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val app = applicationContext
        if (!CoreService.isAlive || !CoreHost.isRunning()) {
            CoreService.startOrNotify(app)
        }
        return Result.success()
    }
}

object Watchdog {
    private const val PERIODIC = "ww-watchdog"
    private const val ONCE = "ww-watchdog-once"

    fun schedule(context: Context) {
        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val request = PeriodicWorkRequestBuilder<WatchdogWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.NONE)
            .build()
        wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** One-shot check, run on every app start. */
    fun runOnce(context: Context) {
        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        wm.enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WatchdogWorker>().build())
    }
}
