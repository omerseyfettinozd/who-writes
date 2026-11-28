package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.ConnState
import io.whowrites.model.Settings
import io.whowrites.model.Status
import io.whowrites.util.systemNowMs
import io.whowrites.util.tomorrowMidnightMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class AppUiState(
    val connection: ClientConnection = ClientConnection.Connecting,
    val status: Status = Status(),
    val settings: Settings = Settings(),
    val isInitialized: Boolean = false,
    val inOnboarding: Boolean = false,
    val nowMs: Long = 0L,
    val error: String? = null,
) {
    val isPaused: Boolean
        get() = settings.pausedUntil > nowMs

    val remainingPauseMs: Long
        get() = (settings.pausedUntil - nowMs).coerceAtLeast(0L)
}

class AppViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    val ruleEditor: RuleEditor = RuleEditor(api = api, scope = vmScope)

    private val _uiState = MutableStateFlow(
        AppUiState(
            connection = api.connection.value,
            nowMs = clock(),
        ),
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private var pauseTickerJob: Job? = null

    init {
        observeConnection()
        observeEvents()
    }

    private fun observeConnection() {
        vmScope.launch {
            api.connection.collect { conn ->
                _uiState.update { state ->
                    state.copy(
                        connection = conn,
                        error = when (conn) {
                            is ClientConnection.Failed -> conn.reason
                            else -> state.error
                        },
                    )
                }
                if (conn is ClientConnection.Connected) {
                    refresh()
                }
            }
        }
    }

    private fun observeEvents() {
        vmScope.launch {
            api.events.collect { event ->
                when (event) {
                    is CoreEvent.StatusChanged -> applyStatus(event.status)
                    is CoreEvent.PairSuccess -> {
                        _uiState.update { state ->
                            state.copy(
                                status = state.status.copy(
                                    conn = ConnState.CONNECTED,
                                    me = event.me,
                                    lastError = null,
                                ),
                                isInitialized = true,
                            )
                        }
                    }
                    is CoreEvent.ContactsChanged -> {
                        vmScope.launch { ruleEditor.refresh(refreshSettings = false) }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun refresh() {
        vmScope.launch {
            try {
                val status = api.statusGet()
                val settings = runCatching { api.settingsGet() }.getOrElse { _uiState.value.settings }
                applyStatus(status)
                applySettings(settings)
                ruleEditor.refresh(refreshSettings = false)
                _uiState.update { it.copy(isInitialized = true, error = null) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isInitialized = true,
                        error = e.message ?: "status.get failed",
                    )
                }
            }
        }
    }

    fun onSettingsUpdated(settings: Settings) {
        applySettings(settings)
    }

    fun resumeNotifications() = setPausedUntil(0L)

    fun pauseFor(durationMs: Long) = setPausedUntil(clock() + durationMs)

    fun pauseUntilTomorrow() = setPausedUntil(tomorrowMidnightMs(clock()))

    private fun setPausedUntil(untilMs: Long) {
        vmScope.launch {
            try {
                val updated = api.settingsSet(
                    buildJsonObject {
                        put("pausedUntil", untilMs)
                    },
                )
                applySettings(updated)
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }

    fun completeOnboarding() {
        _uiState.update { it.copy(inOnboarding = false) }
        refresh()
    }

    private fun applyStatus(status: Status) {
        _uiState.update { state ->
            val mustOnboard = status.conn == ConnState.UNPAIRED ||
                status.conn == ConnState.LOGGED_OUT ||
                status.conn == ConnState.PAIRING
            // Keep onboarding open if user was mid-onboarding and just paired (to finish privacy/permissions steps).
            val nextInOnboarding = if (mustOnboard) {
                true
            } else {
                state.inOnboarding
            }
            state.copy(
                status = status,
                inOnboarding = nextInOnboarding,
                isInitialized = true,
            )
        }
    }

    private fun applySettings(settings: Settings) {
        val now = clock()
        ruleEditor.updateSettings(settings)
        _uiState.update { it.copy(settings = settings, nowMs = now) }
        updatePauseTicker(settings.pausedUntil, now)
    }

    private fun updatePauseTicker(pausedUntil: Long, nowMs: Long) {
        pauseTickerJob?.cancel()
        if (pausedUntil <= nowMs) {
            pauseTickerJob = null
            return
        }
        pauseTickerJob = vmScope.launch {
            while (isActive) {
                delay(15_000L)
                val current = clock()
                _uiState.update { it.copy(nowMs = current) }
                if (current >= _uiState.value.settings.pausedUntil) {
                    break
                }
            }
        }
    }
}
