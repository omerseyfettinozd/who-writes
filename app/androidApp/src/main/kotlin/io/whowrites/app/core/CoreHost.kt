package io.whowrites.app.core

import android.content.Context
import android.util.Log
import io.whowrites.app.BuildConfig
import io.whowrites.app.notify.AndroidNotifier
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import io.whowrites.core.RpcIncoming
import io.whowrites.core.wwmobile.EventSink
import io.whowrites.core.wwmobile.Logger
import io.whowrites.core.wwmobile.Wwmobile
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.TimeZone

/**
 * Process-wide owner of the embedded Go core (ARCHITECTURE §3.1, Android row).
 *
 * The core runs inside the app process; [io.whowrites.app.service.CoreService]
 * keeps that process alive. Every core event is decoded once here and:
 *  - `notify.show` / `notify.dismiss` go straight to [AndroidNotifier], so OS
 *    notifications work even when no UI is open;
 *  - everything is re-published on [events] for the UI ([EmbeddedCoreClient]).
 */
object CoreHost {
    private const val TAG = "WhoWritesCore"

    private val codec = JsonRpcCodec()
    private val _events = MutableSharedFlow<CoreEvent>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<CoreEvent> = _events.asSharedFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _startError = MutableStateFlow<String?>(null)
    val startError: StateFlow<String?> = _startError.asStateFlow()

    @Volatile
    private var notifier: AndroidNotifier? = null

    val uiClient: EmbeddedCoreClient by lazy { EmbeddedCoreClient() }

    private val lock = Any()

    /** Starts the core once per process. Safe to call repeatedly from any thread. */
    fun ensureStarted(context: Context) {
        synchronized(lock) {
            val app = context.applicationContext
            if (notifier == null) notifier = AndroidNotifier(app)
            if (Wwmobile.isRunning()) {
                _running.value = true
                return
            }
            val dataDir = File(app.filesDir, "core").apply { mkdirs() }
            Wwmobile.setLogger(GoLogger)
            Wwmobile.setTimeZone(TimeZone.getDefault().id)
            try {
                Wwmobile.start(dataDir.absolutePath, Sink, BuildConfig.VERSION_NAME)
                _running.value = true
                _startError.value = null
                Log.i(TAG, "core started in ${dataDir.absolutePath}")
            } catch (e: Exception) {
                _running.value = false
                _startError.value = e.message ?: e.toString()
                Log.e(TAG, "core failed to start", e)
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            Wwmobile.stop()
            _running.value = false
        }
    }

    fun isRunning(): Boolean = Wwmobile.isRunning()

    fun networkChanged() {
        if (Wwmobile.isRunning()) Wwmobile.networkChanged()
    }

    /** Raw JSON-RPC round trip. Blocking: call from a background dispatcher. */
    fun callRaw(requestJson: String): String = Wwmobile.call(requestJson)

    private object Sink : EventSink {
        override fun onEvent(json: String) {
            val incoming = try {
                codec.decodeIncoming(json)
            } catch (e: Exception) {
                Log.w(TAG, "undecodable core event", e)
                return
            }
            if (incoming !is RpcIncoming.Notification) return
            val event = try {
                codec.decodeEvent(incoming.method, incoming.params)
            } catch (e: Exception) {
                Log.w(TAG, "bad payload for ${incoming.method}", e)
                null
            } ?: return

            when (event) {
                is CoreEvent.NotifyShow -> notifier?.show(event.notification)
                is CoreEvent.NotifyDismiss -> notifier?.dismiss(event.key)
                else -> Unit
            }
            _events.tryEmit(event)
        }
    }

    private object GoLogger : Logger {
        override fun log(level: String, msg: String) {
            when (level.lowercase()) {
                "error" -> Log.e(TAG, msg)
                "warn", "warning" -> Log.w(TAG, msg)
                "debug" -> Log.d(TAG, msg)
                else -> Log.i(TAG, msg)
            }
        }
    }
}
