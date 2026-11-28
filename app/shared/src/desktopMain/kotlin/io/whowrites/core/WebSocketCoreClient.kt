package io.whowrites.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/**
 * Desktop [CoreClient] implementation using Ktor CIO WebSockets (`ws://127.0.0.1:<port>/rpc`).
 *
 * Reads port/token from `api.json`, launches `whowritesd` via [DaemonLauncher] if not running,
 * authenticates as the first message (`auth`), correlates JSON-RPC requests/responses, publishes
 * push events, and reconnects with exponential backoff (0.5s -> 10s).
 */
class WebSocketCoreClient(
    private val daemonLauncher: DaemonLauncher = DaemonLauncher(),
    private val codec: JsonRpcCodec = JsonRpcCodec(),
    private val initialBackoffMs: Long = 500L,
    private val maxBackoffMs: Long = 10_000L,
    private val daemonStartTimeoutMs: Long = DaemonLauncher.DEFAULT_START_TIMEOUT_MS,
    private val authTimeoutMs: Long = 5_000L,
    autoConnect: Boolean = true,
) : CoreClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = HttpClient(CIO) {
        install(WebSockets)
    }

    private val _events = MutableSharedFlow<CoreEvent>(extraBufferCapacity = 64)
    override val events: SharedFlow<CoreEvent> = _events.asSharedFlow()

    private val _connection = MutableStateFlow<ClientConnection>(ClientConnection.Connecting)
    override val connection: StateFlow<ClientConnection> = _connection.asStateFlow()

    private val registry = RpcCallRegistry(startId = 1L)
    private val sendMutex = Mutex()
    private val sessionLock = Mutex()

    @Volatile
    private var activeSession: DefaultClientWebSocketSession? = null

    @Volatile
    private var closed = false

    private var connectionJob: Job? = null

    init {
        if (autoConnect) {
            connect()
        }
    }

    /**
     * Starts or restarts the background connection loop (e.g. after [ClientConnection.Failed]).
     */
    fun connect() {
        if (closed) return
        connectionJob?.cancel()
        connectionJob = scope.launch {
            runConnectionLoop()
        }
    }

    override fun reconnect() {
        if (!closed && _connection.value !is ClientConnection.Connected) {
            connect()
        }
    }

    override suspend fun <T> call(
        method: String,
        params: JsonElement?,
        deserializer: DeserializationStrategy<T>,
    ): T {
        val session = activeSession
            ?: throw RpcException(-32000, "Not connected to core daemon.")

        val (id, deferred) = registry.register()
        val payload = codec.encodeRequest(id = id, method = method, params = params)

        try {
            sendMutex.withLock {
                session.send(Frame.Text(payload))
            }
        } catch (e: CancellationException) {
            registry.remove(id)
            throw e
        } catch (e: Throwable) {
            registry.remove(id)
            throw RpcException(-32000, "Failed to send RPC request '$method': ${e.message}")
        }

        val resultElement = try {
            deferred.await()
        } catch (e: CancellationException) {
            registry.remove(id)
            throw e
        }

        return codec.decodeResult(resultElement, deserializer)
    }

    override fun close() {
        if (closed) return
        closed = true
        connectionJob?.cancel()
        val sessionToClose = activeSession
        activeSession = null
        scope.launch {
            registry.failAll(IOException("Core client closed."))
            runCatching {
                sessionToClose?.close(CloseReason(CloseReason.Codes.NORMAL, "client closed"))
            }
            httpClient.close()
            scope.cancel()
        }
    }

    private suspend fun runConnectionLoop() {
        var backoffMs = initialBackoffMs
        var hasEverConnected = false

        while (scope.isActive && !closed) {
            _connection.value = ClientConnection.Connecting

            val config = try {
                resolveConfig()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!hasEverConnected) {
                    _connection.value = ClientConnection.Failed(
                        e.message ?: "Failed to connect to core daemon.",
                    )
                    return
                }
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(maxBackoffMs)
                continue
            }

            try {
                connectAndServe(config) {
                    hasEverConnected = true
                    backoffMs = initialBackoffMs
                    _connection.value = ClientConnection.Connected
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthRejectedException) {
                _connection.value = ClientConnection.Failed(e.message ?: "Authentication rejected.")
                return
            } catch (e: Exception) {
                if (!hasEverConnected) {
                    // First connection failed even after reading config; try ensuring daemon once
                    val launched = runCatching {
                        daemonLauncher.ensureDaemonRunning(daemonStartTimeoutMs)
                    }
                    if (launched.isFailure) {
                        _connection.value = ClientConnection.Failed(
                            launched.exceptionOrNull()?.message
                                ?: e.message
                                ?: "Failed to connect to core daemon.",
                        )
                        return
                    }
                }
            } finally {
                clearActiveSession(IOException("Connection to core daemon lost."))
            }

            if (closed) break
            _connection.value = ClientConnection.Connecting
            delay(backoffMs)
            backoffMs = (backoffMs * 2L).coerceAtMost(maxBackoffMs)
        }
    }

    private suspend fun resolveConfig(): ApiConnectionConfig {
        val existing = daemonLauncher.readApiConfig()
        if (existing != null && daemonLauncher.isPortReachable(existing.port)) {
            return existing
        }
        return daemonLauncher.ensureDaemonRunning(daemonStartTimeoutMs)
    }

    private suspend fun connectAndServe(
        config: ApiConnectionConfig,
        onAuthenticated: () -> Unit,
    ) {
        val url = "ws://127.0.0.1:${config.port}/rpc"
        val session = httpClient.webSocketSession(urlString = url)

        try {
            authenticate(session, config.token)

            sessionLock.withLock {
                activeSession = session
            }
            onAuthenticated()

            for (frame in session.incoming) {
                if (frame is Frame.Text) {
                    handleIncomingText(frame.readText())
                }
            }
        } finally {
            runCatching { session.close() }
        }
    }

    private suspend fun authenticate(
        session: DefaultClientWebSocketSession,
        token: String,
    ) {
        val authPayload = codec.encodeRequest(
            id = 0L,
            method = "auth",
            params = buildJsonObject { put("token", token) },
        )
        session.send(Frame.Text(authPayload))

        withTimeout(authTimeoutMs) {
            for (frame in session.incoming) {
                if (frame !is Frame.Text) continue
                when (val incoming = codec.decodeIncoming(frame.readText())) {
                    is RpcIncoming.Response -> {
                        if (incoming.id == 0L) return@withTimeout
                    }
                    is RpcIncoming.ErrorResponse -> {
                        throw AuthRejectedException(
                            "Core authentication failed (${incoming.code}): ${incoming.message}",
                        )
                    }
                    is RpcIncoming.Notification -> {
                        codec.decodeEvent(incoming.method, incoming.params)?.let { _events.tryEmit(it) }
                    }
                }
            }
            throw AuthRejectedException("WebSocket closed before authentication completed.")
        }
    }

    private suspend fun handleIncomingText(raw: String) {
        val incoming = try {
            codec.decodeIncoming(raw)
        } catch (_: RpcException) {
            return
        }

        when (incoming) {
            is RpcIncoming.Response -> {
                registry.complete(incoming.id, incoming.result)
            }
            is RpcIncoming.ErrorResponse -> {
                val id = incoming.id ?: return
                registry.completeError(
                    id,
                    RpcException(incoming.code, incoming.message, incoming.data),
                )
            }
            is RpcIncoming.Notification -> {
                val event = runCatching {
                    codec.decodeEvent(incoming.method, incoming.params)
                }.getOrNull()
                if (event != null) {
                    _events.emit(event)
                }
            }
        }
    }

    private suspend fun clearActiveSession(cause: Throwable) {
        sessionLock.withLock {
            activeSession = null
        }
        registry.failAll(cause)
    }

    private class AuthRejectedException(message: String) : Exception(message)
}
