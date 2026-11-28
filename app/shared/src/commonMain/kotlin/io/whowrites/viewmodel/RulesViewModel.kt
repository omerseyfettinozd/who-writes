package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.QuietHours
import io.whowrites.model.Rule
import io.whowrites.model.Settings
import io.whowrites.model.Timing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

data class RulesUiState(
    val settings: Settings = Settings(),
    val rules: List<Rule> = emptyList(),
    /** chat id -> display title (DESIGN v2.1 §B, produced by the core). */
    val titlesById: Map<String, String> = emptyMap(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
)

class RulesViewModel(
    private val api: CoreApi,
    private val onSettingsUpdated: (Settings) -> Unit = {},
    private val json: Json = JsonRpcCodec.DefaultJson,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope

    private val _uiState = MutableStateFlow(RulesUiState())
    val uiState: StateFlow<RulesUiState> = _uiState.asStateFlow()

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
                _uiState.update {
                    it.copy(
                        settings = settings,
                        rules = rules,
                        isLoading = false,
                        error = null,
                    )
                }
                onSettingsUpdated(settings)
                loadTitles()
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
                _uiState.update {
                    it.copy(settings = updated, isSaving = false, error = null)
                }
                onSettingsUpdated(updated)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, error = e.message ?: "settings.set failed")
                }
            }
        }
    }

    /** Resolves display titles for rule targets via paged `chats.list` (all contacts and groups). */
    private fun loadTitles() {
        vmScope.launch {
            val titles = HashMap<String, String>()
            for (kind in listOf("contact", "group")) {
                runCatching {
                    var offset = 0
                    var pages = 0
                    while (pages < MAX_TITLE_PAGES) {
                        val res = api.chatsList(kind = kind, activeOnly = false, limit = TITLE_PAGE, offset = offset)
                        res.items.forEach { titles[it.id] = it.title }
                        offset += res.items.size
                        pages++
                        if (res.items.isEmpty() || offset >= res.total) break
                    }
                }
            }
            _uiState.update { it.copy(titlesById = titles) }
        }
    }

    companion object {
        private const val TITLE_PAGE = 200
        private const val MAX_TITLE_PAGES = 25
    }
}
