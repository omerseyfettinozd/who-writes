package io.whowrites.core

import io.whowrites.model.ChatSummary
import io.whowrites.model.ChatsResult
import io.whowrites.model.Contact
import io.whowrites.model.ContactStats
import io.whowrites.model.DeleteResult
import io.whowrites.model.ExportResult
import io.whowrites.model.GroupPulse
import io.whowrites.model.ListResult
import io.whowrites.model.OkResult
import io.whowrites.model.Overview
import io.whowrites.model.Rule
import io.whowrites.model.Session
import io.whowrites.model.Settings
import io.whowrites.model.Status
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/**
 * Type-safe wrapper over [CoreClient] covering every method in ARCHITECTURE §9.1.
 */
class CoreApi(
    private val client: CoreClient,
    private val json: Json = JsonRpcCodec.DefaultJson,
) {
    val events: SharedFlow<CoreEvent> get() = client.events
    val connection: StateFlow<ClientConnection> get() = client.connection

    suspend fun statusGet(): Status =
        client.call("status.get", null, Status.serializer())

    suspend fun pairStart(method: String, phone: String? = null): OkResult {
        val params = buildJsonObject {
            put("method", method)
            if (!phone.isNullOrBlank()) {
                put("phone", phone)
            }
        }
        return client.call("pair.start", params, OkResult.serializer())
    }

    suspend fun pairStartQr(): OkResult = pairStart(method = "qr")

    suspend fun pairStartCode(phone: String): OkResult = pairStart(method = "code", phone = phone)

    suspend fun pairCancel(): OkResult =
        client.call("pair.cancel", null, OkResult.serializer())

    suspend fun accountLogout(): OkResult =
        client.call("account.logout", null, OkResult.serializer())

    suspend fun sessionsList(
        filter: String? = null,
        query: String? = null,
        chatId: String? = null,
        senderId: String? = null,
        before: Long? = null,
        beforeId: String? = null,
        limit: Int? = null,
    ): ListResult<Session> {
        val params = buildJsonObject {
            if (filter != null) put("filter", filter)
            if (query != null) put("query", query)
            if (chatId != null) put("chatId", chatId)
            if (senderId != null) put("senderId", senderId)
            if (before != null) put("before", before)
            if (beforeId != null) put("beforeId", beforeId)
            if (limit != null) put("limit", limit)
        }
        return client.call(
            method = "sessions.list",
            params = params.takeIf { it.isNotEmpty() },
            deserializer = ListResult.serializer(Session.serializer()),
        )
    }

    suspend fun sessionsDelete(
        ids: List<String>? = null,
        all: Boolean? = null,
    ): DeleteResult {
        val params = buildJsonObject {
            if (ids != null) {
                put("ids", JsonArray(ids.map { JsonPrimitive(it) }))
            }
            if (all != null) put("all", all)
        }
        return client.call("sessions.delete", params, DeleteResult.serializer())
    }

    suspend fun statsOverview(sinceMs: Long? = null): Overview {
        val params = sinceMs?.let { buildJsonObject { put("sinceMs", it) } }
        return client.call("stats.overview", params, Overview.serializer())
    }

    suspend fun statsContact(id: String): ContactStats {
        val params = buildJsonObject { put("id", id) }
        return client.call("stats.contact", params, ContactStats.serializer())
    }

    suspend fun contactsList(
        query: String? = null,
        kind: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): ListResult<Contact> {
        val params = buildJsonObject {
            if (query != null) put("query", query)
            if (kind != null) put("kind", kind)
            if (limit != null) put("limit", limit)
            if (offset != null) put("offset", offset)
        }
        return client.call(
            method = "contacts.list",
            params = params.takeIf { it.isNotEmpty() },
            deserializer = ListResult.serializer(Contact.serializer()),
        )
    }

    /** `chats.list` (ARCHITECTURE §9.4): rehber kartları, son etkinliğe göre sıralı. */
    suspend fun chatsList(
        kind: String,
        activeOnly: Boolean = true,
        query: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): ChatsResult {
        val params = buildJsonObject {
            put("kind", kind)
            put("activeOnly", activeOnly)
            if (!query.isNullOrBlank()) put("query", query)
            if (limit != null) put("limit", limit)
            if (offset != null) put("offset", offset)
        }
        return client.call("chats.list", params, ChatsResult.serializer())
    }

    /** `chats.get` (ARCHITECTURE §9.4): tek sohbet/kişi kimlik özeti. */
    suspend fun chatsGet(id: String): ChatSummary {
        val params = buildJsonObject { put("id", id) }
        return client.call("chats.get", params, ChatSummary.serializer())
    }

    /** `groups.pulse` (ARCHITECTURE §9.4): Grup Nabzı. */
    suspend fun groupsPulse(groupId: String): GroupPulse {
        val params = buildJsonObject { put("groupId", groupId) }
        return client.call("groups.pulse", params, GroupPulse.serializer())
    }

    suspend fun groupsParticipants(groupId: String): ListResult<Contact> {
        val params = buildJsonObject { put("groupId", groupId) }
        return client.call(
            method = "groups.participants",
            params = params,
            deserializer = ListResult.serializer(Contact.serializer()),
        )
    }

    suspend fun rulesList(): ListResult<Rule> =
        client.call("rules.list", null, ListResult.serializer(Rule.serializer()))

    suspend fun rulesSet(rule: Rule): Rule {
        val params = json.encodeToJsonElement(Rule.serializer(), rule)
        return client.call("rules.set", params, Rule.serializer())
    }

    suspend fun rulesDelete(id: String): OkResult {
        val params = buildJsonObject { put("id", id) }
        return client.call("rules.delete", params, OkResult.serializer())
    }

    suspend fun settingsGet(): Settings =
        client.call("settings.get", null, Settings.serializer())

    suspend fun settingsSet(patch: JsonObject): Settings =
        client.call("settings.set", patch, Settings.serializer())

    suspend fun notifyTest(kind: String): OkResult {
        val params = buildJsonObject { put("kind", kind) }
        return client.call("notify.test", params, OkResult.serializer())
    }

    suspend fun dataExport(format: String): ExportResult {
        val params = buildJsonObject { put("format", format) }
        return client.call("data.export", params, ExportResult.serializer())
    }

    fun close() = client.close()
}
