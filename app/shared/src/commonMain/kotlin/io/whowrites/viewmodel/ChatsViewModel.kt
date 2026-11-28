package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.ChatSummary
import io.whowrites.util.systemNowMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChatsSegment(val kind: String) {
    PEOPLE("contact"),
    GROUPS("group"),
}

data class ChatsUiState(
    val segment: ChatsSegment = ChatsSegment.PEOPLE,
    val activeOnly: Boolean = true,
    val query: String = "",
    val items: List<ChatSummary> = emptyList(),
    val total: Int = 0,
    val activePeopleCount: Int = 0,
    val activeGroupCount: Int = 0,
    val selectedChatId: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val nowMs: Long = 0L,
) {
    val hasMore: Boolean
        get() = items.size < total
}

/** Sohbetler (Rehber) screen state: `chats.list` with segment, "Yalnız yazanlar", search, paging. */
class ChatsViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    ruleEditor: RuleEditor? = null,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    val rules: RuleEditor = ruleEditor ?: RuleEditor(api = api, scope = vmScope)
    val rulesState: StateFlow<RuleStoreState> = rules.state

    private val _uiState = MutableStateFlow(ChatsUiState(nowMs = clock()))
    val uiState: StateFlow<ChatsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var countsJob: Job? = null
    private var searchJob: Job? = null
    private var eventRefreshJob: Job? = null

    init {
        observeConnection()
        observeEvents()
        observeRules()
    }

    private fun observeRules() {
        vmScope.launch {
            rules.state.collect { store ->
                _uiState.update { state ->
                    if (state.items.isEmpty()) {
                        state
                    } else {
                        state.copy(items = state.items.map { it.withRuleStore(store) })
                    }
                }
            }
        }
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
                                error = connectionFailureMessage("ChatsViewModel", conn.reason),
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
                when (event) {
                    is CoreEvent.ContactsChanged, is CoreEvent.SessionUpsert -> scheduleEventRefresh()
                    else -> Unit
                }
            }
        }
    }

    private fun scheduleEventRefresh() {
        eventRefreshJob?.cancel()
        eventRefreshJob = vmScope.launch {
            delay(EVENT_REFRESH_MS)
            refresh()
        }
    }

    fun setSegment(segment: ChatsSegment) {
        if (_uiState.value.segment == segment) return
        _uiState.update { it.copy(segment = segment, items = emptyList(), total = 0) }
        loadFirstPage()
    }

    fun setActiveOnly(activeOnly: Boolean) {
        if (_uiState.value.activeOnly == activeOnly) return
        _uiState.update { it.copy(activeOnly = activeOnly, items = emptyList(), total = 0) }
        loadFirstPage()
        refreshCounts()
    }

    fun setQuery(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = vmScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            loadFirstPage()
        }
    }

    fun selectChat(chatId: String?) {
        _uiState.update { it.copy(selectedChatId = chatId) }
    }

    fun refresh() {
        loadFirstPage()
        refreshCounts()
        vmScope.launch { rules.refreshIfNeeded() }
    }

    private fun refreshCounts() {
        val activeOnly = _uiState.value.activeOnly
        countsJob?.cancel()
        countsJob = vmScope.launch {
            val people = safeCall {
                api.chatsList(kind = ChatsSegment.PEOPLE.kind, activeOnly = activeOnly, limit = 1, offset = 0).total
            }.onFailure { logCoreError("ChatsViewModel", "chats.list.peopleCount", it) }.getOrNull()
            val groups = safeCall {
                api.chatsList(kind = ChatsSegment.GROUPS.kind, activeOnly = activeOnly, limit = 1, offset = 0).total
            }.onFailure { logCoreError("ChatsViewModel", "chats.list.groupsCount", it) }.getOrNull()
            _uiState.update { state ->
                if (state.activeOnly != activeOnly) {
                    state
                } else {
                    state.copy(
                        activePeopleCount = people ?: state.activePeopleCount,
                        activeGroupCount = groups ?: state.activeGroupCount,
                    )
                }
            }
        }
    }

    private fun loadFirstPage() {
        loadJob?.cancel()
        val state = _uiState.value
        loadJob = vmScope.launch {
            _uiState.update { it.copy(isLoading = true, isLoadingMore = false, error = null) }
            safeCall {
                api.chatsList(
                    kind = state.segment.kind,
                    activeOnly = state.activeOnly,
                    query = state.query.trim().ifEmpty { null },
                    limit = PAGE_SIZE,
                    offset = 0,
                )
            }.onSuccess { res ->
                val store = rules.state.value
                _uiState.update {
                    it.copy(
                        items = res.items.map { item -> item.withRuleStore(store) },
                        total = res.total,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, error = err.userFacingError("ChatsViewModel", "chats.list"))
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (!state.hasMore || state.isLoading || state.isLoadingMore) return
        val generation = loadJob
        vmScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            safeCall {
                api.chatsList(
                    kind = state.segment.kind,
                    activeOnly = state.activeOnly,
                    query = state.query.trim().ifEmpty { null },
                    limit = PAGE_SIZE,
                    offset = state.items.size,
                )
            }.onSuccess { res ->
                val store = rules.state.value
                _uiState.update { current ->
                    if (loadJob !== generation) {
                        current.copy(isLoadingMore = false)
                    } else {
                        val seen = current.items.mapTo(HashSet()) { it.id }
                        val incoming = res.items.filter { it.id !in seen }.map { it.withRuleStore(store) }
                        current.copy(
                            items = current.items + incoming,
                            total = res.total,
                            isLoadingMore = false,
                            error = null,
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoadingMore = false, error = err.userFacingError("ChatsViewModel", "chats.list.more"))
                }
            }
        }
    }

    fun setMode(chat: ChatSummary, mode: String) {
        val groupId = if (chat.isGroup) chat.id else ""
        val contactId = if (chat.isGroup) "" else chat.id
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.setMode(groupId = groupId, contactId = contactId, mode = mode)
        }
    }

    fun clearMode(chat: ChatSummary) {
        val groupId = if (chat.isGroup) chat.id else ""
        val contactId = if (chat.isGroup) "" else chat.id
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.clear(groupId = groupId, contactId = contactId)
        }
    }

    fun toggleVip(chat: ChatSummary) {
        if (chat.isGroup) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.toggleVip(groupId = "", contactId = chat.id, isGroupChat = false)
        }
    }

    private fun ChatSummary.withRuleStore(store: RuleStoreState): ChatSummary {
        val key = if (isGroup) RuleKey(groupId = id, contactId = "") else RuleKey(groupId = "", contactId = id)
        val rule = store.rulesByKey[key]
        return when {
            key in store.pendingKeys || store.isLoaded -> {
                copy(mode = rule?.mode, vip = if (isGroup) false else rule?.vip == true)
            }
            rule != null -> {
                copy(mode = rule.mode, vip = if (isGroup) false else rule.vip)
            }
            else -> this
        }
    }

    companion object {
        const val PAGE_SIZE = 50
        const val SEARCH_DEBOUNCE_MS = 300L
        const val EVENT_REFRESH_MS = 800L
    }
}
