package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.ChatSummary
import io.whowrites.util.systemNowMs
import kotlinx.coroutines.CoroutineScope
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
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    private val rules = RuleEditor(api)

    private val _uiState = MutableStateFlow(ChatsUiState(nowMs = clock()))
    val uiState: StateFlow<ChatsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var eventRefreshJob: Job? = null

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
    }

    private fun refreshCounts() {
        vmScope.launch {
            val people = runCatching {
                api.chatsList(kind = ChatsSegment.PEOPLE.kind, activeOnly = true, limit = 1, offset = 0).total
            }.getOrNull()
            val groups = runCatching {
                api.chatsList(kind = ChatsSegment.GROUPS.kind, activeOnly = true, limit = 1, offset = 0).total
            }.getOrNull()
            _uiState.update {
                it.copy(
                    activePeopleCount = people ?: it.activePeopleCount,
                    activeGroupCount = groups ?: it.activeGroupCount,
                )
            }
        }
    }

    private fun loadFirstPage() {
        loadJob?.cancel()
        val state = _uiState.value
        loadJob = vmScope.launch {
            _uiState.update { it.copy(isLoading = true, isLoadingMore = false, error = null) }
            try {
                val res = api.chatsList(
                    kind = state.segment.kind,
                    activeOnly = state.activeOnly,
                    query = state.query.trim().ifEmpty { null },
                    limit = PAGE_SIZE,
                    offset = 0,
                )
                _uiState.update {
                    it.copy(
                        items = res.items,
                        total = res.total,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.message ?: "chats.list failed")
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
            try {
                val res = api.chatsList(
                    kind = state.segment.kind,
                    activeOnly = state.activeOnly,
                    query = state.query.trim().ifEmpty { null },
                    limit = PAGE_SIZE,
                    offset = state.items.size,
                )
                _uiState.update { current ->
                    if (loadJob !== generation) {
                        current.copy(isLoadingMore = false)
                    } else {
                        val seen = current.items.mapTo(HashSet()) { it.id }
                        current.copy(
                            items = current.items + res.items.filter { it.id !in seen },
                            total = res.total,
                            isLoadingMore = false,
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoadingMore = false, error = e.message ?: "chats.list failed")
                }
            }
        }
    }

    fun setMode(chat: ChatSummary, mode: String) {
        vmScope.launch {
            try {
                val saved = if (chat.isGroup) {
                    rules.setMode(groupId = chat.id, contactId = "", mode = mode)
                } else {
                    rules.setMode(groupId = "", contactId = chat.id, mode = mode)
                }
                patchItem(chat.id) { it.copy(mode = saved.mode, vip = if (chat.isGroup) it.vip else saved.vip) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "rules.set failed") }
            }
        }
    }

    fun clearMode(chat: ChatSummary) {
        vmScope.launch {
            try {
                if (chat.isGroup) {
                    rules.clear(groupId = chat.id, contactId = "")
                } else {
                    rules.clear(groupId = "", contactId = chat.id)
                }
                patchItem(chat.id) { it.copy(mode = null, vip = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "rules.delete failed") }
            }
        }
    }

    fun toggleVip(chat: ChatSummary) {
        if (chat.isGroup) return
        vmScope.launch {
            try {
                val saved = rules.setVip(groupId = "", contactId = chat.id, vip = !chat.vip, isGroupChat = false)
                patchItem(chat.id) { it.copy(mode = saved.mode, vip = saved.vip) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "rules.set failed") }
            }
        }
    }

    private fun patchItem(id: String, transform: (ChatSummary) -> ChatSummary) {
        _uiState.update { state ->
            state.copy(items = state.items.map { if (it.id == id) transform(it) else it })
        }
    }

    companion object {
        const val PAGE_SIZE = 50
        const val SEARCH_DEBOUNCE_MS = 300L
        const val EVENT_REFRESH_MS = 800L
    }
}
