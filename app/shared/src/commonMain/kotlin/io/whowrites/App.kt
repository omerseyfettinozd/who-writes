package io.whowrites

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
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
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.app_name
import io.whowrites.shared.resources.logo
import io.whowrites.shared.resources.nav_contacts
import io.whowrites.shared.resources.nav_feed
import io.whowrites.shared.resources.nav_rules
import io.whowrites.shared.resources.nav_settings
import io.whowrites.ui.screens.ContactDetailContent
import io.whowrites.ui.screens.ContactsScreen
import io.whowrites.ui.screens.FeedScreen
import io.whowrites.ui.screens.OnboardingScreen
import io.whowrites.ui.screens.RulesScreen
import io.whowrites.ui.screens.SettingsScreen
import io.whowrites.ui.theme.AccentBlue
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.WhoWritesTheme
import io.whowrites.util.decodeRouteParam
import io.whowrites.util.encodeRouteParam
import io.whowrites.util.parseDeepLinkContactId
import io.whowrites.viewmodel.AppViewModel
import io.whowrites.viewmodel.ContactDetailViewModel
import io.whowrites.viewmodel.ContactsViewModel
import io.whowrites.viewmodel.FeedViewModel
import io.whowrites.viewmodel.OnboardingViewModel
import io.whowrites.viewmodel.RulesViewModel
import io.whowrites.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

object Routes {
    const val FEED = "feed"
    const val CONTACTS = "contacts"
    const val CONTACT_DETAIL = "contact/{id}"
    const val RULES = "rules"
    const val SETTINGS = "settings"
    const val ONBOARDING = "onboarding"

    fun contactDetail(contactId: String): String = "contact/${encodeRouteParam(contactId)}"
}

private data class TopTab(
    val route: String,
    val labelRes: StringResource,
    val icon: ImageVector,
)

