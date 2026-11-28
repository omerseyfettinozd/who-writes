package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.ListResult
import io.whowrites.model.Overview
import io.whowrites.model.PeriodCounts
import io.whowrites.model.Session
import io.whowrites.model.SessionMedia
import io.whowrites.model.SessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelTest {

    private val json = JsonRpcCodec.DefaultJson

    private fun sampleSession(
        id: String,
        senderName: String = "Mehmet",
        state: String = SessionState.ABANDONED,
        startedAt: Long = 1_700_000_000_000L,
        media: String = SessionMedia.TEXT,
        isGroup: Boolean = false,
    ) = Session(
        id = id,
        chatId = if (isGroup) "123@g.us" else "905551112233@s.whatsapp.net",
        senderId = "905551112233@s.whatsapp.net",
        isGroup = isGroup,
        chatName = if (isGroup) "Aile Grubu" else senderName,
        senderName = senderName,
        media = media,
        state = state,
        startedAt = startedAt,
        lastSignalAt = startedAt + 5_000L,
        signals = 3,
        typedMs = 14_000L,
    )

    @Test
    fun paginationLoadsNextPageWithBeforeCursor() = runTest {
        val fake = FakeCoreClient()
        val page1 = listOf(
            sampleSession("s3", startedAt = 3000L),
            sampleSession("s2", startedAt = 2000L),
        )
        val page2 = listOf(
            sampleSession("s2", startedAt = 2000L), // duplicate to test deduplication
            sampleSession("s1", startedAt = 1000L),
        )

        fake.onCall("sessions.list") { params ->
            val obj = params as? JsonObject
            val filter = obj?.get("filter")?.jsonPrimitive?.content
            val before = obj?.get("before")?.jsonPrimitive?.longOrNull
            val result = when {
                filter == "live" -> ListResult(items = emptyList(), nextBefore = null)
                before == null -> ListResult(items = page1, nextBefore = 2000L)
                before == 2000L -> ListResult(items = page2, nextBefore = null)
                else -> ListResult(items = emptyList(), nextBefore = null)
            }
            json.encodeToJsonElement(ListResult.serializer(Session.serializer()), result)
        }
        fake.onCall("stats.overview") {
            json.encodeToJsonElement(
                Overview.serializer(),
                Overview(today = PeriodCounts(total = 12, ghost = 4, sent = 8)),
            )
        }

        val vm = FeedViewModel(api = CoreApi(fake), clock = { 10_000L }, scope = backgroundScope)
        runCurrent()

        assertEquals(listOf("s3", "s2"), vm.uiState.value.items.map { it.id })
        assertEquals(2000L, vm.uiState.value.nextBefore)
        assertEquals(12, vm.uiState.value.overview?.today?.total)

        vm.loadMore()
        runCurrent()

        assertEquals(listOf("s3", "s2", "s1"), vm.uiState.value.items.map { it.id })
        assertNull(vm.uiState.value.nextBefore)
    }

    @Test
    fun secondPageRequestCarriesBeforeAndBeforeId() = runTest {
        val fake = FakeCoreClient()
        val requests = mutableListOf<JsonObject?>()
        fake.onCall("sessions.list") { params ->
            val obj = params as? JsonObject
            val filter = obj?.get("filter")?.jsonPrimitive?.content
            val result = when {
                filter == "live" -> ListResult<Session>()
                obj?.get("before") == null -> {
                    requests += obj
                    ListResult(
                        items = listOf(sampleSession("s3", startedAt = 2000L), sampleSession("s2", startedAt = 2000L)),
                        nextBefore = 2000L,
                        nextBeforeId = "s2",
                    )
                }
                else -> {
                    requests += obj
                    ListResult(items = listOf(sampleSession("s1", startedAt = 1000L)))
                }
            }
            json.encodeToJsonElement(ListResult.serializer(Session.serializer()), result)
        }
        fake.onCall("stats.overview") {
            json.encodeToJsonElement(Overview.serializer(), Overview())
        }

        val vm = FeedViewModel(api = CoreApi(fake), clock = { 10_000L }, scope = backgroundScope)
        runCurrent()
        assertEquals("s2", vm.uiState.value.nextBeforeId)

        vm.loadMore()
        runCurrent()

        assertEquals(2, requests.size)
        assertNull(requests[0]?.get("beforeId"))
        assertEquals(2000L, requests[1]?.get("before")?.jsonPrimitive?.longOrNull)
        assertEquals("s2", requests[1]?.get("beforeId")?.jsonPrimitive?.content)
        assertEquals(listOf("s3", "s2", "s1"), vm.uiState.value.items.map { it.id })
        assertNull(vm.uiState.value.nextBeforeId)
    }

    @Test
    fun liveSessionUpsertUpdatesLiveStripSortingFilterAndTicksClock() = runTest {
        var fakeClock = 50_000L
        val fake = FakeCoreClient()

        fake.onCall("sessions.list") { params ->
            val filter = (params as? JsonObject)?.get("filter")?.jsonPrimitive?.content
            val items = when (filter) {
                "ghost" -> listOf(sampleSession("s_old", state = SessionState.ABANDONED, startedAt = 10_000L))
                "live" -> emptyList()
                else -> listOf(sampleSession("s_old", state = SessionState.ABANDONED, startedAt = 10_000L))
            }
            json.encodeToJsonElement(
                ListResult.serializer(Session.serializer()),
                ListResult(items = items, nextBefore = null),
            )
        }
        fake.onCall("stats.overview") {
            json.encodeToJsonElement(Overview.serializer(), Overview())
        }

        val vm = FeedViewModel(api = CoreApi(fake), clock = { fakeClock }, scope = backgroundScope)
        runCurrent()

        // New live session arrives via event -> enters live strip and prepends to ALL list
        val liveStart = sampleSession("s_live", senderName = "Ayşe", state = SessionState.COMPOSING, startedAt = 48_000L)
        fake.emit(CoreEvent.SessionUpsert(liveStart))
        runCurrent()

        assertEquals(listOf("s_live", "s_old"), vm.uiState.value.items.map { it.id })
        assertEquals(listOf("s_live"), vm.uiState.value.liveSessions.map { it.id })

        // 1-second live tick advances nowMs
        fakeClock = 51_000L
        advanceTimeBy(FeedViewModel.LIVE_TICK_MS + 10L)
        assertEquals(51_000L, vm.uiState.value.nowMs)

        // Switch filter to GHOST: only abandoned sessions appear; live session closes as abandoned -> enters GHOST list
        vm.setFilter(FeedFilter.GHOST)
        runCurrent()
        assertEquals(listOf("s_old"), vm.uiState.value.items.map { it.id })

        val abandoned = liveStart.copy(state = SessionState.ABANDONED, endedAt = 55_000L, typedMs = 7_000L)
        fake.emit(CoreEvent.SessionUpsert(abandoned))
        runCurrent()

        assertTrue(vm.uiState.value.liveSessions.isEmpty())
        assertEquals(listOf("s_live", "s_old"), vm.uiState.value.items.map { it.id })

        // Late message corrects ABANDONED -> SENT: removed from GHOST filter automatically
        val corrected = abandoned.copy(state = SessionState.SENT, reason = "late_message")
        fake.emit(CoreEvent.SessionUpsert(corrected))
        runCurrent()

        assertEquals(listOf("s_old"), vm.uiState.value.items.map { it.id })
    }

    @Test
    fun searchQueryIsDebouncedBy300Ms() = runTest {
        val fake = FakeCoreClient()
        val seenQueries = mutableListOf<String?>()

        fake.onCall("sessions.list") { params ->
            val obj = params as? JsonObject
            val filter = obj?.get("filter")?.jsonPrimitive?.content
            if (filter != "live") {
                seenQueries.add(obj?.get("query")?.jsonPrimitive?.content)
            }
            json.encodeToJsonElement(
                ListResult.serializer(Session.serializer()),
                ListResult(items = emptyList(), nextBefore = null),
            )
        }
        fake.onCall("stats.overview") {
            json.encodeToJsonElement(Overview.serializer(), Overview())
        }

        val vm = FeedViewModel(api = CoreApi(fake), clock = { 1_000L }, scope = backgroundScope)
        runCurrent()
        seenQueries.clear()

        vm.setQuery("m")
        advanceTimeBy(100L)
        vm.setQuery("meh")
        advanceTimeBy(100L)
        vm.setQuery("mehmet")
        advanceTimeBy(200L)
        assertTrue(seenQueries.isEmpty(), "Should not query before 300ms debounce elapses")

        advanceTimeBy(150L)
        assertEquals(listOf<String?>("mehmet"), seenQueries)
    }

    @Test
    fun emptyStateDistinguishesNoSessionsFromFilteredEmptyAndClearsFilters() = runTest {
        val fake = FakeCoreClient()
        var currentSessions = emptyList<Session>()

        fake.onCall("sessions.list") { params ->
            val obj = params as? JsonObject
            val filter = obj?.get("filter")?.jsonPrimitive?.content
            val query = obj?.get("query")?.jsonPrimitive?.content
            val items = when {
                filter == "live" -> emptyList()
                filter == "all" && query.isNullOrBlank() -> currentSessions
                else -> emptyList()
            }
            json.encodeToJsonElement(
                ListResult.serializer(Session.serializer()),
                ListResult(items = items, nextBefore = null),
            )
        }
        fake.onCall("stats.overview") {
            json.encodeToJsonElement(Overview.serializer(), Overview())
        }

        val vm = FeedViewModel(api = CoreApi(fake), clock = { 1_000L }, scope = backgroundScope)
        runCurrent()

        // No sessions at all -> NO_SESSIONS
        assertEquals(FeedEmptyState.NO_SESSIONS, vm.uiState.value.emptyState)

        // Sessions exist, filter returns empty -> NO_MATCHES
        currentSessions = listOf(sampleSession("s1"))
        vm.setFilter(FeedFilter.GHOST)
        runCurrent()
        assertEquals(FeedEmptyState.NO_MATCHES, vm.uiState.value.emptyState)

        // Search query returns empty -> NO_MATCHES
        vm.clearFilters()
        runCurrent()
        assertEquals(FeedEmptyState.NONE, vm.uiState.value.emptyState)
        assertEquals(listOf("s1"), vm.uiState.value.items.map { it.id })

        vm.setQuery("olmayan")
        advanceTimeBy(FeedViewModel.SEARCH_DEBOUNCE_MS + 10L)
        runCurrent()
        assertEquals(FeedEmptyState.NO_MATCHES, vm.uiState.value.emptyState)

        // Clearing filters resets both filter and query and restores items immediately
        vm.clearFilters()
        runCurrent()
        assertEquals(FeedFilter.ALL, vm.uiState.value.filter)
        assertEquals("", vm.uiState.value.query)
        assertEquals(FeedEmptyState.NONE, vm.uiState.value.emptyState)
        assertEquals(listOf("s1"), vm.uiState.value.items.map { it.id })
    }
}
