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

enum class AppTab(val route: String) {
    FEED("feed"),
    CHATS("chats"),
    SETTINGS("settings"),
    ;

    companion object {
        fun fromRoute(route: String?): AppTab? = entries.firstOrNull { it.route == route }
    }
}

sealed interface TabNavPlan {
    data object Stay : TabNavPlan
    data object PopToChats : TabNavPlan
    data class Navigate(
        val route: String,
        val popUpToRoute: String,
        val saveState: Boolean = true,
        val launchSingleTop: Boolean = true,
        val restoreState: Boolean = true,
    ) : TabNavPlan
}

fun planTopTabNavigation(
    target: AppTab,
    currentRoute: String?,
    startDestination: String = AppTab.FEED.route,
    contactDetailRoute: String = "contact/{id}",
): TabNavPlan {
    if (currentRoute == target.route) return TabNavPlan.Stay
    if (currentRoute == contactDetailRoute && target == AppTab.CHATS) {
        return TabNavPlan.PopToChats
    }
    return TabNavPlan.Navigate(
        route = target.route,
        popUpToRoute = startDestination,
        saveState = true,
        launchSingleTop = true,
        restoreState = true,
    )
}

data class AppUiState(
    val connection: ClientConnection = ClientConnection.Connecting,
    val status: Status = Status(),
    val settings: Settings = Settings(),
    val selectedTab: AppTab = AppTab.FEED,
    val dismissOverlaysToken: Int = 0,
    val isReconnecting: Boolean = false,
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
    getPreference: (String) -> String? = { null },
    setPreference: (String, String?) -> Unit = { _, _ -> },
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    val ruleEditor: RuleEditor = RuleEditor(
        api = api,
        scope = vmScope,
        getPreference = getPreference,
        setPreference = setPreference,
    )

    private val _uiState = MutableStateFlow(
        AppUiState(
            connection = api.connection.value,
            nowMs = clock(),
        ),
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private var pauseTickerJob: Job? = null
    private var refreshJob: Job? = null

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
                            is ClientConnection.Failed -> connectionFailureMessage("AppViewModel", conn.reason)
                            is ClientConnection.Connecting,
                            is ClientConnection.Connected,
                            -> null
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
        refreshJob?.cancel()
        refreshJob = vmScope.launch {
            safeCall {
                val status = api.statusGet()
                val settings = safeCall { api.settingsGet() }
                    .onFailure { logCoreError("AppViewModel", "settings.get", it) }
                    .getOrElse { _uiState.value.settings }
                applyStatus(status)
                applySettings(settings)
                ruleEditor.refresh(refreshSettings = false)
                _uiState.update { it.copy(isInitialized = true, error = null) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isInitialized = true,
                        error = err.userFacingError("AppViewModel", "status.get"),
                    )
                }
            }
        }
    }

    fun onSettingsUpdated(settings: Settings) {
        applySettings(settings)
    }

    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                dismissOverlaysToken = it.dismissOverlaysToken + 1,
            )
        }
    }

    fun syncTabForRoute(route: String?) {
        val mapped = AppTab.fromRoute(route) ?: return
        _uiState.update { state ->
            if (state.selectedTab == mapped) state else state.copy(selectedTab = mapped)
        }
    }

    fun dismissOverlays() {
        _uiState.update { it.copy(dismissOverlaysToken = it.dismissOverlaysToken + 1) }
    }

    fun setReconnecting(reconnecting: Boolean) {
        _uiState.update { it.copy(isReconnecting = reconnecting) }
    }

    fun onStatusUpdated(status: Status) {
        applyStatus(status)
    }

    fun resumeNotifications() = setPausedUntil(0L)

    fun pauseFor(durationMs: Long) = setPausedUntil(clock() + durationMs)

    fun pauseUntilTomorrow() = setPausedUntil(tomorrowMidnightMs(clock()))

    private fun setPausedUntil(untilMs: Long) {
        vmScope.launch {
            safeCall {
                api.settingsSet(
                    buildJsonObject {
                        put("pausedUntil", untilMs)
                    },
                )
            }.onSuccess { updated ->
                applySettings(updated)
                _uiState.update { it.copy(error = null) }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.userFacingError("AppViewModel", "settings.set")) }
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
