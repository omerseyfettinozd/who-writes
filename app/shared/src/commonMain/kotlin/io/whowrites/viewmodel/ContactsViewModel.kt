package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.Contact
import io.whowrites.model.Session
import io.whowrites.util.displayName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ContactsSegment {
    CONTACTS,
    GROUPS,
    WITH_RULES,
}

enum class ContactsSort {
    MOST_GHOSTS,
    NAME,
    LAST_TYPING,
}

data class ContactsUiState(
    val allContacts: List<Contact> = emptyList(),
    val displayedContacts: List<Contact> = emptyList(),
    val lastTypingByContact: Map<String, Long> = emptyMap(),
    val segment: ContactsSegment = ContactsSegment.CONTACTS,
    val sort: ContactsSort = ContactsSort.MOST_GHOSTS,
    val query: String = "",
    val selectedContactId: String? = null,
    val contactCount: Int = 0,
    val groupCount: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,
)

class ContactsViewModel(
    private val api: CoreApi,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope

    private val _uiState = MutableStateFlow(ContactsUiState())
    val uiState: StateFlow<ContactsUiState> = _uiState.asStateFlow()

    private var searchDebounceJob: Job? = null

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
                    is CoreEvent.ContactsChanged -> refresh()
                    is CoreEvent.SessionUpsert -> onSessionUpsert(event.session)
                    else -> Unit
                }
            }
        }
    }

    fun setSegment(segment: ContactsSegment) {
        if (_uiState.value.segment == segment) return
        _uiState.update { state ->
            recomputeDisplayed(state.copy(segment = segment))
        }
    }

    fun setSort(sort: ContactsSort) {
        if (_uiState.value.sort == sort) return
        _uiState.update { state ->
            recomputeDisplayed(state.copy(sort = sort))
        }
    }

    fun setQuery(query: String) {
        _uiState.update { it.copy(query = query) }
        searchDebounceJob?.cancel()
        searchDebounceJob = vmScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            _uiState.update { state -> recomputeDisplayed(state) }
        }
    }

    fun selectContact(contactId: String?) {
        _uiState.update { it.copy(selectedContactId = contactId) }
    }

    fun refresh() {
        vmScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val res = api.contactsList(kind = "all", limit = 2000)
                val recentSessions = runCatching {
                    api.sessionsList(limit = 200).items
                }.getOrDefault(emptyList())

                val lastMap = HashMap<String, Long>(_uiState.value.lastTypingByContact)
                for (s in recentSessions) {
                    recordLastTyping(lastMap, s)
                }

                val contactsCount = res.items.count { !it.isGroup }
                val groupsCount = res.items.count { it.isGroup }

                _uiState.update { state ->
                    recomputeDisplayed(
                        state.copy(
                            allContacts = res.items,
                            lastTypingByContact = lastMap,
                            contactCount = contactsCount,
                            groupCount = groupsCount,
                            isLoading = false,
                            error = null,
                        ),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "contacts.list failed",
                    )
                }
            }
        }
    }

    private fun onSessionUpsert(session: Session) {
        _uiState.update { state ->
            val updatedMap = HashMap(state.lastTypingByContact)
            recordLastTyping(updatedMap, session)
            recomputeDisplayed(state.copy(lastTypingByContact = updatedMap))
        }
    }

    private fun recordLastTyping(map: MutableMap<String, Long>, session: Session) {
        val ts = session.startedAt
        val prevSender = map[session.senderId] ?: 0L
        if (ts > prevSender) map[session.senderId] = ts
        if (session.isGroup) {
            val prevChat = map[session.chatId] ?: 0L
            if (ts > prevChat) map[session.chatId] = ts
        }
    }

    private fun recomputeDisplayed(state: ContactsUiState): ContactsUiState {
        val q = state.query.trim().lowercase()
        val filtered = state.allContacts.filter { contact ->
            val segMatch = when (state.segment) {
                ContactsSegment.CONTACTS -> !contact.isGroup
                ContactsSegment.GROUPS -> contact.isGroup
                ContactsSegment.WITH_RULES -> !contact.mode.isNullOrBlank() || contact.vip
            }
            if (!segMatch) return@filter false
            if (q.isEmpty()) return@filter true
            contact.displayName().lowercase().contains(q) ||
                contact.phone.orEmpty().lowercase().contains(q) ||
                contact.id.lowercase().contains(q)
        }

        val sorted = when (state.sort) {
            ContactsSort.MOST_GHOSTS -> filtered.sortedWith(
                compareByDescending<Contact> { it.ghostCount }
                    .thenBy { it.displayName().lowercase() },
            )
            ContactsSort.NAME -> filtered.sortedBy { it.displayName().lowercase() }
            ContactsSort.LAST_TYPING -> filtered.sortedWith(
                compareByDescending<Contact> { state.lastTypingByContact[it.id] ?: 0L }
                    .thenBy { it.displayName().lowercase() },
            )
        }

        return state.copy(displayedContacts = sorted)
    }

    companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}
