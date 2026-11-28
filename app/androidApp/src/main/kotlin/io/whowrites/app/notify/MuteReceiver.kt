package io.whowrites.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.whowrites.app.AndroidPlatformHooks
import io.whowrites.app.core.CoreHost
import io.whowrites.core.JsonRpcCodec
import io.whowrites.core.RpcIncoming
import io.whowrites.model.ListResult
import io.whowrites.model.Rule
import io.whowrites.viewmodel.RuleEditor
import io.whowrites.viewmodel.RuleKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * "Bu kişiyi sustur" notification action (DESIGN §4): remembers the prior rule state in UI
 * preferences, sets a `log` rule for the sender (scoped to the group when it came from a group),
 * and removes the notification.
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
                val codec = JsonRpcCodec()
                val existingRule = runCatching {
                    val listRaw = CoreHost.callRaw(codec.encodeRequest(System.nanoTime(), "rules.list", null))
                    val incoming = codec.decodeIncoming(listRaw)
                    if (incoming is RpcIncoming.Response) {
                        codec.decodeResult(incoming.result, ListResult.serializer(Rule.serializer()))
                            .items
                            .firstOrNull { it.groupId == group && it.contactId == contact }
                    } else {
                        null
                    }
                }.getOrNull()

                val prefs = context.applicationContext.getSharedPreferences(
                    AndroidPlatformHooks.PREFS_NAME,
                    Context.MODE_PRIVATE,
                )
                val storageKey = RuleKey(groupId = group, contactId = contact).storageKey()
                val updatedMutedJson = RuleEditor.recordMutedPreviousJson(
                    existingRaw = prefs.getString(RuleEditor.PREF_MUTED_PREVIOUS, null),
                    storageKey = storageKey,
                    previousRule = existingRule,
                )
                prefs.edit().putString(RuleEditor.PREF_MUTED_PREVIOUS, updatedMutedJson).commit()

                val params = buildJsonObject {
                    put("groupId", group)
                    put("contactId", contact)
                    put("mode", "log")
                    put("vip", false)
                }
                val response = CoreHost.callRaw(codec.encodeRequest(System.nanoTime(), "rules.set", params))
                if (response.contains("\"error\"")) Log.w("WhoWritesMute", "rules.set failed: $response")
                if (key != null) AndroidNotifier(context.applicationContext).dismiss(key)
            } finally {
                pending.finish()
            }
        }
    }
}
