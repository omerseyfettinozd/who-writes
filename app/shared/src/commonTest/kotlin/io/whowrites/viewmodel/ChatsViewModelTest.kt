package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.ChatSummary
import io.whowrites.model.ChatsResult
import io.whowrites.core.RpcException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChatsViewModelTest {

    private val json = JsonRpcCodec.DefaultJson

    private fun chat(id: String, isGroup: Boolean = false) = ChatSummary(
        id = id,
        isGroup = isGroup,
        title = "Chat $id",
        subtitle = "sub $id",
        ghost = 1,
        total = 1,
    )

    private fun JsonObject?.str(key: String): String? = this?.get(key)?.jsonPrimitive?.content
    private fun JsonObject?.bool(key: String): Boolean? = this?.get(key)?.jsonPrimitive?.booleanOrNull
    private fun JsonObject?.int(key: String): Int? = this?.get(key)?.jsonPrimitive?.intOrNull

    /** 120 people, 7 groups; the query "al" matches 2 people. */
    private fun FakeCoreClient.installChats() {
        val people = (1..120).map { chat("p$it@s.whatsapp.net") }
        val groups = (1..7).map { chat("g$it@g.us", isGroup = true) }
        onCall("chats.list") { params ->
            val obj = params as? JsonObject
            val all = if (obj.str("kind") == "group") groups else people
            val query = obj.str("query")
            val filtered = if (query == "al") all.take(2) else all
            val offset = obj.int("offset") ?: 0
            val limit = obj.int("limit") ?: 100
            json.encodeToJsonElement(
                ChatsResult.serializer(),
                ChatsResult(items = filtered.drop(offset).take(limit), total = filtered.size),
            )
        }
    }

    private fun FakeCoreClient.listCalls(): List<JsonObject?> =
        calls.filter { it.method == "chats.list" && (it.params as? JsonObject).int("limit") != 1 }
            .map { it.params as? JsonObject }

    @Test
    fun loadsFirstPageOfPeopleWithActiveOnlyByDefault() = runTest {
        val fake = FakeCoreClient().also { it.installChats() }
        val vm = ChatsViewModel(api = CoreApi(fake), clock = { 1_000L }, scope = backgroundScope)
        runCurrent()

        val state = vm.uiState.value
        assertEquals(ChatsSegment.PEOPLE, state.segment)
        assertTrue(state.activeOnly)
        assertEquals(50, state.items.size)
        assertEquals(120, state.total)
        assertEquals(120, state.activePeopleCount)
        assertEquals(7, state.activeGroupCount)
        val first = fake.listCalls().first()
        assertEquals("contact", first.str("kind"))
        assertEquals(true, first.bool("activeOnly"))
        assertEquals(0, first.int("offset"))
    }

    @Test
    fun segmentSwitchRequestsGroups() = runTest {
        val fake = FakeCoreClient().also { it.installChats() }
        val vm = ChatsViewModel(api = CoreApi(fake), scope = backgroundScope)
        runCurrent()

        vm.setSegment(ChatsSegment.GROUPS)
        runCurrent()

        assertEquals(ChatsSegment.GROUPS, vm.uiState.value.segment)
        assertEquals(7, vm.uiState.value.items.size)
        assertTrue(vm.uiState.value.items.all { it.isGroup })
        assertEquals("group", fake.listCalls().last().str("kind"))
    }

    @Test
    fun activeOnlySwitchIsSentToCore() = runTest {
        val fake = FakeCoreClient().also { it.installChats() }
        val vm = ChatsViewModel(api = CoreApi(fake), scope = backgroundScope)
        runCurrent()

        vm.setActiveOnly(false)
        runCurrent()

        assertEquals(false, vm.uiState.value.activeOnly)
        assertEquals(false, fake.listCalls().last().bool("activeOnly"))
    }

    @Test
    fun queryIsDebouncedBeforeCallingCore() = runTest {
        val fake = FakeCoreClient().also { it.installChats() }
        val vm = ChatsViewModel(api = CoreApi(fake), scope = backgroundScope)
        runCurrent()
        val before = fake.listCalls().size

        vm.setQuery("a")
        advanceTimeBy(200)
        vm.setQuery("al")
        advanceTimeBy(299)
        runCurrent()
        assertEquals(before, fake.listCalls().size)

        advanceTimeBy(2)
        runCurrent()
        assertEquals(before + 1, fake.listCalls().size)
        assertEquals("al", fake.listCalls().last().str("query"))
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun loadMoreUsesOffsetAndStopsAtTotal() = runTest {
        val fake = FakeCoreClient().also { it.installChats() }
        val vm = ChatsViewModel(api = CoreApi(fake), scope = backgroundScope)
        runCurrent()
        assertTrue(vm.uiState.value.hasMore)

        vm.loadMore()
        runCurrent()
        assertEquals(100, vm.uiState.value.items.size)
        assertEquals(50, fake.listCalls().last().int("offset"))

        vm.loadMore()
        runCurrent()
        assertEquals(120, vm.uiState.value.items.size)
        assertEquals(100, fake.listCalls().last().int("offset"))
        assertEquals(120, vm.uiState.value.items.map { it.id }.toSet().size)

        val callsAfter = fake.listCalls().size
        vm.loadMore()
        runCurrent()
        assertEquals(callsAfter, fake.listCalls().size)
    }

    @Test
    fun countsUpdateWhenActiveOnlyToggles() = runTest {
        val fake = FakeCoreClient()
        val activePeople = (1..5).map { chat("ap$it@s.whatsapp.net") }
        val allPeople = (1..120).map { chat("p$it@s.whatsapp.net") }
        val activeGroups = listOf(chat("ag1@g.us", isGroup = true))
        val allGroups = (1..7).map { chat("g$it@g.us", isGroup = true) }

        fake.onCall("chats.list") { params ->
            val obj = params as? JsonObject
            val activeOnly = obj.bool("activeOnly") ?: true
            val isGroup = obj.str("kind") == "group"
            val list = when {
                isGroup && activeOnly -> activeGroups
                isGroup -> allGroups
                activeOnly -> activePeople
                else -> allPeople
            }
            val offset = obj.int("offset") ?: 0
            val limit = obj.int("limit") ?: 100
            json.encodeToJsonElement(
                ChatsResult.serializer(),
                ChatsResult(items = list.drop(offset).take(limit), total = list.size),
            )
        }

        val vm = ChatsViewModel(api = CoreApi(fake), scope = backgroundScope)
        runCurrent()
        assertEquals(5, vm.uiState.value.activePeopleCount)
        assertEquals(1, vm.uiState.value.activeGroupCount)

        vm.setActiveOnly(false)
        runCurrent()
        assertEquals(120, vm.uiState.value.activePeopleCount)
        assertEquals(7, vm.uiState.value.activeGroupCount)

        vm.setActiveOnly(true)
        runCurrent()
        assertEquals(5, vm.uiState.value.activePeopleCount)
        assertEquals(1, vm.uiState.value.activeGroupCount)
    }

    @Test
    fun cancelledLoadDoesNotProduceErrorState() = runTest {
        val fake = FakeCoreClient()
        fake.onCall("chats.list") { throw CancellationException("s52 was cancelled") }
        val vm = ChatsViewModel(api = CoreApi(fake), scope = backgroundScope)
        runCurrent()

        assertNull(vm.uiState.value.error)
    }

    @Test
    fun rpcErrorIsTurkishAndClearsAfterSuccessfulReload() = runTest {
        val fake = FakeCoreClient()
        fake.onCall("chats.list") { throw RpcException(1003, "raw english failure") }
        val vm = ChatsViewModel(api = CoreApi(fake), scope = backgroundScope)
        runCurrent()
        assertEquals(CoreErrors.WHATSAPP_ERROR, vm.uiState.value.error)

        fake.installChats()
        vm.setSegment(ChatsSegment.GROUPS)
        runCurrent()
        assertNull(vm.uiState.value.error)
    }
}
