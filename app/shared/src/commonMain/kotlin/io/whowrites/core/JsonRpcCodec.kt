package io.whowrites.core

import io.whowrites.model.Me
import io.whowrites.model.Notification
import io.whowrites.model.Session
import io.whowrites.model.Status
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

sealed interface RpcIncoming {
    data class Response(val id: Long, val result: JsonElement) : RpcIncoming
    data class ErrorResponse(
        val id: Long?,
        val code: Int,
        val message: String,
        val data: JsonElement? = null,
    ) : RpcIncoming

    data class Notification(val method: String, val params: JsonElement?) : RpcIncoming
}

@Serializable
private data class CodePayload(val code: String)

@Serializable
private data class PairSuccessPayload(val me: Me)

@Serializable
private data class DismissPayload(val key: String)

/**
 * Pure JSON-RPC 2.0 envelope encoder/decoder and event mapper (ARCHITECTURE §9).
 */
class JsonRpcCodec(
    val json: Json = DefaultJson,
) {
    companion object {
        val DefaultJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

        const val JSON_RPC_VERSION = "2.0"
        const val PARSE_ERROR = -32700
        const val INVALID_REQUEST = -32600
    }

    fun encodeRequest(id: Long, method: String, params: JsonElement? = null): String {
        val envelope = buildJsonObject {
            put("jsonrpc", JSON_RPC_VERSION)
            put("id", id)
            put("method", method)
            if (params != null) {
                put("params", params)
            }
        }
        return json.encodeToString(JsonObject.serializer(), envelope)
    }

    fun decodeIncoming(raw: String): RpcIncoming {
        val root = try {
            json.parseToJsonElement(raw).jsonObject
        } catch (e: Exception) {
            throw RpcException(PARSE_ERROR, "Invalid JSON-RPC payload: ${e.message}")
        }

        val idElement = root["id"]
        val hasId = idElement != null && idElement !is JsonNull
        val id = (idElement as? JsonPrimitive)?.longOrNull

        val errorObj = root["error"]?.let { it as? JsonObject }
        if (errorObj != null) {
            val code = errorObj["code"]?.jsonPrimitive?.intOrNull ?: INVALID_REQUEST
            val message = errorObj["message"]?.jsonPrimitive?.content ?: "Unknown RPC error"
            val data = errorObj["data"]
            return RpcIncoming.ErrorResponse(id = id, code = code, message = message, data = data)
        }

        val method = root["method"]?.jsonPrimitive?.content
        if (method != null && !hasId) {
            return RpcIncoming.Notification(method = method, params = root["params"])
        }

        if (id != null) {
            val result = root["result"] ?: JsonNull
            return RpcIncoming.Response(id = id, result = result)
        }

        throw RpcException(INVALID_REQUEST, "Unrecognized JSON-RPC envelope")
    }

    fun <T> decodeResult(result: JsonElement, deserializer: DeserializationStrategy<T>): T {
        return json.decodeFromJsonElement(deserializer, result)
    }

    fun decodeEvent(method: String, params: JsonElement?): CoreEvent? {
        return when (method) {
            "status.changed" -> {
                val element = params ?: return null
                CoreEvent.StatusChanged(json.decodeFromJsonElement<Status>(element))
            }
            "pair.qr" -> {
                val element = params ?: return null
                CoreEvent.PairQr(json.decodeFromJsonElement<CodePayload>(element).code)
            }
            "pair.code" -> {
                val element = params ?: return null
                CoreEvent.PairCode(json.decodeFromJsonElement<CodePayload>(element).code)
            }
            "pair.success" -> {
                val element = params ?: return null
                CoreEvent.PairSuccess(json.decodeFromJsonElement<PairSuccessPayload>(element).me)
            }
            "session.upsert" -> {
                val element = params ?: return null
                CoreEvent.SessionUpsert(json.decodeFromJsonElement<Session>(element))
            }
            "contacts.changed" -> CoreEvent.ContactsChanged
            "notify.show" -> {
                val element = params ?: return null
                CoreEvent.NotifyShow(json.decodeFromJsonElement<Notification>(element))
            }
            "notify.dismiss" -> {
                val element = params ?: return null
                CoreEvent.NotifyDismiss(json.decodeFromJsonElement<DismissPayload>(element).key)
            }
            else -> null
        }
    }
}

/**
 * Coroutine-safe tracker matching outgoing JSON-RPC request IDs to incoming responses.
 */
class RpcCallRegistry(
    startId: Long = 1L,
) {
    private val mutex = Mutex()
    private var nextId: Long = startId
    private val pending = mutableMapOf<Long, CompletableDeferred<JsonElement>>()

    suspend fun register(): Pair<Long, CompletableDeferred<JsonElement>> = mutex.withLock {
        val id = nextId++
        val deferred = CompletableDeferred<JsonElement>()
        pending[id] = deferred
        id to deferred
    }

    suspend fun remove(id: Long) = mutex.withLock {
        pending.remove(id)
    }

    suspend fun complete(id: Long, result: JsonElement): Boolean {
        val deferred = mutex.withLock { pending.remove(id) } ?: return false
        return deferred.complete(result)
    }

    suspend fun completeError(id: Long, error: RpcException): Boolean {
        val deferred = mutex.withLock { pending.remove(id) } ?: return false
        return deferred.completeExceptionally(error)
    }

    suspend fun failAll(cause: Throwable) {
        val snapshot = mutex.withLock {
            val copy = pending.values.toList()
            pending.clear()
            copy
        }
        snapshot.forEach { it.completeExceptionally(cause) }
    }
}
