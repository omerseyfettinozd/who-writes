package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.ConnState
import io.whowrites.model.ExportResult
import io.whowrites.model.Settings
import io.whowrites.model.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class SettingsUiState(
    val status: Status = Status(),
    val settings: Settings = Settings(),
    val isLoading: Boolean = false,
    val isReconnecting: Boolean = false,
    val reconnectTick: Int = 0,
    val isExporting: Boolean = false,
    val isDeleting: Boolean = false,
    val isLoggingOut: Boolean = false,
    val exportResult: ExportResult? = null,
    val exportFormat: String? = null,
    val exportError: String? = null,
    val deletedCount: Int? = null,
    val testNotificationSent: Boolean = false,
    val error: String? = null,
)

class SettingsViewModel(
    private val api: CoreApi,
    private val onSettingsUpdated: (Settings) -> Unit = {},
    private val onStatusUpdated: (Status) -> Unit = {},
    private val onReconnectingChanged: (Boolean) -> Unit = {},
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var refreshJob: kotlinx.coroutines.Job? = null

    init {
        observeConnection()
        observeEvents()
    }

    private fun observeConnection() {
        vmScope.launch {
            api.connection.collect { conn ->
                when (conn) {
                    is ClientConnection.Connected -> {
                        _uiState.update { it.copy(error = null) }
                        refresh()
                    }
                    is ClientConnection.Connecting -> {
                        _uiState.update { it.copy(error = null) }
                    }
                    is ClientConnection.Failed -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                error = connectionFailureMessage("SettingsViewModel", conn.reason),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun observeEvents() {
        vmScope.launch {
            api.events.collect { event ->
                if (event is CoreEvent.StatusChanged) {
                    _uiState.update { it.copy(status = event.status) }
                }
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = vmScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            safeCall {
                val status = api.statusGet()
                val settings = api.settingsGet()
                status to settings
            }.onSuccess { (status, settings) ->
                _uiState.update {
                    it.copy(
                        status = status,
                        settings = settings,
                        isLoading = false,
                        error = null,
                    )
                }
                onStatusUpdated(status)
                onSettingsUpdated(settings)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, error = err.userFacingError("SettingsViewModel", "refresh"))
                }
            }
        }
    }

    fun reconnect(triggerPlatformReconnect: () -> Unit = {}) {
        vmScope.launch {
            _uiState.update {
                it.copy(
                    isReconnecting = true,
                    reconnectTick = it.reconnectTick + 1,
                    status = it.status.copy(conn = ConnState.CONNECTING),
                    error = null,
                )
            }
            onReconnectingChanged(true)
            var notifiedEnd = false
            try {
                safeCall { triggerPlatformReconnect() }
                    .onFailure { logCoreError("SettingsViewModel", "platformReconnect", it) }
                delay(RECONNECT_TRANSITION_MS)
                safeCall {
                    val status = api.statusGet()
                    val settings = safeCall { api.settingsGet() }
                        .onFailure { logCoreError("SettingsViewModel", "settings.get", it) }
                        .getOrElse { _uiState.value.settings }
                    status to settings
                }.onSuccess { (status, settings) ->
                    _uiState.update {
                        it.copy(
                            status = status,
                            settings = settings,
                            isReconnecting = false,
                            error = null,
                        )
                    }
                    notifiedEnd = true
                    onReconnectingChanged(false)
                    onStatusUpdated(status)
                    onSettingsUpdated(settings)
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isReconnecting = false,
                            error = err.userFacingError("SettingsViewModel", "reconnect"),
                        )
                    }
                    notifiedEnd = true
                    onReconnectingChanged(false)
                }
            } finally {
                if (!notifiedEnd) {
                    _uiState.update { it.copy(isReconnecting = false) }
                    onReconnectingChanged(false)
                }
            }
        }
    }

    fun logout() {
        vmScope.launch {
            _uiState.update { it.copy(isLoggingOut = true, error = null) }
            safeCall { api.accountLogout() }
                .onSuccess {
                    _uiState.update { it.copy(isLoggingOut = false, error = null) }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoggingOut = false,
                            error = err.userFacingError("SettingsViewModel", "account.logout"),
                        )
                    }
                }
        }
    }

    fun setSound(enabled: Boolean) {
        patchSettings(buildJsonObject { put("sound", enabled) })
    }

    fun setAutostart(enabled: Boolean) {
        patchSettings(buildJsonObject { put("autostart", enabled) })
    }

    fun setRetentionDays(days: Int) {
        patchSettings(buildJsonObject { put("retentionDays", days) })
    }

    fun sendTestNotification(kind: String) {
        vmScope.launch {
            _uiState.update { it.copy(error = null, testNotificationSent = false) }
            safeCall { api.notifyTest(kind) }
                .onSuccess {
                    _uiState.update { it.copy(testNotificationSent = true, error = null) }
                }.onFailure { err ->
                    _uiState.update { it.copy(error = err.userFacingError("SettingsViewModel", "notify.test")) }
                }
        }
    }

    fun exportData(format: String) {
        vmScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    error = null,
                    exportResult = null,
                    exportFormat = format,
                    exportError = null,
                )
            }
            safeCall { api.dataExport(format) }
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(isExporting = false, exportResult = res, exportFormat = format, error = null)
                    }
                }.onFailure { err ->
                    val msg = err.userFacingError("SettingsViewModel", "data.export")
                    _uiState.update {
                        it.copy(isExporting = false, error = msg, exportError = msg)
                    }
                }
        }
    }

    fun deleteAllHistory() {
        vmScope.launch {
            _uiState.update { it.copy(isDeleting = true, error = null, deletedCount = null) }
            safeCall { api.sessionsDelete(all = true) }
                .onSuccess { res ->
                    _uiState.update { it.copy(isDeleting = false, deletedCount = res.deleted, error = null) }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(isDeleting = false, error = err.userFacingError("SettingsViewModel", "sessions.delete"))
                    }
                }
        }
    }

    fun clearFeedback() {
        _uiState.update {
            it.copy(
                exportResult = null,
                exportFormat = null,
                exportError = null,
                deletedCount = null,
                testNotificationSent = false,
                error = null,
            )
        }
    }

    companion object {
        const val RECONNECT_TRANSITION_MS = 450L
    }

    private fun patchSettings(patch: JsonObject) {
        vmScope.launch {
            _uiState.update { it.copy(error = null) }
            safeCall { api.settingsSet(patch) }
                .onSuccess { updated ->
                    _uiState.update { it.copy(settings = updated, error = null) }
                    onSettingsUpdated(updated)
                }.onFailure { err ->
                    _uiState.update { it.copy(error = err.userFacingError("SettingsViewModel", "settings.set")) }
                }
        }
    }
}
