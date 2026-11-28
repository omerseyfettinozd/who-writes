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
import kotlinx.coroutines.CoroutineStart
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
    ruleEditor: RuleEditor? = null,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    val rules: RuleEditor = ruleEditor ?: RuleEditor(api = api, scope = vmScope)

    private val _uiState = MutableStateFlow(RulesUiState())
    val uiState: StateFlow<RulesUiState> = _uiState.asStateFlow()

    private var lastRuleError: String? = null
    private var refreshJob: kotlinx.coroutines.Job? = null

    init {
        observeConnection()
        observeEvents()
        observeRuleStore()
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
                                error = connectionFailureMessage("RulesViewModel", conn.reason),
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
                if (event is CoreEvent.ContactsChanged) {
                    refresh()
                }
            }
        }
    }

    private fun observeRuleStore() {
        vmScope.launch {
            rules.state.collect { store ->
                val list = store.rules
                val previousRuleError = lastRuleError
                lastRuleError = store.error
                _uiState.update { current ->
                    current.copy(
                        settings = store.settings,
                        rules = list,
                        error = store.error ?: current.error.takeUnless { it != null && it == previousRuleError },
                    )
                }
                resolveMissingTitles(list)
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = vmScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            safeCall {
                rules.refresh(throwOnError = true, refreshSettings = true)
            }.onSuccess {
                val store = rules.state.value
                _uiState.update {
                    it.copy(
                        settings = store.settings,
                        rules = store.rules,
                        isLoading = false,
                        error = null,
                    )
                }
                onSettingsUpdated(store.settings)
                loadTitles(store.rules)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, error = err.userFacingError("RulesViewModel", "rules.refresh"))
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
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.deleteById(ruleId)
        }
    }

    private fun patchSettings(patch: JsonObject) {
        vmScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            safeCall {
                api.settingsSet(patch)
            }.onSuccess { updated ->
                rules.updateSettings(updated)
                _uiState.update {
                    it.copy(settings = updated, isSaving = false, error = null)
                }
                onSettingsUpdated(updated)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isSaving = false, error = err.userFacingError("RulesViewModel", "settings.set"))
                }
            }
        }
    }

    /** Resolves display titles for rule targets via paged `chats.list` and `chats.get` for any missing target. */
    private fun loadTitles(currentRules: List<Rule>) {
        vmScope.launch {
            val titles = HashMap<String, String>()
            for (kind in listOf("contact", "group")) {
                safeCall {
                    var offset = 0
                    var pages = 0
                    while (pages < MAX_TITLE_PAGES) {
                        val res = api.chatsList(kind = kind, activeOnly = false, limit = TITLE_PAGE, offset = offset)
                        res.items.forEach { titles[it.id] = it.title }
                        offset += res.items.size
                        pages++
                        if (res.items.isEmpty() || offset >= res.total) break
                    }
                }.onFailure { err ->
                    logCoreError("RulesViewModel", "chats.list.titles", err)
                }
            }
            for (rule in currentRules) {
                for (id in listOf(rule.groupId, rule.contactId)) {
                    if (id.isNotBlank() && id !in titles) {
                        safeCall { api.chatsGet(id) }
                            .onSuccess { titles[id] = it.title }
                            .onFailure { err -> logCoreError("RulesViewModel", "chats.get.title", err) }
                    }
                }
            }
            _uiState.update { it.copy(titlesById = titles) }
        }
    }

    private fun resolveMissingTitles(currentRules: List<Rule>) {
        val known = _uiState.value.titlesById
        val missingIds = currentRules.flatMap { listOf(it.groupId, it.contactId) }
            .filter { it.isNotBlank() && it !in known }
            .distinct()
        if (missingIds.isEmpty()) return
        vmScope.launch {
            val resolved = HashMap<String, String>()
            for (id in missingIds) {
                safeCall { api.chatsGet(id) }
                    .onSuccess { resolved[id] = it.title }
                    .onFailure { err -> logCoreError("RulesViewModel", "chats.get.missingTitle", err) }
            }
            if (resolved.isNotEmpty()) {
                _uiState.update { it.copy(titlesById = it.titlesById + resolved) }
            }
        }
    }

    companion object {
        private const val TITLE_PAGE = 200
        private const val MAX_TITLE_PAGES = 25
    }
}
