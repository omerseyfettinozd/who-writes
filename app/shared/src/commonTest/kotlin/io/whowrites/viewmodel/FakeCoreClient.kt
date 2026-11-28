package io.whowrites.viewmodel

import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreClient
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

data class RecordedCall(
    val method: String,
    val params: JsonElement?,
)

class FakeCoreClient(
    initialConnection: ClientConnection = ClientConnection.Connected,
    private val json: Json = JsonRpcCodec.DefaultJson,
) : CoreClient {

    private val _events = MutableSharedFlow<CoreEvent>(extraBufferCapacity = 64)
    override val events: SharedFlow<CoreEvent> = _events

    private val _connection = MutableStateFlow(initialConnection)
    override val connection: StateFlow<ClientConnection> = _connection

    val calls = mutableListOf<RecordedCall>()

    private val handlers = mutableMapOf<String, suspend (JsonElement?) -> JsonElement>()

    fun onCall(method: String, handler: suspend (JsonElement?) -> JsonElement) {
        handlers[method] = handler
    }

    suspend fun emit(event: CoreEvent) {
        _events.emit(event)
    }

    fun setConnection(conn: ClientConnection) {
        _connection.value = conn
    }

    override suspend fun <T> call(
        method: String,
        params: JsonElement?,
        deserializer: DeserializationStrategy<T>,
    ): T {
        calls.add(RecordedCall(method, params))
        val handler = handlers[method]
            ?: throw IllegalStateException("No fake handler registered for method: $method")
        val raw = handler(params)
        return json.decodeFromJsonElement(deserializer, raw)
    }

    override fun close() = Unit
}
