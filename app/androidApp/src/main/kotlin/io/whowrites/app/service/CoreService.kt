package io.whowrites.app.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.whowrites.app.MainActivity
import io.whowrites.app.R
import io.whowrites.app.core.CoreHost
import io.whowrites.app.core.EmbeddedCoreClient
import io.whowrites.app.notify.AndroidNotifier
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the embedded core alive (ARCHITECTURE §10):
 * START_STICKY, `specialUse` FGS type, network-change reconnects and a quiet
 * ongoing notification with today's counts (DESIGN §4, "servis" row).
 */
class CoreService : Service() {

    companion object {
        private const val TAG = "WhoWritesService"
        private const val FGS_ID = 1001
        private const val SUMMARY_INTERVAL_MS = 60_000L

        private const val NOTIF_STOPPED_ID = 1002
        private const val LIVENESS_OK_MS = 5 * 60_000L
        private const val LIVENESS_RETRY_MS = 60_000L
        private const val DISCONNECT_GRACE_MS = 2 * 60_000L
        private const val WAKELOCK_MS = 20_000L

        /** True while an instance of the service exists in this process. */
        @Volatile
        var isAlive: Boolean = false
            private set

        /** Returns false when the OS refused (background start restriction). */
        fun start(context: Context): Boolean {
            val intent = Intent(context, CoreService::class.java)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException is an IllegalStateException.
                Log.w(TAG, "could not start foreground service now", e)
                false
            } catch (e: SecurityException) {
                Log.w(TAG, "foreground service start refused", e)
                false
            }
        }

        /** Starts the service; if the OS refuses, tells the user so they can open the app. */
        fun startOrNotify(context: Context) {
            if (!start(context)) postStoppedNotification(context)
        }

        private fun postStoppedNotification(context: Context) {
            AndroidNotifier.ensureChannels(context)
            val nm = NotificationManagerCompat.from(context)
            if (!nm.areNotificationsEnabled()) return
            val open = PendingIntent.getActivity(
                context,
                1,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, AndroidNotifier.CHANNEL_WATCHDOG)
                .setSmallIcon(R.drawable.ic_stat_typing)
                .setColor(AndroidNotifier.ACCENT_COFFEE)
                .setContentTitle(context.getString(R.string.stopped_title))
                .setContentText(context.getString(R.string.stopped_text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            try {
                nm.notify(NOTIF_STOPPED_ID, n)
            } catch (_: SecurityException) {
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var summaryJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val api by lazy { CoreApi(EmbeddedCoreClient()) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isAlive = true
        AndroidNotifier.ensureChannels(this)
        goForeground(getString(R.string.service_text_starting))
        CoreHost.ensureStarted(this)
        NotificationManagerCompat.from(this).cancel(NOTIF_STOPPED_ID)
        registerNetworkCallback()
        startSummaryUpdates()
        startLivenessChecks()
        Watchdog.schedule(this)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiped from recents: some OEMs kill the process right after this; come back at once.
        ServiceRestarter.schedule(this, 1_000L)
        super.onTaskRemoved(rootIntent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CoreHost.ensureStarted(this)
        return START_STICKY
    }

    override fun onDestroy() {
        isAlive = false
        // Unexpected destroy (not a user stop): ask to be brought back.
        ServiceRestarter.schedule(this, 3_000L)
        summaryJob?.cancel()
        networkCallback?.let {
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground(text: String) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, FGS_ID, buildServiceNotification(text), type)
    }

    private fun buildServiceNotification(text: String) =
        NotificationCompat.Builder(this, AndroidNotifier.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_typing)
            .setColor(AndroidNotifier.ACCENT_COFFEE)
            .setContentTitle(getString(R.string.service_title))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()

    private fun startSummaryUpdates() {
        summaryJob = scope.launch {
            // Refresh promptly when a session closes, and at least once a minute.
            launch {
                CoreHost.events
                    .filter { it is CoreEvent.SessionUpsert || it is CoreEvent.StatusChanged }
                    .collect { refreshSummary() }
            }
            while (isActive) {
                refreshSummary()
                delay(SUMMARY_INTERVAL_MS)
            }
        }
    }

    private suspend fun refreshSummary() {
        if (!CoreHost.isRunning()) return
        val text = runCatching {
            val status = api.statusGet()
            if (status.conn != "connected") {
                getString(R.string.service_text_not_connected)
            } else {
                val today = api.statsOverview().today
                getString(R.string.service_text_summary, today.total, today.ghost)
            }
        }.getOrElse { getString(R.string.service_text_listening) }
        val nm = getSystemService(android.app.NotificationManager::class.java)
        runCatching { nm.notify(FGS_ID, buildServiceNotification(text)) }
    }

    /**
     * Every 5 min (every minute while down) verify the core is connected; if it stayed
     * disconnected for over 2 min while the network is up, kick a reconnect.
     */
    private fun startLivenessChecks() {
        scope.launch {
            var downSince = 0L
            while (isActive) {
                var next = LIVENESS_OK_MS
                if (!CoreHost.isRunning()) {
                    CoreHost.ensureStarted(this@CoreService)
                    next = LIVENESS_RETRY_MS
                } else {
                    val conn = runCatching { api.statusGet().conn }.getOrNull()
                    val needsLink = conn == null || conn == "connecting" || conn == "disconnected"
                    if (!needsLink) {
                        downSince = 0L
                    } else {
                        next = LIVENESS_RETRY_MS
                        val now = SystemClock.elapsedRealtime()
                        if (downSince == 0L) downSince = now
                        if (now - downSince > DISCONNECT_GRACE_MS && networkAvailable()) {
                            reconnectWithWakeLock()
                            downSince = now
                        }
                    }
                }
                delay(next)
            }
        }
    }

    private fun networkAvailable(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun reconnectWithWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        val lock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "whowrites:reconnect")
        // Timed acquire: released automatically even if we are killed mid-reconnect.
        runCatching { lock?.acquire(WAKELOCK_MS) }
        Log.i(TAG, "core disconnected > 2 min with network up; reconnecting")
        CoreHost.networkChanged()
        scope.launch {
            delay(10_000L)
            runCatching { if (lock?.isHeld == true) lock.release() }
        }
    }

    private fun registerNetworkCallback() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var lastNetwork: Network? = null

            override fun onAvailable(network: Network) {
                if (lastNetwork != null && lastNetwork != network) CoreHost.networkChanged()
                lastNetwork = network
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) && lastNetwork != network) {
                    lastNetwork = network
                    CoreHost.networkChanged()
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
            .onSuccess { networkCallback = callback }
            .onFailure { Log.w(TAG, "network callback unavailable", it) }
    }
}
