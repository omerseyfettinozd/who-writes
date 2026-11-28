package io.whowrites.viewmodel

import io.whowrites.core.CoreApi
import io.whowrites.core.JsonRpcCodec
import io.whowrites.model.ConnState
import io.whowrites.model.ListResult
import io.whowrites.model.Overview
import io.whowrites.model.Rule
import io.whowrites.model.Session
import io.whowrites.model.SessionState
import io.whowrites.model.Settings
import io.whowrites.model.Status
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {

    private val json = JsonRpcCodec.DefaultJson

    @Test
    fun topTabNavigationPlansSaveAndRestoreStateAndDismissesOverlays() = runTest {
        val fake = FakeCoreClient()
        fake.onCall("status.get") {
            json.encodeToJsonElement(Status.serializer(), Status(conn = ConnState.CONNECTED))
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings())
        }
        fake.onCall("rules.list") {
            json.encodeToJsonElement(ListResult.serializer(Rule.serializer()), ListResult())
        }
        fake.onCall("sessions.list") {
            json.encodeToJsonElement(ListResult.serializer(Session.serializer()), ListResult())
        }
        fake.onCall("stats.overview") {
            json.encodeToJsonElement(Overview.serializer(), Overview())
        }

        val api = CoreApi(fake)
        val appVm = AppViewModel(api = api, scope = backgroundScope)
        val feedVm = FeedViewModel(api = api, ruleEditor = appVm.ruleEditor, scope = backgroundScope)
        runCurrent()

        val sample = Session(
            id = "s1",
            chatId = "905551112233@s.whatsapp.net",
            senderId = "905551112233@s.whatsapp.net",
            senderName = "Test Kişi",
            chatName = "Test Kişi",
            state = SessionState.ABANDONED,
            startedAt = 1_000L,
        )

        // Open overlays on Feed (session sheet, pause sheet, rule dialog)
        feedVm.selectSession(sample.id)
        feedVm.setShowPauseSheet(true)
        feedVm.setRuleTargetSession(sample)
        assertEquals(sample.id, feedVm.uiState.value.selectedSessionId)
        assertTrue(feedVm.uiState.value.showPauseSheet)
        assertEquals(sample, feedVm.uiState.value.ruleTargetSession)

        // Dismiss overlays and select Sohbetler tab before navigating
        val beforeToken = appVm.uiState.value.dismissOverlaysToken
        feedVm.dismissOverlays()
        appVm.selectTab(AppTab.CHATS)

        assertNull(feedVm.uiState.value.selectedSessionId)
        assertFalse(feedVm.uiState.value.showPauseSheet)
        assertNull(feedVm.uiState.value.ruleTargetSession)
        assertEquals(AppTab.CHATS, appVm.uiState.value.selectedTab)
        assertTrue(appVm.uiState.value.dismissOverlaysToken > beforeToken)

        // Verify navigation plans across routes
        assertEquals(
            TabNavPlan.Navigate(
                route = AppTab.CHATS.route,
                popUpToRoute = AppTab.FEED.route,
                saveState = true,
                launchSingleTop = true,
                restoreState = true,
            ),
            planTopTabNavigation(target = AppTab.CHATS, currentRoute = AppTab.FEED.route),
        )
        assertEquals(
            TabNavPlan.PopToChats,
            planTopTabNavigation(target = AppTab.CHATS, currentRoute = "contact/{id}"),
        )
        assertEquals(
            TabNavPlan.Navigate(
                route = AppTab.FEED.route,
                popUpToRoute = AppTab.FEED.route,
                saveState = true,
                launchSingleTop = true,
                restoreState = true,
            ),
            planTopTabNavigation(target = AppTab.FEED, currentRoute = AppTab.CHATS.route),
        )
        assertEquals(
            TabNavPlan.Stay,
            planTopTabNavigation(target = AppTab.CHATS, currentRoute = AppTab.CHATS.route),
        )

        // Route sync (e.g. system back button returning to Feed)
        appVm.syncTabForRoute(AppTab.FEED.route)
        assertEquals(AppTab.FEED, appVm.uiState.value.selectedTab)
    }

    @Test
    fun reconnectTransitionsStatusAndInvokesCallbacks() = runTest {
        val fake = FakeCoreClient()
        var currentStatus = Status(conn = ConnState.DISCONNECTED)
        fake.onCall("status.get") {
            json.encodeToJsonElement(Status.serializer(), currentStatus)
        }
        fake.onCall("settings.get") {
            json.encodeToJsonElement(Settings.serializer(), Settings())
        }

        var updatedStatus: Status? = null
        val reconnectingTransitions = mutableListOf<Boolean>()
        var platformTriggered = false

        val settingsVm = SettingsViewModel(
            api = CoreApi(fake),
            onStatusUpdated = { updatedStatus = it },
            onReconnectingChanged = { reconnectingTransitions += it },
            scope = backgroundScope,
        )
        runCurrent()

        currentStatus = Status(conn = ConnState.CONNECTED)
        settingsVm.reconnect { platformTriggered = true }
        runCurrent()

        assertTrue(platformTriggered)
        assertTrue(settingsVm.uiState.value.isReconnecting)
        assertEquals(ConnState.CONNECTING, settingsVm.uiState.value.status.conn)
        assertEquals(1, settingsVm.uiState.value.reconnectTick)

        advanceTimeBy(SettingsViewModel.RECONNECT_TRANSITION_MS + 10L)
        runCurrent()

        assertFalse(settingsVm.uiState.value.isReconnecting)
        assertEquals(ConnState.CONNECTED, settingsVm.uiState.value.status.conn)
        assertEquals(ConnState.CONNECTED, updatedStatus?.conn)
        assertEquals(listOf(true, false), reconnectingTransitions)
    }
}
