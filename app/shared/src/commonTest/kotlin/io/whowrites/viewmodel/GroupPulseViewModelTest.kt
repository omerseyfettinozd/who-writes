package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.ChatSummary
import io.whowrites.model.GroupPulse
import io.whowrites.model.ListResult
import io.whowrites.model.MemberStat
import io.whowrites.model.OkResult
import io.whowrites.model.Rule
import io.whowrites.model.Session
import io.whowrites.model.SessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class GroupPulseViewModelTest {

    private val json = JsonRpcCodec.DefaultJson
    private val groupId = "123@g.us"

    private fun member(id: String, ghost: Int, mode: String? = null) = MemberStat(
        id = id,
        title = "Üye $id",
        subtitle = "+90 5xx",
        ghost = ghost,
        total = ghost,
        mode = mode,
    )

    private fun pulse() = GroupPulse(
        group = ChatSummary(id = groupId, isGroup = true, title = "Aile", subtitle = "3 üye", memberCount = 3),
        leaders = listOf(member("a@s.whatsapp.net", 5), member("b@s.whatsapp.net", 2)),
        members = listOf(member("a@s.whatsapp.net", 5), member("b@s.whatsapp.net", 2), member("c@s.whatsapp.net", 0)),
        heatmap = List(7) { d -> List(24) { h -> if (d == 2 && h == 22) 9 else 0 } },
    )

    private fun session(id: String, startedAt: Long) = Session(
        id = id,
        chatId = groupId,
        senderId = "a@s.whatsapp.net",
        isGroup = true,
        senderTitle = "Üye a",
        chatTitle = "Aile",
        state = SessionState.ABANDONED,
        startedAt = startedAt,
    )

    private fun FakeCoreClient.install(rules: MutableList<Rule> = mutableListOf()) {
        onCall("groups.pulse") { json.encodeToJsonElement(GroupPulse.serializer(), pulse()) }
        onCall("sessions.list") {
            json.encodeToJsonElement(
                ListResult.serializer(Session.serializer()),
                ListResult(items = listOf(session("s1", 1_000L), session("s2", 2_000L))),
            )
        }
        onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult(items = rules.toList()))
        }
        onCall("rules.set") { params ->
            val obj = params as JsonObject
            val rule = Rule(
                id = "r${rules.size + 1}",
                groupId = obj["groupId"]!!.jsonPrimitive.content,
                contactId = obj["contactId"]!!.jsonPrimitive.content,
                mode = obj["mode"]!!.jsonPrimitive.content,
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
    fun loadFetchesPulseAndHistory() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = GroupPulseViewModel(api = CoreApi(fake), clock = { 5_000L }, scope = backgroundScope)

        vm.load(groupId)
        runCurrent()

        val state = vm.uiState.value
        assertEquals(groupId, state.groupId)
        assertEquals("Aile", state.pulse?.group?.title)
        assertEquals(2, state.pulse?.leaders?.size)
        assertEquals(3, state.pulse?.members?.size)
        assertEquals(listOf("s2", "s1"), state.sessions.map { it.id })
        assertEquals(false, state.isLoading)
        val pulseCall = fake.calls.first { it.method == "groups.pulse" }
        assertEquals(groupId, (pulseCall.params as JsonObject)["groupId"]?.jsonPrimitive?.content)
    }

    @Test
    fun setParticipantModeWritesParticipantRuleAndUpdatesMember() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = GroupPulseViewModel(api = CoreApi(fake), scope = backgroundScope)
        vm.load(groupId)
        runCurrent()

        vm.setParticipantMode("b@s.whatsapp.net", "off")
        runCurrent()

        val set = fake.calls.last { it.method == "rules.set" }.params as JsonObject
        assertEquals(groupId, set["groupId"]?.jsonPrimitive?.content)
        assertEquals("b@s.whatsapp.net", set["contactId"]?.jsonPrimitive?.content)
        assertEquals("off", set["mode"]?.jsonPrimitive?.content)
        val member = vm.uiState.value.pulse!!.members.first { it.id == "b@s.whatsapp.net" }
        assertEquals("off", member.mode)
        assertEquals(1, vm.uiState.value.memberRuleCount)
        assertEquals(false, vm.uiState.value.isSaving)

        vm.clearParticipantRule("b@s.whatsapp.net")
        runCurrent()
        assertNull(vm.uiState.value.pulse!!.members.first { it.id == "b@s.whatsapp.net" }.mode)
        assertEquals(0, vm.uiState.value.memberRuleCount)
    }

    @Test
    fun setGroupModeUpdatesGroupSummary() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val vm = GroupPulseViewModel(api = CoreApi(fake), scope = backgroundScope)
        vm.load(groupId)
        runCurrent()

        vm.setGroupMode("log")
        runCurrent()
        assertEquals("log", vm.uiState.value.pulse?.group?.mode)
        val set = fake.calls.last { it.method == "rules.set" }.params as JsonObject
        assertEquals("", set["contactId"]?.jsonPrimitive?.content)

        vm.clearGroupRule()
        runCurrent()
        assertNull(vm.uiState.value.pulse?.group?.mode)
    }

    @Test
    fun loadRefreshesGroupSummaryViaChatsGet() = runTest {
        val fake = FakeCoreClient().also { it.install() }
        val freshGroup = ChatSummary(
            id = groupId,
            isGroup = true,
            title = "Aile Güncel",
            subtitle = "5 üye",
            memberCount = 5,
        )
        fake.onCall("chats.get") {
            json.encodeToJsonElement(ChatSummary.serializer(), freshGroup)
        }
        val vm = GroupPulseViewModel(api = CoreApi(fake), scope = backgroundScope)

        vm.load(groupId)
        runCurrent()

        assertEquals("Aile Güncel", vm.uiState.value.pulse?.group?.title)
        assertEquals(5, vm.uiState.value.pulse?.group?.memberCount)
    }
}
