package io.whowrites.core

import io.whowrites.model.Me
import io.whowrites.model.Notification
import io.whowrites.model.Session
import io.whowrites.model.Status
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement

/**
 * JSON-RPC error returned by the core API (ARCHITECTURE §9).
 */
class RpcException(
    val code: Int,
    override val message: String,
    val data: JsonElement? = null,
) : Exception("RPC error $code: $message")

sealed interface ClientConnection {
    data object Connecting : ClientConnection
    data object Connected : ClientConnection
    data class Failed(val reason: String) : ClientConnection
}

sealed class CoreEvent {
    data class StatusChanged(val status: Status) : CoreEvent()
    data class PairQr(val code: String) : CoreEvent()
    data class PairCode(val code: String) : CoreEvent()
    data class PairSuccess(val me: Me) : CoreEvent()
    data class SessionUpsert(val session: Session) : CoreEvent()
    data object ContactsChanged : CoreEvent()
    data class NotifyShow(val notification: Notification) : CoreEvent()
    data class NotifyDismiss(val key: String) : CoreEvent()
}

interface CoreClient {
    val events: SharedFlow<CoreEvent>
    val connection: StateFlow<ClientConnection>

    suspend fun <T> call(
        method: String,
        params: JsonElement?,
        deserializer: DeserializationStrategy<T>,
    ): T

    fun reconnect() = Unit

    fun close()
}
