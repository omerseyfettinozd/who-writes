package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.Contact
import io.whowrites.model.QuietHours
import io.whowrites.model.Rule
import io.whowrites.model.Settings
import io.whowrites.model.Timing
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

data class RulesUiState(
    val settings: Settings = Settings(),
    val rules: List<Rule> = emptyList(),
    val contactsById: Map<String, Contact> = emptyMap(),
    val nowMs: Long = 0L,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
) {
    val isPaused: Boolean
        get() = settings.pausedUntil > nowMs

    val remainingPauseMs: Long
        get() = (settings.pausedUntil - nowMs).coerceAtLeast(0L)
}

class RulesViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    private val onSettingsUpdated: (Settings) -> Unit = {},
    private val json: Json = JsonRpcCodec.DefaultJson,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope

    private val _uiState = MutableStateFlow(RulesUiState(nowMs = clock()))
    val uiState: StateFlow<RulesUiState> = _uiState.asStateFlow()

    private var pauseTickerJob: Job? = null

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
                if (event is CoreEvent.ContactsChanged) {
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        vmScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val settings = api.settingsGet()
                val rules = api.rulesList().items
                val contacts = runCatching { api.contactsList(kind = "all", limit = 2000).items }
                    .getOrDefault(emptyList())
                val now = clock()
                _uiState.update {
                    it.copy(
                        settings = settings,
                        rules = rules,
                        contactsById = contacts.associateBy { c -> c.id },
                        nowMs = now,
                        isLoading = false,
                        error = null,
                    )
                }
                onSettingsUpdated(settings)
                syncPauseTicker(settings.pausedUntil, now)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.message ?: "Failed to load rules")
                }
            }
        }
    }

    fun setDefaultDmMode(mode: String) {
        patchSettings(buildJsonObject { put("defaultDmMode", mode) })
    }

    fun setDefaultGroupMode(mode: String) {
        patchSettings(buildJsonObject { put("defaultGroupMode", mode) })
    }

    fun setContactRulesApplyInGroups(enabled: Boolean) {
        patchSettings(buildJsonObject { put("contactRulesApplyInGroups", enabled) })
    }

    fun updateQuietHours(quietHours: QuietHours) {
        patchSettings(
            buildJsonObject {
                put("quietHours", json.encodeToJsonElement(QuietHours.serializer(), quietHours))
            },
        )
    }

    fun pauseFor(durationMs: Long) {
        val target = clock() + durationMs
        patchSettings(buildJsonObject { put("pausedUntil", target) })
    }

    fun pauseUntilTomorrow() {
        val target = tomorrowMidnightMs(clock())
        patchSettings(buildJsonObject { put("pausedUntil", target) })
    }

    fun resumePause() {
        patchSettings(buildJsonObject { put("pausedUntil", 0L) })
    }

    fun setRateLimit(limit: Int) {
        val clamped = limit.coerceIn(1, 20)
        patchSettings(buildJsonObject { put("rateLimitPer10Min", clamped) })
    }

    fun setNotifyAudio(enabled: Boolean) {
        patchSettings(buildJsonObject { put("notifyAudio", enabled) })
    }

    fun updateTiming(timing: Timing) {
        patchSettings(
            buildJsonObject {
                put("timing", json.encodeToJsonElement(Timing.serializer(), timing))
            },
        )
    }

    fun resetTimingDefaults() {
        updateTiming(Timing())
    }

    fun deleteRule(ruleId: String) {
        vmScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            try {
                api.rulesDelete(ruleId)
                _uiState.update { state ->
                    state.copy(
                        rules = state.rules.filterNot { it.id == ruleId },
                        isSaving = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, error = e.message ?: "rules.delete failed")
                }
            }
        }
    }

    private fun patchSettings(patch: JsonObject) {
        vmScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            try {
                val updated = api.settingsSet(patch)
                val now = clock()
                _uiState.update {
                    it.copy(settings = updated, nowMs = now, isSaving = false, error = null)
                }
                onSettingsUpdated(updated)
                syncPauseTicker(updated.pausedUntil, now)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, error = e.message ?: "settings.set failed")
                }
            }
        }
    }

    private fun syncPauseTicker(pausedUntil: Long, nowMs: Long) {
        pauseTickerJob?.cancel()
        if (pausedUntil <= nowMs) {
            pauseTickerJob = null
            return
        }
        pauseTickerJob = vmScope.launch {
            while (isActive) {
                delay(15_000L)
                val now = clock()
                _uiState.update { it.copy(nowMs = now) }
                if (now >= _uiState.value.settings.pausedUntil) break
            }
        }
    }
}
