package io.whowrites.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.whowrites.app.core.CoreHost
import io.whowrites.core.JsonRpcCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * "Bu kişiyi sustur" notification action (DESIGN §4): sets a `log` rule for
 * the sender (scoped to the group when it came from a group) and removes the
 * notification. Undo lives in the Contacts screen.
 */
class MuteReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_MUTE = "io.whowrites.app.action.MUTE"
        const val EXTRA_KEY = "key"
        const val EXTRA_CONTACT = "contactId"
        const val EXTRA_GROUP = "groupId"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_MUTE) return
        val contact = intent.getStringExtra(EXTRA_CONTACT) ?: return
        val group = intent.getStringExtra(EXTRA_GROUP).orEmpty()
        val key = intent.getStringExtra(EXTRA_KEY)
        val pending = goAsync()
        scope.launch {
            try {
                CoreHost.ensureStarted(context)
                val params = buildJsonObject {
                    put("groupId", group)
                    put("contactId", contact)
                    put("mode", "log")
                    put("vip", false)
                }
                val codec = JsonRpcCodec()
                val response = CoreHost.callRaw(codec.encodeRequest(System.nanoTime(), "rules.set", params))
                if (response.contains("\"error\"")) Log.w("WhoWritesMute", "rules.set failed: $response")
                if (key != null) AndroidNotifier(context.applicationContext).dismiss(key)
            } finally {
                pending.finish()
            }
        }
    }
}
