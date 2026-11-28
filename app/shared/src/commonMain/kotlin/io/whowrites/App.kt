package io.whowrites

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreClient
import io.whowrites.core.CoreEvent
import io.whowrites.model.ChatSummary
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.app_name
import io.whowrites.shared.resources.logo
import io.whowrites.shared.resources.nav_chats
import io.whowrites.shared.resources.nav_feed
import io.whowrites.shared.resources.nav_settings
import io.whowrites.ui.screens.ChatsScreen
import io.whowrites.ui.screens.ContactDetailContent
import io.whowrites.ui.screens.FeedScreen
import io.whowrites.ui.screens.GroupPulseContent
import io.whowrites.ui.screens.OnboardingScreen
import io.whowrites.ui.screens.SettingsScreen
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.KurabiyeContainer
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.OnPrimaryContainerBrown
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.WhoWritesTheme
import io.whowrites.util.decodeRouteParam
import io.whowrites.util.encodeRouteParam
import io.whowrites.util.parseDeepLinkContactId
import io.whowrites.viewmodel.AppTab
import io.whowrites.viewmodel.AppViewModel
import io.whowrites.viewmodel.ChatsViewModel
import io.whowrites.viewmodel.ContactDetailViewModel
import io.whowrites.viewmodel.FeedViewModel
import io.whowrites.viewmodel.GroupPulseViewModel
import io.whowrites.viewmodel.OnboardingViewModel
import io.whowrites.viewmodel.RulesViewModel
import io.whowrites.viewmodel.SettingsViewModel
import io.whowrites.viewmodel.TabNavPlan
import io.whowrites.viewmodel.planTopTabNavigation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

object Routes {
    const val FEED = "feed"
    const val CHATS = "chats"
    /** Person or group detail (compact layout); the id decides which screen is shown. */
    const val CONTACT_DETAIL = "contact/{id}"
    const val SETTINGS = "settings"
    const val ONBOARDING = "onboarding"

    fun contactDetail(contactId: String): String = "contact/${encodeRouteParam(contactId)}"
}

private fun isGroupId(id: String): Boolean = id.endsWith("@g.us")

private data class TopTab(
    val tab: AppTab,
    val labelRes: StringResource,
    val icon: ImageVector,
)

private val TopTabs = listOf(
    TopTab(AppTab.FEED, Res.string.nav_feed, Icons.Rounded.Notifications),
    TopTab(AppTab.CHATS, Res.string.nav_chats, Icons.Rounded.Forum),
    TopTab(AppTab.SETTINGS, Res.string.nav_settings, Icons.Rounded.Settings),
)

/**
 * Compatibility overload for platform entrypoints not yet wired with a real [CoreClient]
 * and [PlatformHooks]. Renders the genuine disconnected error state without mock data.
 */
@Composable
fun App(
    modifier: Modifier = Modifier,
) {
    val unboundClient = remember { UnboundCoreClient() }
    val unboundHooks = remember { UnboundPlatformHooks() }
    App(
        client = unboundClient,
        platform = unboundHooks,
        modifier = modifier,
    )
}

