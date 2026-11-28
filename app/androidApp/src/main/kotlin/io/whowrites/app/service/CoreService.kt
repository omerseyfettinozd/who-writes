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
import androidx.core.app.ServiceCompat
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

        fun start(context: Context) {
            val intent = Intent(context, CoreService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: IllegalStateException) {
                // Background-start restrictions (e.g. ForegroundServiceStartNotAllowedException);
                // the next UI launch or boot will start it.
                Log.w(TAG, "could not start foreground service now", e)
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
        AndroidNotifier.ensureChannels(this)
        goForeground(getString(R.string.service_text_starting))
        CoreHost.ensureStarted(this)
        registerNetworkCallback()
        startSummaryUpdates()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CoreHost.ensureStarted(this)
        return START_STICKY
    }

    override fun onDestroy() {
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
