package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.Overview
import io.whowrites.model.Session
import io.whowrites.model.SessionMedia
import io.whowrites.model.SessionState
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

enum class FeedFilter(val apiValue: String) {
    ALL("all"),
    LIVE("live"),
    GHOST("ghost"),
    SENT("sent"),
    AUDIO("audio"),
    GROUPS("groups"),
}

enum class FeedEmptyState {
    NONE,
    NO_SESSIONS,
    NO_MATCHES,
}

data class FeedUiState(
    val items: List<Session> = emptyList(),
    val liveSessions: List<Session> = emptyList(),
    val filter: FeedFilter = FeedFilter.ALL,
    val query: String = "",
    val overview: Overview? = null,
    val nextBefore: Long? = null,
    val nextBeforeId: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val selectedSessionId: String? = null,
    val showPauseSheet: Boolean = false,
    val ruleTargetSession: Session? = null,
    val nowMs: Long = 0L,
) {
    val selectedSession: Session?
        get() = selectedSessionId?.let { id ->
            items.firstOrNull { it.id == id } ?: liveSessions.firstOrNull { it.id == id }
        }

    val hasActiveFilterOrQuery: Boolean
        get() = filter != FeedFilter.ALL || query.isNotBlank()

    val emptyState: FeedEmptyState
        get() = when {
            isLoading || error != null || items.isNotEmpty() -> FeedEmptyState.NONE
            hasActiveFilterOrQuery -> FeedEmptyState.NO_MATCHES
            else -> FeedEmptyState.NO_SESSIONS
        }
}

class FeedViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    ruleEditor: RuleEditor? = null,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    val rules: RuleEditor = ruleEditor ?: RuleEditor(api = api, scope = vmScope)
    val rulesState: StateFlow<RuleStoreState> = rules.state

    private val _uiState = MutableStateFlow(FeedUiState(nowMs = clock()))
    val uiState: StateFlow<FeedUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var liveTickerJob: Job? = null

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
                                error = connectionFailureMessage("FeedViewModel", conn.reason),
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
                    is CoreEvent.SessionUpsert -> handleSessionUpsert(event.session)
                    is CoreEvent.ContactsChanged -> refresh()
                    else -> Unit
                }
            }
        }
    }

    fun setFilter(filter: FeedFilter) {
        if (_uiState.value.filter == filter) return
        _uiState.update { it.copy(filter = filter, nextBefore = null, nextBeforeId = null) }
        loadInitial()
    }

    fun setQuery(query: String) {
        _uiState.update { it.copy(query = query) }
        searchDebounceJob?.cancel()
        searchDebounceJob = vmScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            loadInitial()
        }
    }

    fun clearFilters() {
        val state = _uiState.value
        if (state.filter == FeedFilter.ALL && state.query.isEmpty()) return
        searchDebounceJob?.cancel()
        _uiState.update {
            it.copy(
                filter = FeedFilter.ALL,
                query = "",
                nextBefore = null,
                nextBeforeId = null,
            )
        }
        loadInitial()
    }

    fun selectSession(sessionId: String?) {
        _uiState.update { it.copy(selectedSessionId = sessionId) }
    }

    fun setShowPauseSheet(show: Boolean) {
        _uiState.update { it.copy(showPauseSheet = show) }
    }

    fun setRuleTargetSession(session: Session?) {
        _uiState.update { it.copy(ruleTargetSession = session) }
    }

    fun dismissOverlays() {
        _uiState.update {
            if (it.selectedSessionId == null && !it.showPauseSheet && it.ruleTargetSession == null) {
                it
            } else {
                it.copy(
                    selectedSessionId = null,
                    showPauseSheet = false,
                    ruleTargetSession = null,
                )
            }
        }
    }

    fun refresh() {
        loadInitial()
        refreshOverview()
        refreshLiveSessions()
    }

    fun loadMore() {
        val state = _uiState.value
        val cursor = state.nextBefore ?: return
        if (state.isLoading || state.isLoadingMore) return

        vmScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            safeCall {
                api.sessionsList(
                    filter = state.filter.apiValue,
                    query = state.query.trim().ifEmpty { null },
                    before = cursor,
                    beforeId = state.nextBeforeId,
                    limit = PAGE_SIZE,
                )
            }.onSuccess { res ->
                _uiState.update { current ->
                    val existingIds = current.items.mapTo(HashSet()) { it.id }
                    val merged = current.items + res.items.filter { it.id !in existingIds }
                    current.copy(
                        items = merged.sortedByDescending { it.startedAt },
                        nextBefore = res.nextBefore,
                        nextBeforeId = res.nextBeforeId,
                        isLoadingMore = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        error = err.userFacingError("FeedViewModel", "sessions.list.more"),
                    )
                }
            }
        }
    }

    fun deleteSession(sessionId: String) {
        vmScope.launch {
            safeCall {
                api.sessionsDelete(ids = listOf(sessionId))
            }.onSuccess {
                _uiState.update { state ->
                    val updatedLive = state.liveSessions.filterNot { it.id == sessionId }
                    state.copy(
                        items = state.items.filterNot { it.id == sessionId },
                        liveSessions = updatedLive,
                        selectedSessionId = if (state.selectedSessionId == sessionId) null else state.selectedSessionId,
                        error = null,
                    )
                }
                syncLiveTicker()
                refreshOverview()
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.userFacingError("FeedViewModel", "sessions.delete")) }
            }
        }
    }

    fun setQuickRuleForSession(session: Session, mode: String) {
        val groupId = if (session.isGroup) session.chatId else ""
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.setMode(groupId = groupId, contactId = session.senderId, mode = mode)
        }
    }

    fun clearQuickRuleForSession(session: Session) {
        val groupId = if (session.isGroup) session.chatId else ""
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.clear(groupId = groupId, contactId = session.senderId)
        }
    }

    fun toggleVipForSession(session: Session) {
        if (session.isGroup) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.toggleVip(groupId = "", contactId = session.senderId, isGroupChat = false)
        }
    }

    fun muteSession(session: Session) {
        val groupId = if (session.isGroup) session.chatId else ""
        val contactId = if (session.isGroup) "" else session.senderId
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.mute(groupId = groupId, contactId = contactId)
        }
    }

    fun unmuteSession(session: Session) {
        val groupId = if (session.isGroup) session.chatId else ""
        val contactId = if (session.isGroup) "" else session.senderId
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.unmute(groupId = groupId, contactId = contactId)
        }
    }

    private fun loadInitial() {
        loadJob?.cancel()
        loadJob = vmScope.launch {
            val current = _uiState.value
            _uiState.update { it.copy(isLoading = true, error = null) }
            safeCall {
                api.sessionsList(
                    filter = current.filter.apiValue,
                    query = current.query.trim().ifEmpty { null },
                    limit = PAGE_SIZE,
                )
            }.onSuccess { res ->
                val sorted = res.items.sortedByDescending { it.startedAt }
                _uiState.update { state ->
                    val openFromPage = sorted.filter { it.isOpen }
                    val mergedLive = if (state.filter == FeedFilter.ALL && state.query.isBlank()) {
                        openFromPage
                    } else {
                        mergeLiveList(state.liveSessions, openFromPage)
                    }
                    state.copy(
                        items = sorted,
                        liveSessions = mergedLive,
                        nextBefore = res.nextBefore,
                        nextBeforeId = res.nextBeforeId,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
                syncLiveTicker()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = err.userFacingError("FeedViewModel", "sessions.list"),
                    )
                }
            }
        }
    }

    private fun refreshLiveSessions() {
        vmScope.launch {
            safeCall {
                api.sessionsList(filter = FeedFilter.LIVE.apiValue, limit = PAGE_SIZE)
            }.onSuccess { res ->
                val open = res.items.filter { it.isOpen }.sortedByDescending { it.startedAt }
                _uiState.update { it.copy(liveSessions = open, nowMs = clock()) }
                syncLiveTicker()
            }.onFailure { err ->
                logCoreError("FeedViewModel", "sessions.list.live", err)
            }
        }
    }

    private fun refreshOverview() {
        vmScope.launch {
            safeCall { api.statsOverview() }
                .onSuccess { overview ->
                    _uiState.update { it.copy(overview = overview) }
                }.onFailure { err ->
                    logCoreError("FeedViewModel", "stats.overview", err)
                }
        }
    }

    private fun handleSessionUpsert(session: Session) {
        _uiState.update { state ->
            val nextLive = if (session.isOpen) {
                (state.liveSessions.filterNot { it.id == session.id } + session)
                    .sortedByDescending { it.startedAt }
            } else {
                state.liveSessions.filterNot { it.id == session.id }
            }

            val matches = matchesFilterAndQuery(session, state.filter, state.query)
            val withoutOld = state.items.filterNot { it.id == session.id }
            val nextItems = if (matches) {
                (withoutOld + session).sortedByDescending { it.startedAt }
            } else {
                withoutOld
            }

            state.copy(
                items = nextItems,
                liveSessions = nextLive,
                nowMs = clock(),
            )
        }
        syncLiveTicker()
        refreshOverview()
    }

    private fun matchesFilterAndQuery(
        session: Session,
        filter: FeedFilter,
        query: String,
    ): Boolean {
        val filterMatch = when (filter) {
            FeedFilter.ALL -> true
            FeedFilter.LIVE -> session.isOpen
            FeedFilter.GHOST -> session.state == SessionState.ABANDONED
            FeedFilter.SENT -> session.state == SessionState.SENT
            FeedFilter.AUDIO -> session.media == SessionMedia.AUDIO || session.media == SessionMedia.MIXED
            FeedFilter.GROUPS -> session.isGroup
        }
        if (!filterMatch) return false

        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return session.senderName.lowercase().contains(q) ||
            session.chatName.lowercase().contains(q) ||
            session.senderTitle.orEmpty().lowercase().contains(q) ||
            session.chatTitle.orEmpty().lowercase().contains(q) ||
            session.senderId.lowercase().contains(q) ||
            session.chatId.lowercase().contains(q)
    }

    private fun mergeLiveList(existing: List<Session>, incoming: List<Session>): List<Session> {
        val byId = LinkedHashMap<String, Session>()
        for (s in existing) if (s.isOpen) byId[s.id] = s
        for (s in incoming) if (s.isOpen) byId[s.id] = s
        return byId.values.sortedByDescending { it.startedAt }
    }

    private fun syncLiveTicker() {
        val hasOpen = _uiState.value.liveSessions.isNotEmpty() || _uiState.value.items.any { it.isOpen }
        if (!hasOpen) {
            liveTickerJob?.cancel()
            liveTickerJob = null
            return
        }
        if (liveTickerJob?.isActive == true) return
        liveTickerJob = vmScope.launch {
            while (isActive) {
                delay(LIVE_TICK_MS)
                val now = clock()
                _uiState.update { it.copy(nowMs = now) }
                val stillOpen = _uiState.value.liveSessions.isNotEmpty() || _uiState.value.items.any { it.isOpen }
                if (!stillOpen) break
            }
        }
    }

    companion object {
        const val PAGE_SIZE = 50
        const val SEARCH_DEBOUNCE_MS = 300L
        const val LIVE_TICK_MS = 1_000L
    }
}
