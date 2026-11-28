package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.ChatSummary
import io.whowrites.model.GroupPulse
import io.whowrites.model.Session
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

data class GroupPulseUiState(
    val groupId: String = "",
    val groupSummary: ChatSummary? = null,
    val pulse: GroupPulse? = null,
    val sessions: List<Session> = emptyList(),
    val nextBefore: Long? = null,
    val nextBeforeId: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    val nowMs: Long = 0L,
) {
    /** Members that currently have a participant rule. */
    val memberRuleCount: Int
        get() = pulse?.members?.count { !it.mode.isNullOrBlank() } ?: 0
}

/** "Grup Nabzı" (DESIGN v2.1 §E): `groups.pulse` + `chats.get` + paged group history + rule editing. */
class GroupPulseViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    ruleEditor: RuleEditor? = null,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    val rules: RuleEditor = ruleEditor ?: RuleEditor(api = api, scope = vmScope)
    val rulesState: StateFlow<RuleStoreState> = rules.state

    private val _uiState = MutableStateFlow(GroupPulseUiState(nowMs = clock()))
    val uiState: StateFlow<GroupPulseUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var pulseRefreshJob: Job? = null
    private var tickerJob: Job? = null
    private var lastRuleError: String? = null

    init {
        vmScope.launch {
            api.connection.collect { conn ->
                when (conn) {
                    is ClientConnection.Connected -> {
                        val state = _uiState.value
                        if (state.groupId.isNotBlank() && (state.error != null || (state.pulse == null && !state.isLoading))) {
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
                        if (_uiState.value.groupId.isNotBlank()) {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    error = connectionFailureMessage("GroupPulseViewModel", conn.reason),
                                )
                            }
                        }
                    }
                }
            }
        }
        vmScope.launch {
            api.events.collect { event ->
                if (event is CoreEvent.SessionUpsert) handleSessionUpsert(event.session)
            }
        }
        vmScope.launch {
            rules.state.collect { store ->
                syncFromRuleStore(store)
            }
        }
    }

    fun load(groupId: String, summary: ChatSummary? = null) {
        if (groupId.isBlank()) return
        loadJob?.cancel()
        loadJob = vmScope.launch {
            _uiState.update {
                if (it.groupId == groupId) {
                    it.copy(
                        groupSummary = summary ?: it.groupSummary,
                        isLoading = true,
                        error = null,
                    )
                } else {
                    GroupPulseUiState(
                        groupId = groupId,
                        groupSummary = summary,
                        isLoading = true,
                        nowMs = clock(),
                    )
                }
            }
            safeCall {
                val pulse = api.groupsPulse(groupId)
                val freshGroup = safeCall { api.chatsGet(groupId) }
                    .onFailure { logCoreError("GroupPulseViewModel", "chats.get", it) }
                    .getOrNull()
                rules.refresh(throwOnError = false, refreshSettings = true)
                val history = api.sessionsList(chatId = groupId, limit = PAGE_SIZE)

                val mergedGroup = freshGroup?.let {
                    it.copy(memberCount = it.memberCount ?: pulse.group.memberCount)
                } ?: pulse.group
                val syncedPulse = applyRuleStoreToPulse(
                    pulse = pulse.copy(group = mergedGroup),
                    groupId = groupId,
                    store = rules.state.value,
                )

                _uiState.update {
                    it.copy(
                        groupId = groupId,
                        groupSummary = syncedPulse.group,
                        pulse = syncedPulse,
                        sessions = history.items.sortedByDescending { s -> s.startedAt },
                        nextBefore = history.nextBefore,
                        nextBeforeId = history.nextBeforeId,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
                syncTicker()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, error = err.userFacingError("GroupPulseViewModel", "groups.pulse"))
                }
            }
        }
    }

    fun reload() {
        load(_uiState.value.groupId, _uiState.value.groupSummary)
    }

    fun loadMoreSessions() {
        val state = _uiState.value
        val cursor = state.nextBefore ?: return
        if (state.isLoading || state.isLoadingMore || state.groupId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            safeCall {
                api.sessionsList(
                    chatId = state.groupId,
                    before = cursor,
                    beforeId = state.nextBeforeId,
                    limit = PAGE_SIZE,
                )
            }.onSuccess { res ->
                _uiState.update { current ->
                    val seen = current.sessions.mapTo(HashSet()) { it.id }
                    current.copy(
                        sessions = (current.sessions + res.items.filter { it.id !in seen })
                            .sortedByDescending { it.startedAt },
                        nextBefore = res.nextBefore,
                        nextBeforeId = res.nextBeforeId,
                        isLoadingMore = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoadingMore = false, error = err.userFacingError("GroupPulseViewModel", "sessions.list"))
                }
            }
        }
    }

    fun setGroupMode(mode: String) {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.setMode(groupId = groupId, contactId = "", mode = mode)
        }
    }

    fun clearGroupRule() {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.clear(groupId = groupId, contactId = "")
        }
    }

    /** Sets the participant rule for [memberId] inside this group. */
    fun setParticipantMode(memberId: String, mode: String) {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.setMode(groupId = groupId, contactId = memberId, mode = mode)
        }
    }

    fun clearParticipantRule(memberId: String) {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            rules.clear(groupId = groupId, contactId = memberId)
        }
    }

    fun deleteSession(sessionId: String) {
        vmScope.launch {
            safeCall {
                api.sessionsDelete(ids = listOf(sessionId))
            }.onSuccess {
                _uiState.update { s ->
                    s.copy(sessions = s.sessions.filterNot { it.id == sessionId }, error = null)
                }
                scheduleSilentPulseRefresh()
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.userFacingError("GroupPulseViewModel", "sessions.delete")) }
            }
        }
    }

    private fun syncFromRuleStore(store: RuleStoreState) {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        val previousRuleError = lastRuleError
        lastRuleError = store.error
        _uiState.update { state ->
            val nextPulse = state.pulse?.let { applyRuleStoreToPulse(it, groupId, store) }
            val nextSummary = nextPulse?.group ?: state.groupSummary?.let { summary ->
                val groupKey = RuleKey(groupId = groupId, contactId = "")
                val override = store.isLoaded || groupKey in store.pendingKeys || groupKey in store.rulesByKey
                if (override) summary.copy(mode = store.rulesByKey[groupKey]?.mode) else summary
            }
            state.copy(
                pulse = nextPulse,
                groupSummary = nextSummary,
                error = store.error ?: state.error.takeUnless { it != null && it == previousRuleError },
            )
        }
    }

    private fun applyRuleStoreToPulse(
        pulse: GroupPulse,
        groupId: String,
        store: RuleStoreState,
    ): GroupPulse {
        val groupKey = RuleKey(groupId = groupId, contactId = "")
        val overrideGroup = store.isLoaded || groupKey in store.pendingKeys || groupKey in store.rulesByKey
        val nextGroup = if (overrideGroup) {
            pulse.group.copy(mode = store.rulesByKey[groupKey]?.mode)
        } else {
            pulse.group
        }

        fun resolveMemberMode(memberId: String, fallback: String?): String? {
            val key = RuleKey(groupId = groupId, contactId = memberId)
            val override = store.isLoaded || key in store.pendingKeys || key in store.rulesByKey
            return if (override) store.rulesByKey[key]?.mode else fallback
        }

        return pulse.copy(
            group = nextGroup,
            members = pulse.members.map { it.copy(mode = resolveMemberMode(it.id, it.mode)) },
            leaders = pulse.leaders.map { it.copy(mode = resolveMemberMode(it.id, it.mode)) },
        )
    }

    private fun handleSessionUpsert(session: Session) {
        val state = _uiState.value
        if (state.groupId.isBlank() || session.chatId != state.groupId) return
        _uiState.update { current ->
            val pulse = current.pulse
            val live = pulse?.live.orEmpty().filterNot { it.id == session.id } +
                if (session.isOpen) listOf(session) else emptyList()
            current.copy(
                pulse = pulse?.copy(live = live),
                sessions = (current.sessions.filterNot { it.id == session.id } + session)
                    .sortedByDescending { it.startedAt },
                nowMs = clock(),
            )
        }
        syncTicker()
        if (!session.isOpen) scheduleSilentPulseRefresh()
    }

    /** Refreshes leaderboard/heatmap without flashing the loading state. */
    private fun scheduleSilentPulseRefresh() {
        pulseRefreshJob?.cancel()
        pulseRefreshJob = vmScope.launch {
            delay(PULSE_REFRESH_MS)
            val groupId = _uiState.value.groupId
            if (groupId.isBlank()) return@launch
            safeCall { api.groupsPulse(groupId) }
                .onSuccess { pulse ->
                    val synced = applyRuleStoreToPulse(pulse, groupId, rules.state.value)
                    _uiState.update { it.copy(pulse = synced, groupSummary = synced.group) }
                }
                .onFailure { err ->
                    logCoreError("GroupPulseViewModel", "groups.pulse.silent", err)
                }
        }
    }

    private fun syncTicker() {
        val hasOpen = _uiState.value.sessions.any { it.isOpen } ||
            _uiState.value.pulse?.live?.isNotEmpty() == true
        if (!hasOpen) {
            tickerJob?.cancel()
            tickerJob = null
            return
        }
        if (tickerJob?.isActive == true) return
        tickerJob = vmScope.launch {
            while (isActive) {
                delay(1_000L)
                _uiState.update { it.copy(nowMs = clock()) }
                val stillOpen = _uiState.value.sessions.any { it.isOpen } ||
                    _uiState.value.pulse?.live?.isNotEmpty() == true
                if (!stillOpen) break
            }
        }
    }

    companion object {
        const val PAGE_SIZE = 50
        const val PULSE_REFRESH_MS = 1_000L
    }
}