private val TopTabs = listOf(
    TopTab(Routes.FEED, Res.string.nav_feed, Icons.Rounded.Notifications),
    TopTab(Routes.CONTACTS, Res.string.nav_contacts, Icons.Rounded.People),
    TopTab(Routes.RULES, Res.string.nav_rules, Icons.Rounded.Tune),
    TopTab(Routes.SETTINGS, Res.string.nav_settings, Icons.Rounded.Settings),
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
        AppViewModel(api = api)
    }
    val feedViewModel: FeedViewModel = viewModel(key = "feed_$vmKey") {
        FeedViewModel(api = api)
    }
    val contactsViewModel: ContactsViewModel = viewModel(key = "contacts_$vmKey") {
        ContactsViewModel(api = api)
    }
    val contactDetailViewModel: ContactDetailViewModel = viewModel(key = "contact_detail_$vmKey") {
        ContactDetailViewModel(api = api)
    }
    val rulesViewModel: RulesViewModel = viewModel(key = "rules_$vmKey") {
        RulesViewModel(
            api = api,
            onSettingsUpdated = appViewModel::onSettingsUpdated,
        )
    }
    val settingsViewModel: SettingsViewModel = viewModel(key = "settings_$vmKey") {
        SettingsViewModel(
            api = api,
            onSettingsUpdated = appViewModel::onSettingsUpdated,
        )
    }
    val onboardingViewModel: OnboardingViewModel = viewModel(key = "onboarding_$vmKey") {
        OnboardingViewModel(api = api)
    }

    val appState by appViewModel.uiState.collectAsState()
    val feedState by feedViewModel.uiState.collectAsState()
    val contactsState by contactsViewModel.uiState.collectAsState()
    val contactDetailState by contactDetailViewModel.uiState.collectAsState()
    val rulesState by rulesViewModel.uiState.collectAsState()
    val settingsState by settingsViewModel.uiState.collectAsState()
    val onboardingState by onboardingViewModel.uiState.collectAsState()

    val isEnglish = appState.settings.language.equals("en", ignoreCase = true)

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val feedSearchFocus = remember { FocusRequester() }
    val contactsSearchFocus = remember { FocusRequester() }

    val resolvedInitialRoute = remember(initialRoute) {
        when {
            initialRoute.isNullOrBlank() -> Routes.FEED
            parseDeepLinkContactId(initialRoute) != null -> {
                Routes.contactDetail(parseDeepLinkContactId(initialRoute)!!)
            }
            else -> initialRoute
        }
    }

    fun navigateTopTab(route: String) {
        if (currentRoute == route) return
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Automatically enter/leave onboarding based on connection status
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

    // Handle incoming deep links (`whowrites://contact/<id>`)
    LaunchedEffect(pendingDeepLink, appState.inOnboarding) {
        if (pendingDeepLink.isNullOrBlank() || appState.inOnboarding) return@LaunchedEffect
        val contactId = parseDeepLinkContactId(pendingDeepLink)
        if (contactId != null) {
            contactDetailViewModel.load(contactId)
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
                            navigateTopTab(Routes.FEED)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Two -> {
                            navigateTopTab(Routes.CONTACTS)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Three -> {
                            navigateTopTab(Routes.RULES)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Four -> {
                            navigateTopTab(Routes.SETTINGS)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.F -> {
                            when (currentRoute) {
                                Routes.FEED -> runCatching { feedSearchFocus.requestFocus() }
                                Routes.CONTACTS -> runCatching { contactsSearchFocus.requestFocus() }
                            }
                            true
                        }
                        event.key == Key.Escape -> {
                            when {
                                currentRoute == Routes.CONTACT_DETAIL -> {
                                    navController.popBackStack()
                                    true
                                }
                                currentRoute == Routes.FEED && feedState.selectedSessionId != null -> {
                                    feedViewModel.selectSession(null)
                                    true
                                }
                                currentRoute == Routes.CONTACTS && contactsState.selectedContactId != null -> {
                                    contactsViewModel.selectContact(null)
                                    true
                                }
                                else -> false
                            }
                        }
                        else -> false
                    }
                },
            color = BgMain,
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

                val navHostContent: @Composable (Modifier) -> Unit = { hostModifier ->
                    NavHost(
                        navController = navController,
                        startDestination = if (appState.inOnboarding) Routes.ONBOARDING else resolvedInitialRoute,
                        enterTransition = { fadeIn(animationSpec = tween(180)) },
                        exitTransition = { fadeOut(animationSpec = tween(180)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                        popExitTransition = { fadeOut(animationSpec = tween(180)) },
                        modifier = hostModifier,
                    ) {
                        composable(Routes.FEED) {
                            FeedScreen(
                                uiState = feedState,
                                connection = appState.connection,
                                status = appState.status,
                                isPaused = appState.isPaused,
                                remainingPauseMs = appState.remainingPauseMs,
                                isDualPane = isDualPane,
                                screenPadding = screenPadding,
                                searchFocusRequester = feedSearchFocus,
                                isEnglish = isEnglish,
                                onFilterChange = feedViewModel::setFilter,
                                onQueryChange = feedViewModel::setQuery,
                                onSelectSession = feedViewModel::selectSession,
                                onLoadMore = feedViewModel::loadMore,
                                onRetry = {
                                    appViewModel.refresh()
                                    feedViewModel.refresh()
                                },
                                onDeleteSession = feedViewModel::deleteSession,
                                onSetQuickRule = feedViewModel::setQuickRuleForSession,
                                onOpenContact = { contactId ->
                                    if (isDualPane) {
                                        contactsViewModel.selectContact(contactId)
                                        contactDetailViewModel.load(contactId)
                                        navigateTopTab(Routes.CONTACTS)
                                    } else {
                                        contactDetailViewModel.load(contactId)
                                        navController.navigate(Routes.contactDetail(contactId))
                                    }
                                },
                                onResumeNotifications = appViewModel::resumeNotifications,
                            )
                        }

                        composable(Routes.CONTACTS) {
                            ContactsScreen(
                                uiState = contactsState,
                                detailUiState = contactDetailState,
                                nowMs = feedState.nowMs,
                                isDualPane = isDualPane,
                                screenPadding = screenPadding,
                                searchFocusRequester = contactsSearchFocus,
                                isEnglish = isEnglish,
                                onSegmentChange = contactsViewModel::setSegment,
                                onSortChange = contactsViewModel::setSort,
                                onQueryChange = contactsViewModel::setQuery,
                                onSelectContact = { contactId ->
                                    contactsViewModel.selectContact(contactId)
                                    contactDetailViewModel.load(contactId)
                                    if (!isDualPane) {
                                        navController.navigate(Routes.contactDetail(contactId))
                                    }
                                },
                                onRetry = contactsViewModel::refresh,
                                onDetailSetMode = { mode ->
                                    contactDetailViewModel.setMode(mode)
                                    contactsViewModel.refresh()
                                    rulesViewModel.refresh()
                                },
                                onDetailClearRule = {
                                    contactDetailViewModel.clearRule()
                                    contactsViewModel.refresh()
                                    rulesViewModel.refresh()
                                },
                                onDetailSetVip = { vip ->
                                    contactDetailViewModel.setVip(vip)
                                    contactsViewModel.refresh()
                                    rulesViewModel.refresh()
                                },
                                onDetailSetParticipantRule = { pid, mode ->
                                    contactDetailViewModel.setParticipantRule(pid, mode)
                                    rulesViewModel.refresh()
                                },
                                onDetailDeleteParticipantRule = { ruleId ->
                                    contactDetailViewModel.deleteParticipantRule(ruleId)
                                    rulesViewModel.refresh()
                                },
                                onDetailLoadMoreSessions = contactDetailViewModel::loadMoreSessions,
                                onDetailDeleteSession = contactDetailViewModel::deleteSession,
                                onDetailRetry = {
                                    contactsState.selectedContactId?.let(contactDetailViewModel::load)
                                },
                            )
                        }

                        composable(
                            route = Routes.CONTACT_DETAIL,
                            arguments = listOf(navArgument("id") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val rawId = backStackEntry.savedStateHandle.get<String>("id").orEmpty()
                            val contactId = remember(rawId) { decodeRouteParam(rawId) }
                            LaunchedEffect(contactId) {
                                if (contactId.isNotBlank() && contactDetailState.contactId != contactId) {
                                    contactDetailViewModel.load(contactId)
                                }
                            }
                            ContactDetailContent(
                                uiState = contactDetailState,
                                screenPadding = screenPadding,
                                showBackButton = true,
                                isEnglish = isEnglish,
                                onBack = { navController.popBackStack() },
                                onSetMode = { mode ->
                                    contactDetailViewModel.setMode(mode)
                                    contactsViewModel.refresh()
                                    rulesViewModel.refresh()
                                },
                                onClearRule = {
                                    contactDetailViewModel.clearRule()
                                    contactsViewModel.refresh()
                                    rulesViewModel.refresh()
                                },
                                onSetVip = { vip ->
                                    contactDetailViewModel.setVip(vip)
                                    contactsViewModel.refresh()
                                    rulesViewModel.refresh()
                                },
                                onSetParticipantRule = { pid, mode ->
                                    contactDetailViewModel.setParticipantRule(pid, mode)
                                    rulesViewModel.refresh()
                                },
                                onDeleteParticipantRule = { ruleId ->
                                    contactDetailViewModel.deleteParticipantRule(ruleId)
                                    rulesViewModel.refresh()
                                },
                                onLoadMoreSessions = contactDetailViewModel::loadMoreSessions,
                                onDeleteSession = contactDetailViewModel::deleteSession,
                                onRetry = { contactDetailViewModel.load(contactId) },
                            )
                        }

                        composable(Routes.RULES) {
                            RulesScreen(
                                uiState = rulesState,
                                screenPadding = screenPadding,
                                isEnglish = isEnglish,
                                onSetDefaultDmMode = rulesViewModel::setDefaultDmMode,
                                onSetDefaultGroupMode = rulesViewModel::setDefaultGroupMode,
                                onSetContactRulesApplyInGroups = rulesViewModel::setContactRulesApplyInGroups,
                                onUpdateQuietHours = rulesViewModel::updateQuietHours,
                                onPauseFor = rulesViewModel::pauseFor,
                                onPauseUntilTomorrow = rulesViewModel::pauseUntilTomorrow,
                                onResumePause = rulesViewModel::resumePause,
                                onSetRateLimit = rulesViewModel::setRateLimit,
                                onSetNotifyAudio = rulesViewModel::setNotifyAudio,
                                onUpdateTiming = rulesViewModel::updateTiming,
                                onResetTimingDefaults = rulesViewModel::resetTimingDefaults,
                                onDeleteRule = { id ->
                                    rulesViewModel.deleteRule(id)
                                    contactsViewModel.refresh()
                                },
                                onRetry = rulesViewModel::refresh,
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                uiState = settingsState,
                                platform = platform,
                                screenPadding = screenPadding,
                                onLogout = settingsViewModel::logout,
                                onSetSound = settingsViewModel::setSound,
                                onSetAutostart = settingsViewModel::setAutostart,
                                onSetRetentionDays = settingsViewModel::setRetentionDays,
                                onSendTestNotification = settingsViewModel::sendTestNotification,
                                onExportData = settingsViewModel::exportData,
                                onDeleteAllHistory = {
                                    settingsViewModel.deleteAllHistory()
                                    feedViewModel.refresh()
                                },
                                onClearFeedback = settingsViewModel::clearFeedback,
                                onRetry = settingsViewModel::refresh,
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

                if (isCompact) {
                    Scaffold(
                        containerColor = BgMain,
                        bottomBar = {
                            if (showNavigation) {
                                CompactBottomBar(
                                    currentRoute = currentRoute,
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
                            navHostContent(Modifier.fillMaxSize())
                        }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (showNavigation) {
                            ExpandedNavigationRail(
                                currentRoute = currentRoute,
                                onSelectTab = ::navigateTopTab,
                            )
                            VerticalDivider(color = StrokeSubtle, thickness = Dimens.BorderWidth)
                        }
                        navHostContent(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactBottomBar(
    currentRoute: String?,
    onSelectTab: (String) -> Unit,
) {
    val activeTopRoute = if (currentRoute == Routes.CONTACT_DETAIL) Routes.CONTACTS else currentRoute
    androidx.compose.foundation.layout.Column {
        HorizontalDivider(color = StrokeSubtle, thickness = Dimens.BorderWidth)
        NavigationBar(
            containerColor = BgSurface,
            tonalElevation = 0.dp,
        ) {
            TopTabs.forEach { tab ->
                val selected = activeTopRoute == tab.route
                val label = stringResource(tab.labelRes)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab.route) },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = label,
                            modifier = Modifier.size(Dimens.IconNav),
                        )
                    },
                    label = { Text(text = label) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentCyan,
                        selectedTextColor = AccentCyan,
                        indicatorColor = AccentBlue.copy(alpha = 0.22f),
                        unselectedIconColor = TextMuted,
                        unselectedTextColor = TextMuted,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ExpandedNavigationRail(
    currentRoute: String?,
    onSelectTab: (String) -> Unit,
) {
    val activeTopRoute = if (currentRoute == Routes.CONTACT_DETAIL) Routes.CONTACTS else currentRoute
    NavigationRail(
        modifier = Modifier
            .width(Dimens.NavRailWidth)
            .fillMaxHeight()
            .background(BgSurface),
        containerColor = BgSurface,
        header = {
            Spacer(modifier = Modifier.height(Dimens.Space12))
            Image(
                painter = painterResource(Res.drawable.logo),
                contentDescription = stringResource(Res.string.app_name),
                modifier = Modifier.size(36.dp),
            )
            Spacer(modifier = Modifier.height(Dimens.Space16))
        },
    ) {
        TopTabs.forEach { tab ->
            val selected = activeTopRoute == tab.route
            val label = stringResource(tab.labelRes)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab.route) },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = label,
                        modifier = Modifier.size(Dimens.IconNav),
                    )
                },
                label = { Text(text = label) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = AccentCyan,
                    selectedTextColor = AccentCyan,
                    indicatorColor = AccentBlue.copy(alpha = 0.22f),
                    unselectedIconColor = TextMuted,
                    unselectedTextColor = TextMuted,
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
    override fun copyToClipboard(text: String) = Unit
    override fun requestNotificationPermission() = Unit
    override fun isIgnoringBatteryOptimizations(): Boolean? = null
    override fun requestIgnoreBatteryOptimizations() = Unit
    override fun openAutostartSettings() = Unit
    override fun openNotificationChannelSettings() = Unit
    override fun daemonInfo(): String? = null
    override val appVersion: String = "0.0.0"
    override val isDesktop: Boolean = false
}
