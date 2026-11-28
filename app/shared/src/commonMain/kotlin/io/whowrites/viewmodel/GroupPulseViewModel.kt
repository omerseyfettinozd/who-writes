package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.GroupPulse
import io.whowrites.model.MemberStat
import io.whowrites.model.Session
import io.whowrites.util.systemNowMs
import kotlinx.coroutines.CoroutineScope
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

/** "Grup Nabzı" (DESIGN v2.1 §E): `groups.pulse` + paged group history + rule editing. */
class GroupPulseViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    private val rules = RuleEditor(api)

    private val _uiState = MutableStateFlow(GroupPulseUiState(nowMs = clock()))
    val uiState: StateFlow<GroupPulseUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var pulseRefreshJob: Job? = null
    private var tickerJob: Job? = null

    init {
        vmScope.launch {
            api.events.collect { event ->
                if (event is CoreEvent.SessionUpsert) handleSessionUpsert(event.session)
            }
        }
    }

    fun load(groupId: String) {
        if (groupId.isBlank()) return
        loadJob?.cancel()
        loadJob = vmScope.launch {
            _uiState.update {
                if (it.groupId == groupId) {
                    it.copy(isLoading = true, error = null)
                } else {
                    GroupPulseUiState(groupId = groupId, isLoading = true, nowMs = clock())
                }
            }
            try {
                val pulse = api.groupsPulse(groupId)
                val history = api.sessionsList(chatId = groupId, limit = PAGE_SIZE)
                _uiState.update {
                    it.copy(
                        groupId = groupId,
                        pulse = pulse,
                        sessions = history.items.sortedByDescending { s -> s.startedAt },
                        nextBefore = history.nextBefore,
                        nextBeforeId = history.nextBeforeId,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
                syncTicker()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.message ?: "groups.pulse failed")
                }
            }
        }
    }

    fun reload() {
        load(_uiState.value.groupId)
    }

    fun loadMoreSessions() {
        val state = _uiState.value
        val cursor = state.nextBefore ?: return
        if (state.isLoading || state.isLoadingMore || state.groupId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            try {
                val res = api.sessionsList(
                    chatId = state.groupId,
                    before = cursor,
                    beforeId = state.nextBeforeId,
                    limit = PAGE_SIZE,
                )
                _uiState.update { current ->
                    val seen = current.sessions.mapTo(HashSet()) { it.id }
                    current.copy(
                        sessions = (current.sessions + res.items.filter { it.id !in seen })
                            .sortedByDescending { it.startedAt },
                        nextBefore = res.nextBefore,
                        nextBeforeId = res.nextBeforeId,
                        isLoadingMore = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoadingMore = false, error = e.message ?: "sessions.list failed") }
            }
        }
    }

    fun setGroupMode(mode: String) {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            try {
                val saved = rules.setMode(groupId = groupId, contactId = "", mode = mode)
                _uiState.update { state ->
                    state.copy(
                        pulse = state.pulse?.let { p -> p.copy(group = p.group.copy(mode = saved.mode)) },
                        isSaving = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, error = e.message ?: "rules.set failed") }
            }
        }
    }

    fun clearGroupRule() {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            try {
                rules.clear(groupId = groupId, contactId = "")
                _uiState.update { state ->
                    state.copy(
                        pulse = state.pulse?.let { p -> p.copy(group = p.group.copy(mode = null)) },
                        isSaving = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, error = e.message ?: "rules.delete failed") }
            }
        }
    }

    /** Sets the participant rule for [memberId] inside this group. */
    fun setParticipantMode(memberId: String, mode: String) {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            try {
                val saved = rules.setMode(groupId = groupId, contactId = memberId, mode = mode)
                patchMember(memberId) { it.copy(mode = saved.mode) }
                _uiState.update { it.copy(isSaving = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, error = e.message ?: "rules.set failed") }
            }
        }
    }

    fun clearParticipantRule(memberId: String) {
        val groupId = _uiState.value.groupId
        if (groupId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            try {
                rules.clear(groupId = groupId, contactId = memberId)
                patchMember(memberId) { it.copy(mode = null) }
                _uiState.update { it.copy(isSaving = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, error = e.message ?: "rules.delete failed") }
            }
        }
    }

    fun deleteSession(sessionId: String) {
        vmScope.launch {
            try {
                api.sessionsDelete(ids = listOf(sessionId))
                _uiState.update { s -> s.copy(sessions = s.sessions.filterNot { it.id == sessionId }) }
                scheduleSilentPulseRefresh()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "sessions.delete failed") }
            }
        }
    }

    private fun patchMember(memberId: String, transform: (MemberStat) -> MemberStat) {
        _uiState.update { state ->
            val pulse = state.pulse ?: return@update state
            state.copy(
                pulse = pulse.copy(
                    members = pulse.members.map { if (it.id == memberId) transform(it) else it },
                    leaders = pulse.leaders.map { if (it.id == memberId) transform(it) else it },
                ),
            )
        }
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
            runCatching { api.groupsPulse(groupId) }.onSuccess { pulse ->
                _uiState.update { it.copy(pulse = pulse) }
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
