package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.Contact
import io.whowrites.model.ContactStats
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.util.systemNowMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ContactDetailUiState(
    val contactId: String = "",
    val contact: Contact? = null,
    val stats: ContactStats? = null,
    val rule: Rule? = null,
    val participantRules: List<Rule> = emptyList(),
    val participants: List<Contact> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val nextBefore: Long? = null,
    val nextBeforeId: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSavingRule: Boolean = false,
    val error: String? = null,
    val nowMs: Long = 0L,
) {
    val isGroup: Boolean
        get() = contact?.isGroup ?: contactId.endsWith("@g.us")
}

class ContactDetailViewModel(
    private val api: CoreApi,
    private val clock: () -> Long = ::systemNowMs,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope

    private val _uiState = MutableStateFlow(ContactDetailUiState(nowMs = clock()))
    val uiState: StateFlow<ContactDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        vmScope.launch {
            api.events.collect { event ->
                if (event is CoreEvent.SessionUpsert) {
                    handleSessionUpsert(event.session)
                }
            }
        }
    }

    fun load(contactId: String) {
        if (contactId.isBlank()) return
        loadJob?.cancel()
        loadJob = vmScope.launch {
            _uiState.update {
                it.copy(
                    contactId = contactId,
                    isLoading = true,
                    error = null,
                    nowMs = clock(),
                )
            }
            try {
                val contactsRes = api.contactsList(kind = "all", limit = 2000)
                val found = contactsRes.items.firstOrNull { it.id == contactId }
                val isGroup = found?.isGroup ?: contactId.endsWith("@g.us")

                val stats = api.statsContact(contactId)
                val rules = api.rulesList().items
                val directRule = rules.firstOrNull { r ->
                    if (isGroup) {
                        r.groupId == contactId && r.contactId.isEmpty()
                    } else {
                        r.groupId.isEmpty() && r.contactId == contactId
                    }
                }
                val participantRules = if (isGroup) {
                    rules.filter { it.groupId == contactId && it.contactId.isNotEmpty() }
                } else {
                    emptyList()
                }
                val participants = if (isGroup) {
                    runCatching { api.groupsParticipants(contactId).items }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val sessionsRes = if (isGroup) {
                    api.sessionsList(chatId = contactId, limit = PAGE_SIZE)
                } else {
                    api.sessionsList(senderId = contactId, limit = PAGE_SIZE)
                }

                _uiState.update {
                    it.copy(
                        contactId = contactId,
                        contact = found ?: Contact(id = contactId, isGroup = isGroup),
                        stats = stats,
                        rule = directRule,
                        participantRules = participantRules,
                        participants = participants,
                        sessions = sessionsRes.items.sortedByDescending { s -> s.startedAt },
                        nextBefore = sessionsRes.nextBefore,
                        nextBeforeId = sessionsRes.nextBeforeId,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Failed to load contact details",
                    )
                }
            }
        }
    }

    fun loadMoreSessions() {
        val state = _uiState.value
        val cursor = state.nextBefore ?: return
        if (state.isLoading || state.isLoadingMore || state.contactId.isBlank()) return

        vmScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            try {
                val res = if (state.isGroup) {
                    api.sessionsList(chatId = state.contactId, before = cursor, beforeId = state.nextBeforeId, limit = PAGE_SIZE)
                } else {
                    api.sessionsList(senderId = state.contactId, before = cursor, beforeId = state.nextBeforeId, limit = PAGE_SIZE)
                }
                _uiState.update { current ->
                    val existing = current.sessions.mapTo(HashSet()) { it.id }
                    val merged = (current.sessions + res.items.filter { it.id !in existing })
                        .sortedByDescending { it.startedAt }
                    current.copy(
                        sessions = merged,
                        nextBefore = res.nextBefore,
                        nextBeforeId = res.nextBeforeId,
                        isLoadingMore = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoadingMore = false, error = e.message ?: "sessions.list failed")
                }
            }
        }
    }

    fun setMode(mode: String) {
        val state = _uiState.value
        if (state.contactId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                val existing = state.rule
                val target = if (state.isGroup) {
                    Rule(
                        id = existing?.id,
                        groupId = state.contactId,
                        contactId = "",
                        mode = mode,
                        vip = existing?.vip ?: false,
                    )
                } else {
                    Rule(
                        id = existing?.id,
                        groupId = "",
                        contactId = state.contactId,
                        mode = mode,
                        vip = existing?.vip ?: false,
                    )
                }
                val saved = api.rulesSet(target)
                _uiState.update {
                    it.copy(
                        rule = saved,
                        contact = it.contact?.copy(mode = saved.mode, vip = saved.vip),
                        isSavingRule = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSavingRule = false, error = e.message ?: "rules.set failed")
                }
            }
        }
    }

    fun setVip(vip: Boolean) {
        val state = _uiState.value
        if (state.contactId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                val existing = state.rule
                val fallbackMode = existing?.mode
                    ?: runCatching {
                        val s = api.settingsGet()
                        if (state.isGroup) s.defaultGroupMode else s.defaultDmMode
                    }.getOrDefault(if (state.isGroup) RuleMode.GHOST else RuleMode.ALL)

                val target = if (state.isGroup) {
                    Rule(
                        id = existing?.id,
                        groupId = state.contactId,
                        contactId = "",
                        mode = fallbackMode,
                        vip = vip,
                    )
                } else {
                    Rule(
                        id = existing?.id,
                        groupId = "",
                        contactId = state.contactId,
                        mode = fallbackMode,
                        vip = vip,
                    )
                }
                val saved = api.rulesSet(target)
                _uiState.update {
                    it.copy(
                        rule = saved,
                        contact = it.contact?.copy(mode = saved.mode, vip = saved.vip),
                        isSavingRule = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSavingRule = false, error = e.message ?: "rules.set failed")
                }
            }
        }
    }

    fun clearRule() {
        val ruleId = _uiState.value.rule?.id ?: return
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                api.rulesDelete(ruleId)
                _uiState.update {
                    it.copy(
                        rule = null,
                        contact = it.contact?.copy(mode = null, vip = false),
                        isSavingRule = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSavingRule = false, error = e.message ?: "rules.delete failed")
                }
            }
        }
    }

    fun setParticipantRule(participantId: String, mode: String) {
        val groupId = _uiState.value.contactId
        if (groupId.isBlank() || !_uiState.value.isGroup) return
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                val existing = _uiState.value.participantRules.firstOrNull { it.contactId == participantId }
                val saved = api.rulesSet(
                    Rule(
                        id = existing?.id,
                        groupId = groupId,
                        contactId = participantId,
                        mode = mode,
                        vip = existing?.vip ?: false,
                    ),
                )
                _uiState.update { state ->
                    val updated = state.participantRules.filterNot { it.contactId == participantId } + saved
                    state.copy(participantRules = updated, isSavingRule = false)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSavingRule = false, error = e.message ?: "rules.set failed")
                }
            }
        }
    }

    fun deleteParticipantRule(ruleId: String) {
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                api.rulesDelete(ruleId)
                _uiState.update { state ->
                    state.copy(
                        participantRules = state.participantRules.filterNot { it.id == ruleId },
                        isSavingRule = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSavingRule = false, error = e.message ?: "rules.delete failed")
                }
            }
        }
    }

    fun deleteSession(sessionId: String) {
        vmScope.launch {
            try {
                api.sessionsDelete(ids = listOf(sessionId))
                _uiState.update { state ->
                    state.copy(sessions = state.sessions.filterNot { it.id == sessionId })
                }
                val id = _uiState.value.contactId
                if (id.isNotBlank()) {
                    runCatching { api.statsContact(id) }
                        .onSuccess { stats -> _uiState.update { it.copy(stats = stats) } }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "sessions.delete failed") }
            }
        }
    }

    private fun handleSessionUpsert(session: Session) {
        val state = _uiState.value
        if (state.contactId.isBlank()) return
        val relevant = if (state.isGroup) {
            session.chatId == state.contactId
        } else {
            session.senderId == state.contactId
        }
        if (!relevant) return

        _uiState.update { current ->
            val updated = (current.sessions.filterNot { it.id == session.id } + session)
                .sortedByDescending { it.startedAt }
            current.copy(sessions = updated, nowMs = clock())
        }
        vmScope.launch {
            runCatching { api.statsContact(state.contactId) }
                .onSuccess { stats -> _uiState.update { it.copy(stats = stats) } }
        }
    }

    companion object {
        const val PAGE_SIZE = 50
    }
}
