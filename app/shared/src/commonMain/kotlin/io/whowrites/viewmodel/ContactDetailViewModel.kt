package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.ChatSummary
import io.whowrites.model.ContactStats
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.util.fallbackIdentity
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
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope
    private val rules = RuleEditor(api)

    private val _uiState = MutableStateFlow(ContactDetailUiState(nowMs = clock()))
    val uiState: StateFlow<ContactDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var tickerJob: Job? = null

    init {
        vmScope.launch {
            api.events.collect { event ->
                if (event is CoreEvent.SessionUpsert) {
                    handleSessionUpsert(event.session)
                }
            }
        }
    }

    /**
     * Loads [contactId]. Pass the [summary] from the Sohbetler list when available (it carries the
     * core-built title/subtitle); otherwise the contact is resolved through `contacts.list`.
     */
    fun load(contactId: String, summary: ChatSummary? = null) {
        if (contactId.isBlank()) return
        loadJob?.cancel()
        loadJob = vmScope.launch {
            _uiState.update {
                it.copy(
                    contactId = contactId,
                    chat = summary ?: it.chat?.takeIf { c -> c.id == contactId },
                    isLoading = true,
                    error = null,
                    nowMs = clock(),
                )
            }
            try {
                val chat = summary ?: resolveChat(contactId)
                val stats = api.statsContact(contactId)
                val rule = rules.find(groupId = "", contactId = contactId)
                val defaultMode = runCatching { api.settingsGet().defaultDmMode }
                    .getOrDefault(RuleMode.ALL)
                val sessionsRes = api.sessionsList(senderId = contactId, limit = PAGE_SIZE)

                _uiState.update {
                    it.copy(
                        contactId = contactId,
                        chat = chat.copy(mode = rule?.mode, vip = rule?.vip == true),
                        stats = stats,
                        rule = rule,
                        defaultMode = defaultMode,
                        sessions = sessionsRes.items.sortedByDescending { s -> s.startedAt },
                        nextBefore = sessionsRes.nextBefore,
                        nextBeforeId = sessionsRes.nextBeforeId,
                        isLoading = false,
                        error = null,
                        nowMs = clock(),
                    )
                }
                syncTicker()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.message ?: "Failed to load contact details")
                }
            }
        }
    }

    fun reload() {
        load(_uiState.value.contactId, _uiState.value.chat)
    }

    private suspend fun resolveChat(contactId: String): ChatSummary {
        val found = runCatching {
            api.contactsList(kind = "all", limit = 2000).items.firstOrNull { it.id == contactId }
        }.getOrNull()
        if (found == null) {
            return ChatSummary(id = contactId, title = contactId.substringBefore('@'))
        }
        val identity = found.fallbackIdentity()
        return ChatSummary(
            id = found.id,
            isGroup = found.isGroup,
            title = identity.title,
            subtitle = identity.subtitle,
            savedName = found.name.ifBlank { null },
            pushName = found.pushName,
            phone = found.phone,
            isSaved = identity.isSaved,
            ghost = found.ghostCount,
            mode = found.mode,
            vip = found.vip,
        )
    }

    fun loadMoreSessions() {
        val state = _uiState.value
        val cursor = state.nextBefore ?: return
        if (state.isLoading || state.isLoadingMore || state.contactId.isBlank()) return

        vmScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            try {
                val res = api.sessionsList(
                    senderId = state.contactId,
                    before = cursor,
                    beforeId = state.nextBeforeId,
                    limit = PAGE_SIZE,
                )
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
        val contactId = _uiState.value.contactId
        if (contactId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                val saved = rules.setMode(groupId = "", contactId = contactId, mode = mode)
                applySavedRule(saved)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSavingRule = false, error = e.message ?: "rules.set failed")
                }
            }
        }
    }

    fun setVip(vip: Boolean) {
        val contactId = _uiState.value.contactId
        if (contactId.isBlank()) return
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                val saved = rules.setVip(groupId = "", contactId = contactId, vip = vip, isGroupChat = false)
                applySavedRule(saved)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSavingRule = false, error = e.message ?: "rules.set failed")
                }
            }
        }
    }

    /** "Varsayılana dön": removes the contact's own rule. */
    fun clearRule() {
        val ruleId = _uiState.value.rule?.id ?: return
        vmScope.launch {
            _uiState.update { it.copy(isSavingRule = true, error = null) }
            try {
                api.rulesDelete(ruleId)
                _uiState.update {
                    it.copy(
                        rule = null,
                        chat = it.chat?.copy(mode = null, vip = false),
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

    private fun applySavedRule(saved: Rule) {
        _uiState.update {
            it.copy(
                rule = saved,
                chat = it.chat?.copy(mode = saved.mode, vip = saved.vip),
                isSavingRule = false,
            )
        }
    }

    fun deleteSession(sessionId: String) {
        vmScope.launch {
            try {
                api.sessionsDelete(ids = listOf(sessionId))
                _uiState.update { state ->
                    state.copy(sessions = state.sessions.filterNot { it.id == sessionId })
                }
                refreshStats()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "sessions.delete failed") }
            }
        }
    }

    private fun refreshStats() {
        val id = _uiState.value.contactId
        if (id.isBlank()) return
        vmScope.launch {
            runCatching { api.statsContact(id) }
                .onSuccess { stats -> _uiState.update { it.copy(stats = stats) } }
        }
    }

    private fun handleSessionUpsert(session: Session) {
        val state = _uiState.value
        if (state.contactId.isBlank() || session.senderId != state.contactId) return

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
    }
}
