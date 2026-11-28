package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.core.RpcException
import io.whowrites.model.ChatSummary
import io.whowrites.model.ContactStats
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.util.stripJidDomain
import io.whowrites.util.systemNowMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ContactDetailUiState(
    val contactId: String = "",
    val chat: ChatSummary? = null,
    val stats: ContactStats? = null,
    val rule: Rule? = null,
    /** Effective default mode (settings) shown when the contact has no rule of its own. */
    val defaultMode: String = RuleMode.ALL,
    val sessions: List<Session> = emptyList(),
    val nextBefore: Long? = null,
    val nextBeforeId: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSavingRule: Boolean = false,
    val openedFromGroup: Boolean = false,
    val error: String? = null,
    val nowMs: Long = 0L,
) {
    /** Mode highlighted in the selector: own rule, otherwise the default. */
    val effectiveMode: String
        get() = rule?.mode ?: defaultMode

    val vip: Boolean
        get() = rule?.vip == true
}

/** Person detail (DESIGN v2.1 §D). Groups use [GroupPulseViewModel]. */
class ContactDetailViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    ruleEditor: RuleEditor? = null,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    val rules: RuleEditor = ruleEditor ?: RuleEditor(api = api, scope = vmScope)
    val rulesState: StateFlow<RuleStoreState> = rules.state

    private val _uiState = MutableStateFlow(ContactDetailUiState(nowMs = clock()))
    val uiState: StateFlow<ContactDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var tickerJob: Job? = null
    private var lastRuleError: String? = null

    init {
        vmScope.launch {
            api.connection.collect { conn ->
                when (conn) {
                    is ClientConnection.Connected -> {
                        val state = _uiState.value
                        if (state.contactId.isNotBlank() && (state.error != null || (state.stats == null && !state.isLoading))) {
                            _uiState.update { it.copy(error = null) }
                            reload()
                        } else if (state.error != null) {
                            _uiState.update { it.copy(error = null) }
                        }
                    }
                    is ClientConnection.Connecting -> {
                        _uiState.update { it.copy(error = null) }
                    }
                    is ClientConnection.Failed -> {
                        if (_uiState.value.contactId.isNotBlank()) {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    error = connectionFailureMessage("ContactDetailViewModel", conn.reason),
                                )
                            }
                        }
                    }
                }
            }
        }
        vmScope.launch {
            api.events.collect { event ->
                if (event is CoreEvent.SessionUpsert) {
                    handleSessionUpsert(event.session)
                }
            }
        }
        vmScope.launch {
            rules.state.collect { store ->
                syncFromRuleStore(store)
            }
        }
    }

    /**
     * Loads [contactId]. When [summary] is provided (e.g. from the Sohbetler list card), it is
     * shown immediately and then refreshed from `chats.get` (single source of truth in core).
     */
    fun load(
        contactId: String,
        summary: ChatSummary? = null,
        openedFromGroup: Boolean = false,
    ) {
        if (contactId.isBlank()) return
        loadJob?.cancel()
        loadJob = vmScope.launch {
            val initialStore = rules.state.value
            val initialRule = initialStore.rulesByKey[RuleKey(groupId = "", contactId = contactId)]
            _uiState.update {
                val immediateChat = summary ?: it.chat?.takeIf { c -> c.id == contactId }
                it.copy(
                    contactId = contactId,
                    chat = immediateChat,
                    rule = if (initialStore.isLoaded) initialRule else immediateChat?.mode?.let { m ->
                        Rule(groupId = "", contactId = contactId, mode = m, vip = immediateChat.vip)
                    },
                    defaultMode = initialStore.settings.defaultDmMode,
                    openedFromGroup = openedFromGroup,
                    isLoading = true,
                    error = null,
                    nowMs = clock(),
                )
            }
            safeCall {
                val chat = fetchChatSummary(contactId, summary)
                val stats = api.statsContact(contactId)
                rules.refresh(throwOnError = false, refreshSettings = true)
                val sessionsRes = api.sessionsList(chatId = contactId, limit = PAGE_SIZE)

                val store = rules.state.value
                val key = RuleKey(groupId = "", contactId = contactId)
                val rule = store.rulesByKey[key]
                val effectiveRule = if (store.isLoaded || key in store.pendingKeys) {
                    rule
                } else {
                    chat.mode?.takeIf { it.isNotBlank() }?.let { m ->
                        Rule(groupId = "", contactId = contactId, mode = m, vip = chat.vip)
                    }
                }
                val defaultMode = store.settings.defaultDmMode

                _uiState.update {
                    it.copy(
                        contactId = contactId,
                        chat = chat.copy(
                            mode = effectiveRule?.mode,
                            vip = effectiveRule?.vip == true,
                        ),
                        stats = stats,
                        rule = effectiveRule,
                        defaultMode = defaultMode,
                        openedFromGroup = openedFromGroup,
                        sessions = sessionsRes.items.sortedByDescending { s -> s.startedAt },
                        nextBefore = sessionsRes.nextBefore,
                        nextBeforeId = sessionsRes.nextBeforeId,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
                syncTicker()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, error = err.userFacingError("ContactDetailViewModel", "load"))
                }
            }
        }
    }

    fun reload() {
        load(
            contactId = _uiState.value.contactId,
            summary = _uiState.value.chat,
            openedFromGroup = _uiState.value.openedFromGroup,
        )
    }

    private suspend fun fetchChatSummary(contactId: String, fallback: ChatSummary?): ChatSummary {
        return safeCall { api.chatsGet(contactId) }.getOrElse { err ->
            if (err is RpcException && err.code == METHOD_NOT_FOUND) {
                fallback ?: ChatSummary(id = contactId, title = stripJidDomain(contactId))
            } else {
                logCoreError("ContactDetailViewModel", "chats.get", err)
                fallback ?: throw err
            }
        }
    }

    fun loadMoreSessions() {
        val state = _uiState.value
        val cursor = state.nextBefore ?: return
        if (state.isLoading || state.isLoadingMore || state.contactId.isBlank()) return

        vmScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            safeCall {
                api.sessionsList(
                    chatId = state.contactId,
                    before = cursor,
                    beforeId = state.nextBeforeId,
                    limit = PAGE_SIZE,
                )
            }.onSuccess { res ->
                _uiState.update { current ->
                    val existing = current.sessions.mapTo(HashSet()) { it.id }
                    val merged = (current.sessions + res.items.filter { it.id !in existing })
                        .sortedByDescending { it.startedAt }
                    current.copy(
                        sessions = merged,
                        nextBefore = res.nextBefore,
                        nextBeforeId = res.nextBeforeId,
                        isLoadingMore = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoadingMore = false, error = err.userFacingError("ContactDetailViewModel", "sessions.list"))
                }
            }
        }
    }

    fun setMode(mode: String) {
        val contactId = _uiState.value.contactId
        if (contactId.isBlank()) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.setMode(groupId = "", contactId = contactId, mode = mode)
        }
    }

    fun setVip(vip: Boolean) {
        val contactId = _uiState.value.contactId
        if (contactId.isBlank()) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.setVip(groupId = "", contactId = contactId, vip = vip, isGroupChat = false)
        }
    }

    /** "Varsayılana dön": removes the contact's own rule. */
    fun clearRule() {
        val contactId = _uiState.value.contactId
        if (contactId.isBlank()) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.clear(groupId = "", contactId = contactId)
        }
    }

    private fun syncFromRuleStore(store: RuleStoreState) {
        val contactId = _uiState.value.contactId
        if (contactId.isBlank()) {
            _uiState.update { it.copy(defaultMode = store.settings.defaultDmMode) }
            return
        }
        val key = RuleKey(groupId = "", contactId = contactId)
        val hasRuleUpdate = store.isLoaded || key in store.pendingKeys || key in store.rulesByKey
        val ruleFromStore = store.rulesByKey[key]
        val previousRuleError = lastRuleError
        lastRuleError = store.error
        _uiState.update { current ->
            val nextRule = if (hasRuleUpdate) ruleFromStore else current.rule
            current.copy(
                rule = nextRule,
                defaultMode = store.settings.defaultDmMode,
                chat = current.chat?.let { c ->
                    if (hasRuleUpdate) {
                        c.copy(mode = nextRule?.mode, vip = nextRule?.vip == true)
                    } else {
                        c
                    }
                },
                error = store.error ?: current.error.takeUnless { it != null && it == previousRuleError },
            )
        }
    }

    fun deleteSession(sessionId: String) {
        vmScope.launch {
            safeCall {
                api.sessionsDelete(ids = listOf(sessionId))
            }.onSuccess {
                _uiState.update { state ->
                    state.copy(sessions = state.sessions.filterNot { it.id == sessionId }, error = null)
                }
                refreshStats()
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.userFacingError("ContactDetailViewModel", "sessions.delete")) }
            }
        }
    }

    private fun refreshStats() {
        val id = _uiState.value.contactId
        if (id.isBlank()) return
        vmScope.launch {
            safeCall { api.statsContact(id) }
                .onSuccess { stats -> _uiState.update { it.copy(stats = stats) } }
                .onFailure { err -> logCoreError("ContactDetailViewModel", "stats.contact", err) }
        }
    }

    private fun handleSessionUpsert(session: Session) {
        val state = _uiState.value
        if (state.contactId.isBlank() || session.isGroup || session.chatId != state.contactId) return

        _uiState.update { current ->
            val updated = (current.sessions.filterNot { it.id == session.id } + session)
                .sortedByDescending { it.startedAt }
            current.copy(sessions = updated, nowMs = clock())
        }
        syncTicker()
        refreshStats()
    }

    private fun syncTicker() {
        if (_uiState.value.sessions.none { it.isOpen }) {
            tickerJob?.cancel()
            tickerJob = null
            return
        }
        if (tickerJob?.isActive == true) return
        tickerJob = vmScope.launch {
            while (isActive) {
                delay(1_000L)
                _uiState.update { it.copy(nowMs = clock()) }
                if (_uiState.value.sessions.none { it.isOpen }) break
            }
        }
    }

    companion object {
        const val PAGE_SIZE = 50
        private const val METHOD_NOT_FOUND = -32601
    }
}
