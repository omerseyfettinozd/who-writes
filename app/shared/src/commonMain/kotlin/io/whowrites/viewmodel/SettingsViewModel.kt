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

    init {
        observeConnection()
        observeEvents()
        if (api.connection.value is ClientConnection.Connected) {
            refresh()
        }
    }

    private fun observeConnection() {
        vmScope.launch {
            api.connection.collect { conn ->
                if (conn is ClientConnection.Connected) {
                    refresh()
                } else if (conn is ClientConnection.Failed) {
                    _uiState.update { it.copy(isLoading = false, error = conn.reason) }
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
        vmScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val status = api.statusGet()
                val settings = api.settingsGet()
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
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.message ?: "Failed to load settings")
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
            runCatching { triggerPlatformReconnect() }
            delay(RECONNECT_TRANSITION_MS)
            try {
                val status = api.statusGet()
                val settings = runCatching { api.settingsGet() }.getOrElse { _uiState.value.settings }
                _uiState.update {
                    it.copy(
                        status = status,
                        settings = settings,
                        isReconnecting = false,
                        error = null,
                    )
                }
                onReconnectingChanged(false)
                onStatusUpdated(status)
                onSettingsUpdated(settings)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isReconnecting = false,
                        error = e.message ?: "Reconnect failed",
                    )
                }
                onReconnectingChanged(false)
            }
        }
    }

    fun logout() {
        vmScope.launch {
            _uiState.update { it.copy(isLoggingOut = true, error = null) }
            try {
                api.accountLogout()
                _uiState.update { it.copy(isLoggingOut = false) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoggingOut = false, error = e.message ?: "account.logout failed")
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
            try {
                api.notifyTest(kind)
                _uiState.update { it.copy(testNotificationSent = true) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "notify.test failed") }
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
            try {
                val res = api.dataExport(format)
                _uiState.update { it.copy(isExporting = false, exportResult = res, exportFormat = format) }
            } catch (e: Exception) {
                val msg = e.message ?: "data.export failed"
                _uiState.update {
                    it.copy(isExporting = false, error = msg, exportError = msg)
                }
            }
        }
    }

    fun deleteAllHistory() {
        vmScope.launch {
            _uiState.update { it.copy(isDeleting = true, error = null, deletedCount = null) }
            try {
                val res = api.sessionsDelete(all = true)
                _uiState.update { it.copy(isDeleting = false, deletedCount = res.deleted) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isDeleting = false, error = e.message ?: "sessions.delete failed")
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
            try {
                val updated = api.settingsSet(patch)
                _uiState.update { it.copy(settings = updated) }
                onSettingsUpdated(updated)
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "settings.set failed") }
            }
        }
    }
}