@Composable
fun App(
    client: CoreClient,
    platform: PlatformHooks,
    modifier: Modifier = Modifier,
    initialRoute: String? = null,
    pendingDeepLink: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    val api = remember(client) { CoreApi(client) }
    val vmKey = remember(client) { client.hashCode().toString() }

    val appViewModel: AppViewModel = viewModel(key = "app_$vmKey") {
        AppViewModel(
            api = api,
            getPreference = platform::getPreference,
            setPreference = platform::setPreference,
        )
    }
    val sharedRules = appViewModel.ruleEditor
    val feedViewModel: FeedViewModel = viewModel(key = "feed_$vmKey") {
        FeedViewModel(api = api, ruleEditor = sharedRules)
    }
    val chatsViewModel: ChatsViewModel = viewModel(key = "chats_$vmKey") {
        ChatsViewModel(api = api, ruleEditor = sharedRules)
    }
    val contactDetailViewModel: ContactDetailViewModel = viewModel(key = "contact_detail_$vmKey") {
        ContactDetailViewModel(api = api, ruleEditor = sharedRules)
    }
    val groupPulseViewModel: GroupPulseViewModel = viewModel(key = "group_pulse_$vmKey") {
        GroupPulseViewModel(api = api, ruleEditor = sharedRules)
    }
    val rulesViewModel: RulesViewModel = viewModel(key = "rules_$vmKey") {
        RulesViewModel(
            api = api,
            onSettingsUpdated = appViewModel::onSettingsUpdated,
            ruleEditor = sharedRules,
        )
    }
    val settingsViewModel: SettingsViewModel = viewModel(key = "settings_$vmKey") {
        SettingsViewModel(
            api = api,
            onSettingsUpdated = appViewModel::onSettingsUpdated,
            onStatusUpdated = appViewModel::onStatusUpdated,
            onReconnectingChanged = appViewModel::setReconnecting,
        )
    }
    val onboardingViewModel: OnboardingViewModel = viewModel(key = "onboarding_$vmKey") {
        OnboardingViewModel(api = api)
    }

    val appState by appViewModel.uiState.collectAsState()
    val rulesStoreState by sharedRules.state.collectAsState()
    val feedState by feedViewModel.uiState.collectAsState()
    val chatsState by chatsViewModel.uiState.collectAsState()
    val contactDetailState by contactDetailViewModel.uiState.collectAsState()
    val groupPulseState by groupPulseViewModel.uiState.collectAsState()
    val rulesState by rulesViewModel.uiState.collectAsState()
    val settingsState by settingsViewModel.uiState.collectAsState()
    val onboardingState by onboardingViewModel.uiState.collectAsState()

    val isEnglish = appState.settings.language.equals("en", ignoreCase = true)

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val currentDetailRawId = navBackStackEntry?.savedStateHandle?.get<String>("id")

    val feedSearchFocus = remember { FocusRequester() }
    val chatsSearchFocus = remember { FocusRequester() }
    var chatsSearchOpenTick by remember { mutableIntStateOf(0) }

    val initialDeepLinkId = remember(initialRoute) { parseDeepLinkContactId(initialRoute) }
    val initialTopTab = remember(initialRoute) {
        when (initialRoute) {
            Routes.CHATS, Routes.SETTINGS, Routes.FEED -> initialRoute
            else -> Routes.FEED
        }
    }
    val initialStartDestination = remember { initialTopTab }

    var savedTopRoute by rememberSaveable { mutableStateOf(initialTopTab) }
    var savedDetailChatId by rememberSaveable { mutableStateOf(initialDeepLinkId) }
    var savedDetailFromGroup by rememberSaveable { mutableStateOf(false) }
    var settingsEnterToken by rememberSaveable { mutableIntStateOf(0) }
    var initialDeepLinkHandled by rememberSaveable { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, appState.connection) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && appState.connection is ClientConnection.Connected) {
                coroutineScope.launch {
                    sharedRules.refresh(refreshSettings = false)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun navigateTopTab(tab: AppTab) {
        feedViewModel.dismissOverlays()
        appViewModel.selectTab(tab)
        savedTopRoute = tab.route
        savedDetailChatId = null
        savedDetailFromGroup = false
        if (tab == AppTab.SETTINGS) {
            settingsEnterToken++
        }
        when (
            val plan = planTopTabNavigation(
                target = tab,
                currentRoute = currentRoute,
                startDestination = initialStartDestination,
                contactDetailRoute = Routes.CONTACT_DETAIL,
            )
        ) {
            TabNavPlan.Stay -> Unit
            TabNavPlan.PopToChats -> {
                if (!navController.popBackStack(Routes.CHATS, inclusive = false)) {
                    navController.navigate(tab.route) {
                        popUpTo(initialStartDestination) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
            is TabNavPlan.Navigate -> {
                navController.navigate(plan.route) {
                    popUpTo(plan.popUpToRoute) {
                        saveState = plan.saveState
                    }
                    launchSingleTop = plan.launchSingleTop
                    restoreState = plan.restoreState
                }
            }
        }
    }

    fun loadChat(id: String, summary: ChatSummary? = null, openedFromGroup: Boolean = false) {
        if (isGroupId(id)) {
            groupPulseViewModel.load(id, summary)
        } else {
            contactDetailViewModel.load(id, summary, openedFromGroup = openedFromGroup)
        }
    }

    LaunchedEffect(appState.inOnboarding) {
        if (appState.inOnboarding) {
            if (currentRoute != Routes.ONBOARDING) {
                navController.navigate(Routes.ONBOARDING) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else if (currentRoute == Routes.ONBOARDING) {
            onboardingViewModel.reset()
            navController.navigate(Routes.FEED) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(initialDeepLinkId, appState.inOnboarding) {
        if (initialDeepLinkId != null && !initialDeepLinkHandled && !appState.inOnboarding) {
            initialDeepLinkHandled = true
            savedDetailChatId = initialDeepLinkId
            loadChat(initialDeepLinkId)
            navController.navigate(Routes.contactDetail(initialDeepLinkId)) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(pendingDeepLink, appState.inOnboarding) {
        if (pendingDeepLink.isNullOrBlank() || appState.inOnboarding) return@LaunchedEffect
        val contactId = parseDeepLinkContactId(pendingDeepLink)
        if (contactId != null) {
            savedDetailChatId = contactId
            loadChat(contactId)
            navController.navigate(Routes.contactDetail(contactId)) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    WhoWritesTheme {
        Surface(
            modifier = modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || appState.inOnboarding) {
                        return@onPreviewKeyEvent false
                    }
                    when {
                        event.isCtrlPressed && event.key == Key.One -> {
                            navigateTopTab(AppTab.FEED)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Two -> {
                            navigateTopTab(AppTab.CHATS)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Three -> {
                            navigateTopTab(AppTab.SETTINGS)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.F -> {
                            when (currentRoute) {
                                Routes.FEED -> runCatching { feedSearchFocus.requestFocus() }
                                Routes.CHATS -> {
                                    chatsSearchOpenTick++
                                    runCatching { chatsSearchFocus.requestFocus() }
                                }
                            }
                            true
                        }
                        event.key == Key.Escape -> {
                            when {
                                currentRoute == Routes.CONTACT_DETAIL -> {
                                    navController.popBackStack()
                                    true
                                }
                                currentRoute == Routes.FEED && (
                                    feedState.selectedSessionId != null ||
                                        feedState.showPauseSheet ||
                                        feedState.ruleTargetSession != null
                                    ) -> {
                                    feedViewModel.dismissOverlays()
                                    true
                                }
                                currentRoute == Routes.CHATS && chatsState.selectedChatId != null -> {
                                    savedDetailChatId = null
                                    chatsViewModel.selectChat(null)
                                    true
                                }
                                else -> false
                            }
                        }
                        else -> false
                    }
                },
            color = SutBackground,
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isCompact = maxWidth < 600.dp
                val isDualPane = maxWidth >= 1000.dp
                val screenPadding = if (isCompact) {
                    Dimens.ScreenPaddingMobile
                } else {
                    Dimens.ScreenPaddingDesktop
                }
                val showNavigation = !appState.inOnboarding && currentRoute != Routes.ONBOARDING
                val hideBottomBarInDetail = currentRoute == Routes.CONTACT_DETAIL

                var restorationChecked by remember { mutableStateOf(false) }
                LaunchedEffect(restorationChecked, appState.inOnboarding, currentRoute) {
                    if (restorationChecked || appState.inOnboarding || currentRoute == null) return@LaunchedEffect
                    restorationChecked = true
                    if (pendingDeepLink.isNullOrBlank() && initialDeepLinkId == null) {
                        if (currentRoute == Routes.FEED && savedTopRoute != Routes.FEED) {
                            AppTab.fromRoute(savedTopRoute)?.let(appViewModel::selectTab)
                            navController.navigate(savedTopRoute) {
                                popUpTo(initialStartDestination) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        } else {
                            appViewModel.syncTabForRoute(currentRoute)
                        }
                        val detailId = savedDetailChatId
                        if (!detailId.isNullOrBlank()) {
                            if (isDualPane) {
                                chatsViewModel.selectChat(detailId)
                                loadChat(detailId, openedFromGroup = savedDetailFromGroup)
                            } else if (currentRoute != Routes.CONTACT_DETAIL) {
                                loadChat(detailId, openedFromGroup = savedDetailFromGroup)
                                navController.navigate(Routes.contactDetail(detailId)) {
                                    launchSingleTop = true
                                }
                            }
                        }
                    }
                }

                LaunchedEffect(currentRoute, currentDetailRawId, isDualPane) {
                    if (!restorationChecked) return@LaunchedEffect
                    when (currentRoute) {
                        Routes.FEED, Routes.SETTINGS -> {
                            savedTopRoute = currentRoute
                            savedDetailChatId = null
                            appViewModel.syncTabForRoute(currentRoute)
                        }
                        Routes.CHATS -> {
                            savedTopRoute = Routes.CHATS
                            if (!isDualPane) savedDetailChatId = null
                            appViewModel.syncTabForRoute(Routes.CHATS)
                        }
                        Routes.CONTACT_DETAIL -> {
                            savedTopRoute = Routes.CHATS
                            appViewModel.syncTabForRoute(Routes.CHATS)
                            val decoded = currentDetailRawId?.let(::decodeRouteParam)
                            if (!decoded.isNullOrBlank()) {
                                savedDetailChatId = decoded
                            }
                        }
                    }
                }

                val openChat: (String, ChatSummary?, Boolean) -> Unit = { id, summary, openedFromGroup ->
                    feedViewModel.dismissOverlays()
                    chatsViewModel.selectChat(id)
                    loadChat(id, summary, openedFromGroup = openedFromGroup)
                    if (isDualPane) {
                        navigateTopTab(AppTab.CHATS)
                        savedDetailChatId = id
                        savedDetailFromGroup = openedFromGroup
                    } else {
                        savedDetailChatId = id
                        savedDetailFromGroup = openedFromGroup
                        appViewModel.selectTab(AppTab.CHATS)
                        navController.navigate(Routes.contactDetail(id))
                    }
                }

                val chatDetail: @Composable (String, Boolean) -> Unit = { chatId, showBack ->
                    if (isGroupId(chatId)) {
                        GroupPulseContent(
                            uiState = groupPulseState,
                            rulesState = rulesStoreState,
                            screenPadding = screenPadding,
                            showBackButton = showBack,
                            isEnglish = isEnglish,
                            onBack = { navController.popBackStack() },
                            onSetGroupMode = groupPulseViewModel::setGroupMode,
                            onClearGroupRule = groupPulseViewModel::clearGroupRule,
                            onSetParticipantMode = groupPulseViewModel::setParticipantMode,
                            onClearParticipantRule = groupPulseViewModel::clearParticipantRule,
                            onOpenContact = { memberId -> openChat(memberId, null, true) },
                            onLoadMoreSessions = groupPulseViewModel::loadMoreSessions,
                            onDeleteSession = groupPulseViewModel::deleteSession,
                            onRetry = groupPulseViewModel::reload,
                            onOpenWhatsApp = platform::openWhatsApp,
                            onCopyText = platform::copyToClipboard,
                            dismissOverlaysToken = appState.dismissOverlaysToken,
                        )
                    } else {
                        ContactDetailContent(
                            uiState = contactDetailState,
                            rulesState = rulesStoreState,
                            screenPadding = screenPadding,
                            showBackButton = showBack,
                            isEnglish = isEnglish,
                            onBack = { navController.popBackStack() },
                            onSetMode = contactDetailViewModel::setMode,
                            onClearRule = contactDetailViewModel::clearRule,
                            onSetVip = contactDetailViewModel::setVip,
                            onLoadMoreSessions = contactDetailViewModel::loadMoreSessions,
                            onDeleteSession = contactDetailViewModel::deleteSession,
                            onRetry = contactDetailViewModel::reload,
                            onCopyNumber = platform::copyToClipboard,
                            onOpenWhatsAppChat = { digits -> platform.openUrl("https://wa.me/$digits") },
                            dismissOverlaysToken = appState.dismissOverlaysToken,
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    if (showNavigation && !isCompact) {
                        ExpandedNavigationRail(
                            selectedTab = appState.selectedTab,
                            onSelectTab = ::navigateTopTab,
                        )
                        VerticalDivider(color = CardOutline, thickness = Dimens.BorderWidth)
                    }

                    Scaffold(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        containerColor = SutBackground,
                        bottomBar = {
                            if (showNavigation && isCompact && !hideBottomBarInDetail) {
                                CompactBottomBar(
                                    selectedTab = appState.selectedTab,
                                    onSelectTab = ::navigateTopTab,
                                )
                            }
                        },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = initialStartDestination,
                                enterTransition = { fadeIn(animationSpec = tween(180)) },
                                exitTransition = { fadeOut(animationSpec = tween(180)) },
                                popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                                popExitTransition = { fadeOut(animationSpec = tween(180)) },
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                composable(Routes.FEED) {
                                    FeedScreen(
                                        uiState = feedState,
                                        rulesState = rulesStoreState,
                                        connection = appState.connection,
                                        status = appState.status,
                                        isPaused = appState.isPaused,
                                        remainingPauseMs = appState.remainingPauseMs,
                                        isDualPane = isDualPane,
                                        screenPadding = screenPadding,
                                        searchFocusRequester = feedSearchFocus,
                                        isEnglish = isEnglish,
                                        isReconnecting = appState.isReconnecting,
                                        onFilterChange = feedViewModel::setFilter,
                                        onQueryChange = feedViewModel::setQuery,
                                        onClearFilters = feedViewModel::clearFilters,
                                        onSelectSession = feedViewModel::selectSession,
                                        onShowPauseSheetChange = feedViewModel::setShowPauseSheet,
                                        onRuleTargetSessionChange = feedViewModel::setRuleTargetSession,
                                        onLoadMore = feedViewModel::loadMore,
                                        onRetry = {
                                            sharedRules.clearError()
                                            appViewModel.refresh()
                                            feedViewModel.refresh()
                                        },
                                        onDeleteSession = feedViewModel::deleteSession,
                                        onSetQuickRule = feedViewModel::setQuickRuleForSession,
                                        onClearQuickRule = feedViewModel::clearQuickRuleForSession,
                                        onMuteSession = feedViewModel::muteSession,
                                        onUnmuteSession = feedViewModel::unmuteSession,
                                        onToggleQuickVip = feedViewModel::toggleVipForSession,
                                        onOpenContact = { contactId -> openChat(contactId, null, false) },
                                        onCopyText = platform::copyToClipboard,
                                        onOpenWhatsAppChat = { digits ->
                                            if (!digits.isNullOrBlank()) {
                                                platform.openUrl("https://wa.me/$digits")
                                            } else {
                                                platform.openWhatsApp()
                                            }
                                        },
                                        onPauseFor = appViewModel::pauseFor,
                                        onPauseUntilTomorrow = appViewModel::pauseUntilTomorrow,
                                        onResumeNotifications = appViewModel::resumeNotifications,
                                    )
                                }

                                composable(Routes.CHATS) {
                                    ChatsScreen(
                                        uiState = if (isDualPane) chatsState else chatsState.copy(selectedChatId = null),
                                        rulesState = rulesStoreState,
                                        isDualPane = isDualPane,
                                        screenPadding = screenPadding,
                                        searchFocusRequester = chatsSearchFocus,
                                        searchOpenTick = chatsSearchOpenTick,
                                        isEnglish = isEnglish,
                                        onSegmentChange = chatsViewModel::setSegment,
                                        onActiveOnlyChange = chatsViewModel::setActiveOnly,
                                        onQueryChange = chatsViewModel::setQuery,
                                        onSelectChat = { chat -> openChat(chat.id, chat, false) },
                                        onLoadMore = chatsViewModel::loadMore,
                                        onRetry = {
                                            sharedRules.clearError()
                                            chatsViewModel.refresh()
                                        },
                                        onSetMode = chatsViewModel::setMode,
                                        onClearMode = chatsViewModel::clearMode,
                                        onToggleVip = chatsViewModel::toggleVip,
                                        detailContent = {
                                            chatsState.selectedChatId?.let { id -> chatDetail(id, false) }
                                        },
                                    )
                                }

                                composable(
                                    route = Routes.CONTACT_DETAIL,
                                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                                ) { backStackEntry ->
                                    val rawId = backStackEntry.savedStateHandle.get<String>("id").orEmpty()
                                    val chatId = remember(rawId) { decodeRouteParam(rawId) }
                                    LaunchedEffect(chatId) {
                                        if (chatId.isBlank()) return@LaunchedEffect
                                        val loaded = if (isGroupId(chatId)) {
                                            groupPulseState.groupId == chatId
                                        } else {
                                            contactDetailState.contactId == chatId
                                        }
                                        if (!loaded) loadChat(chatId, openedFromGroup = savedDetailFromGroup)
                                    }
                                    chatDetail(chatId, true)
                                }

                                composable(Routes.SETTINGS) {
                                    SettingsScreen(
                                        uiState = settingsState,
                                        rulesState = rulesState,
                                        platform = platform,
                                        screenPadding = screenPadding,
                                        settingsEnterToken = settingsEnterToken,
                                        dismissOverlaysToken = appState.dismissOverlaysToken,
                                        onSetDefaultDmMode = rulesViewModel::setDefaultDmMode,
                                        onSetDefaultGroupMode = rulesViewModel::setDefaultGroupMode,
                                        onSetContactRulesApplyInGroups = rulesViewModel::setContactRulesApplyInGroups,
                                        onUpdateQuietHours = rulesViewModel::updateQuietHours,
                                        onSetRateLimit = rulesViewModel::setRateLimit,
                                        onSetNotifyAudio = rulesViewModel::setNotifyAudio,
                                        onUpdateTiming = rulesViewModel::updateTiming,
                                        onResetTimingDefaults = rulesViewModel::resetTimingDefaults,
                                        onDeleteRule = rulesViewModel::deleteRule,
                                        onRetryRules = rulesViewModel::refresh,
                                        onLogout = settingsViewModel::logout,
                                        onSetSound = settingsViewModel::setSound,
                                        onSetAutostart = settingsViewModel::setAutostart,
                                        onSetRetentionDays = settingsViewModel::setRetentionDays,
                                        onSendTestNotification = settingsViewModel::sendTestNotification,
                                        onExportData = settingsViewModel::exportData,
                                        onDeleteAllHistory = {
                                            settingsViewModel.deleteAllHistory()
                                            feedViewModel.refresh()
                                            chatsViewModel.refresh()
                                        },
                                        onClearFeedback = settingsViewModel::clearFeedback,
                                        onRetry = settingsViewModel::refresh,
                                        onReconnect = {
                                            settingsViewModel.reconnect(platform::reconnectCore)
                                        },
                                    )
                                }

                                composable(Routes.ONBOARDING) {
                                    OnboardingScreen(
                                        uiState = onboardingState,
                                        platform = platform,
                                        onProceedFromWelcome = onboardingViewModel::proceedFromWelcome,
                                        onStartQr = onboardingViewModel::startQrPairing,
                                        onSelectCode = onboardingViewModel::selectCodeMethod,
                                        onPhoneChange = onboardingViewModel::updatePhoneInput,
                                        onRequestCode = onboardingViewModel::requestPairCode,
                                        onBackToMethod = onboardingViewModel::backToMethod,
                                        onProceedToPermissions = onboardingViewModel::proceedToPermissions,
                                        onFinish = {
                                            appViewModel.completeOnboarding()
                                            onboardingViewModel.reset()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sütlü Kahve bottom navigation (`Main.dc.html` + DESIGN v2.2 §K1): 80dp height, Krema surface,
 * 1dp top #EADCC8 outline, selected 56x32 Kurabiye (#E9D3B4) pill, #4A2C17 ExtraBold label.
 */
@Composable
private fun CompactBottomBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
) {
    Surface(
        color = KremaSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
            HorizontalDivider(color = CardOutline, thickness = Dimens.BorderWidth)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.BottomBarHeight)
                    .padding(horizontal = Dimens.Space8, vertical = Dimens.Space8),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopTabs.forEach { item ->
                    val selected = selectedTab == item.tab
                    val label = stringResource(item.labelRes)
                    val contentColor = if (selected) OnPrimaryContainerBrown else MutedText

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectTab(item.tab) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Dimens.Space4, Alignment.CenterVertically),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(Dimens.NavIndicatorWidth)
                                .height(Dimens.NavIndicatorHeight)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) KurabiyeContainer else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = label,
                                tint = contentColor,
                                modifier = Modifier.size(Dimens.IconNav),
                            )
                        }
                        Text(
                            text = label,
                            color = contentColor,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedNavigationRail(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
) {
    NavigationRail(
        modifier = Modifier
            .width(Dimens.NavRailWidth)
            .fillMaxHeight()
            .background(KremaSurface),
        containerColor = KremaSurface,
        header = {
            Spacer(modifier = Modifier.height(Dimens.Space12))
            Image(
                painter = painterResource(Res.drawable.logo),
                contentDescription = stringResource(Res.string.app_name),
                modifier = Modifier.size(38.dp),
            )
            Spacer(modifier = Modifier.height(Dimens.Space16))
        },
    ) {
        TopTabs.forEach { item ->
            val selected = selectedTab == item.tab
            val label = stringResource(item.labelRes)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(item.tab) },
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = label,
                        modifier = Modifier.size(Dimens.IconNav),
                    )
                },
                label = {
                    Text(
                        text = label,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = OnPrimaryContainerBrown,
                    selectedTextColor = OnPrimaryContainerBrown,
                    indicatorColor = KurabiyeContainer,
                    unselectedIconColor = MutedText,
                    unselectedTextColor = MutedText,
                ),
            )
        }
    }
}

private class UnboundCoreClient : CoreClient {
    override val events: SharedFlow<CoreEvent> = MutableSharedFlow()
    override val connection: StateFlow<ClientConnection> =
        MutableStateFlow(ClientConnection.Failed("CoreClient not bound"))

    override suspend fun <T> call(
        method: String,
        params: JsonElement?,
        deserializer: DeserializationStrategy<T>,
    ): T {
        throw IllegalStateException("CoreClient not bound for method $method")
    }

    override fun close() = Unit
}

private class UnboundPlatformHooks : PlatformHooks {
    override fun openWhatsApp() = Unit
    override fun openUrl(url: String) = Unit
    override fun copyToClipboard(text: String) = Unit
    override fun shareText(fileName: String, mime: String, content: String): String? = null
    override fun requestNotificationPermission() = Unit
    override fun isIgnoringBatteryOptimizations(): Boolean? = null
    override fun requestIgnoreBatteryOptimizations() = Unit
    override fun openAutostartSettings() = Unit
    override fun openNotificationChannelSettings() = Unit
    override fun daemonInfo(): String? = null
    override val appVersion: String = "0.0.0"
    override val isDesktop: Boolean = false
}
