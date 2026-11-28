package io.whowrites.app.core

import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreClient
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import io.whowrites.core.RpcException
import io.whowrites.core.RpcIncoming
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import java.util.concurrent.atomic.AtomicLong

/**
 * [CoreClient] over the in-process Go core: same JSON-RPC envelope as the
 * desktop WebSocket transport, but delivered through `Wwmobile.call`.
 */
class EmbeddedCoreClient : CoreClient {
    private val codec = JsonRpcCodec()
    private val ids = AtomicLong(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val events: SharedFlow<CoreEvent> = CoreHost.events

    override val connection: StateFlow<ClientConnection> =
        combine(CoreHost.running, CoreHost.startError) { running, error ->
            when {
                running -> ClientConnection.Connected
                error != null -> ClientConnection.Failed(error)
                else -> ClientConnection.Connecting
            }
        }.stateIn(scope, SharingStarted.Eagerly, ClientConnection.Connecting)

    override suspend fun <T> call(
        method: String,
        params: JsonElement?,
        deserializer: DeserializationStrategy<T>,
    ): T {
        val id = ids.getAndIncrement()
        val request = codec.encodeRequest(id, method, params)
        val raw = withContext(Dispatchers.IO) { CoreHost.callRaw(request) }
        return when (val incoming = codec.decodeIncoming(raw)) {
            is RpcIncoming.Response -> codec.decodeResult(incoming.result, deserializer)
            is RpcIncoming.ErrorResponse -> throw RpcException(incoming.code, incoming.message, incoming.data)
            is RpcIncoming.Notification -> throw RpcException(-32603, "unexpected notification as response")
        }
    }

    override fun close() {
        scope.cancel()
    }
}
