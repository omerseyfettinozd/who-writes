package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.ChatSummary
import io.whowrites.model.ContactStats
import io.whowrites.model.ListResult
import io.whowrites.model.OkResult
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.model.SessionState
import io.whowrites.model.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ContactDetailViewModelTest {

    private val json = JsonRpcCodec.DefaultJson
    private val contactId = "905551112233@s.whatsapp.net"

    private val summary = ChatSummary(
        id = contactId,
        title = "Çiğdem",
        subtitle = "+90 555 111 22 33",
        phone = "905551112233",
        isSaved = true,
    )

    private fun FakeCoreClient.install(
        rules: MutableList<Rule> = mutableListOf(),
        chatSummary: ChatSummary = summary,
    ) {
        onCall("chats.get") {
            json.encodeToJsonElement(ChatSummary.serializer(), chatSummary)
        }
        onCall("stats.contact") {
            json.encodeToJsonElement(ContactStats.serializer(), ContactStats(total = 4, ghost = 2, sent = 2))
        }
        onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings(defaultDmMode = RuleMode.ALL))
        }
        onCall("sessions.list") {
            json.encodeToJsonElement(
                ListResult.serializer(Session.serializer()),
                ListResult<Session>(items = emptyList()),
            )
        }
        onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult(items = rules.toList()))
        }
        onCall("rules.set") { params ->
            val obj = params as JsonObject
            val rule = Rule(
                id = obj["id"]?.jsonPrimitive?.content ?: "r${rules.size + 1}",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
                vip = obj["vip"]?.jsonPrimitive?.content == "true",
            )
            rules.removeAll { it.groupId == rule.groupId && it.contactId == rule.contactId }
            rules.add(rule)
            json.encodeToJsonElement(Rule.serializer(), rule)
        }
        onCall("rules.delete") { params ->
            val id = (params as JsonObject)["id"]!!.jsonPrimitive.content
            rules.removeAll { it.id == id }
            json.encodeToJsonElement(OkResult.serializer(), OkResult())
        }
    }

    @Test
    fun loadWithoutRuleShowsDefaultMode() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = ContactDetailViewModel(api = CoreApi(fake), clock = { 1L }, scope = backgroundScope)

        vm.load(contactId, summary)
        runCurrent()

        val state = vm.uiState.value
        assertEquals("Çiğdem", state.chat?.title)
        assertNull(state.rule)
        assertEquals(RuleMode.ALL, state.effectiveMode)
        assertEquals(4, state.stats?.total)
    }

    @Test
    fun setModeCreatesContactRuleAndResetDeletesIt() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = ContactDetailViewModel(api = CoreApi(fake), scope = backgroundScope)
        vm.load(contactId, summary)
        runCurrent()

        vm.setMode(RuleMode.GHOST)
        runCurrent()

        val set = fake.calls.last { it.method == "rules.set" }.params as JsonObject
        assertEquals("", set["groupId"]?.jsonPrimitive?.content)
        assertEquals(contactId, set["contactId"]?.jsonPrimitive?.content)
        assertEquals("ghost", set["mode"]?.jsonPrimitive?.content)
        assertEquals(RuleMode.GHOST, vm.uiState.value.effectiveMode)
        assertEquals(RuleMode.GHOST, vm.uiState.value.chat?.mode)

        vm.setVip(true)
        runCurrent()
        assertTrue(vm.uiState.value.vip)
        assertEquals(RuleMode.GHOST, vm.uiState.value.rule?.mode)

        vm.clearRule()
        runCurrent()
        assertNull(vm.uiState.value.rule)
        assertEquals(RuleMode.ALL, vm.uiState.value.effectiveMode)
        assertEquals(false, vm.uiState.value.vip)
        assertTrue(fake.calls.any { it.method == "rules.delete" })
    }

    @Test
    fun loadWithoutSummaryResolvesIdentityAndPhoneViaChatsGet() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = ContactDetailViewModel(api = CoreApi(fake), clock = { 1L }, scope = backgroundScope)

        vm.load(contactId)
        runCurrent()

        val state = vm.uiState.value
        assertEquals("Çiğdem", state.chat?.title)
        assertEquals("+90 555 111 22 33", state.chat?.subtitle)
        assertEquals("905551112233", state.chat?.phone)
        assertTrue(fake.calls.any { it.method == "chats.get" })
    }

    @Test
    fun loadWithStaleSummaryRefreshesIdentityViaChatsGet() = runTest {
        val stale = ChatSummary(id = contactId, title = "+90 555 111 22 33", phone = "905551112233")
        val fresh = ChatSummary(
            id = contactId,
            title = "~ Ali",
            subtitle = "+90 555 111 22 33 · Rehberde kayıtlı değil",
            phone = "905551112233",
            isSaved = false,
        )
        val fake = FakeCoreClient().also { it.install(chatSummary = fresh) }
        val vm = ContactDetailViewModel(api = CoreApi(fake), clock = { 1L }, scope = backgroundScope)

        vm.load(contactId, stale)
        runCurrent()

        assertEquals("~ Ali", vm.uiState.value.chat?.title)
        assertEquals("+90 555 111 22 33 · Rehberde kayıtlı değil", vm.uiState.value.chat?.subtitle)
    }

    @Test
    fun loadAndLoadMoreFilterSessionsByChatIdNotSenderId() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        var callCount = 0
        fake.onCall("sessions.list") {
            callCount++
            val items = if (callCount == 1) {
                listOf(
                    Session(
                        id = "dm1",
                        chatId = contactId,
                        senderId = contactId,
                        isGroup = false,
                        state = SessionState.ABANDONED,
                        startedAt = 2_000L,
                    ),
                )
            } else {
                listOf(
                    Session(
                        id = "dm2",
                        chatId = contactId,
                        senderId = contactId,
                        isGroup = false,
                        state = SessionState.SENT,
                        startedAt = 1_000L,
                    ),
                )
            }
            json.encodeToJsonElement(
                ListResult.serializer(Session.serializer()),
                ListResult(
                    items = items,
                    nextBefore = if (callCount == 1) 2_000L else null,
                    nextBeforeId = if (callCount == 1) "dm1" else null,
                ),
            )
        }
        val vm = ContactDetailViewModel(api = CoreApi(fake), clock = { 5_000L }, scope = backgroundScope)

        vm.load(contactId, summary)
        runCurrent()

        val firstParams = fake.calls.first { it.method == "sessions.list" }.params as JsonObject
        assertEquals(contactId, firstParams["chatId"]?.jsonPrimitive?.content)
        assertNull(firstParams["senderId"])
        assertEquals(listOf("dm1"), vm.uiState.value.sessions.map { it.id })

        vm.loadMoreSessions()
        runCurrent()

        val secondParams = fake.calls.last { it.method == "sessions.list" }.params as JsonObject
        assertEquals(contactId, secondParams["chatId"]?.jsonPrimitive?.content)
        assertNull(secondParams["senderId"])
        assertEquals(listOf("dm1", "dm2"), vm.uiState.value.sessions.map { it.id })
    }

    @Test
    fun liveSessionUpsertIgnoresGroupSessionsAndAcceptsDmSessions() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = ContactDetailViewModel(api = CoreApi(fake), clock = { 3_000L }, scope = backgroundScope)

        vm.load(contactId, summary)
        runCurrent()
        assertTrue(vm.uiState.value.sessions.isEmpty())

        // Group session by the same sender must be ignored on the contact detail screen.
        fake.emit(
            CoreEvent.SessionUpsert(
                Session(
                    id = "grp-sess",
                    chatId = "120363000001@g.us",
                    senderId = contactId,
                    isGroup = true,
                    state = SessionState.ABANDONED,
                    startedAt = 2_000L,
                ),
            ),
        )
        runCurrent()
        assertTrue(vm.uiState.value.sessions.isEmpty())

        // Direct message session for this contact must be accepted.
        fake.emit(
            CoreEvent.SessionUpsert(
                Session(
                    id = "dm-sess",
                    chatId = contactId,
                    senderId = contactId,
                    isGroup = false,
                    state = SessionState.SENT,
                    startedAt = 2_500L,
                ),
            ),
        )
        runCurrent()
        assertEquals(listOf("dm-sess"), vm.uiState.value.sessions.map { it.id })
    }

    @Test
    fun openedFromGroupFlagIsTrackedAndPreservedAcrossReload() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = ContactDetailViewModel(api = CoreApi(fake), clock = { 1L }, scope = backgroundScope)

        vm.load(contactId, summary, openedFromGroup = true)
        runCurrent()
        assertTrue(vm.uiState.value.openedFromGroup)

        vm.reload()
        runCurrent()
        assertTrue(vm.uiState.value.openedFromGroup)

        vm.load(contactId, summary)
        runCurrent()
        assertFalse(vm.uiState.value.openedFromGroup)
    }
}
