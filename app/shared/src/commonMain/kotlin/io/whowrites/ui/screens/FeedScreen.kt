package io.whowrites.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import io.whowrites.core.ClientConnection
import io.whowrites.model.ConnState
import io.whowrites.model.Session
import io.whowrites.model.Status
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.empty_feed_clear_filters
import io.whowrites.shared.resources.empty_feed_filtered_subtitle
import io.whowrites.shared.resources.empty_feed_filtered_title
import io.whowrites.shared.resources.empty_feed_subtitle
import io.whowrites.shared.resources.empty_feed_title
import io.whowrites.shared.resources.feed_filter_all
import io.whowrites.shared.resources.feed_filter_audio
import io.whowrites.shared.resources.feed_filter_ghost
import io.whowrites.shared.resources.feed_filter_groups
import io.whowrites.shared.resources.feed_filter_live
import io.whowrites.shared.resources.feed_filter_sent
import io.whowrites.shared.resources.feed_live_strip_title
import io.whowrites.shared.resources.feed_select_prompt_subtitle
import io.whowrites.shared.resources.feed_select_prompt_title
import io.whowrites.shared.resources.feed_summary
import io.whowrites.shared.resources.feed_title
import io.whowrites.shared.resources.status_connecting
import io.whowrites.shared.resources.status_disconnected
import io.whowrites.shared.resources.status_listening
import io.whowrites.shared.resources.status_paused_remaining
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.EmptyStateView
import io.whowrites.ui.components.FilterChipRow
import io.whowrites.ui.components.LiveSessionChip
import io.whowrites.ui.components.PauseSheetContent
import io.whowrites.ui.components.QuickRuleDialog
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SessionCard
import io.whowrites.ui.components.SessionDetailBottomSheet
import io.whowrites.ui.components.SessionDetailContent
import io.whowrites.ui.components.StatusPill
import io.whowrites.ui.components.WwSearchField
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.dayKey
import io.whowrites.util.formatDayHeader
import io.whowrites.util.formatRemainingPause
import io.whowrites.util.senderDisplayName
import io.whowrites.viewmodel.FeedEmptyState
import io.whowrites.viewmodel.FeedFilter
import io.whowrites.viewmodel.FeedUiState
import io.whowrites.viewmodel.RuleStoreState
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    uiState: FeedUiState,
    rulesState: RuleStoreState,
    connection: ClientConnection,
    status: Status,
    isPaused: Boolean,
    remainingPauseMs: Long,
    isDualPane: Boolean,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
    isEnglish: Boolean,
    onFilterChange: (FeedFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onSelectSession: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onSetQuickRule: (Session, String) -> Unit,
    onClearQuickRule: (Session) -> Unit,
    onToggleQuickVip: (Session) -> Unit,
    onOpenContact: (String) -> Unit,
    onPauseFor: (Long) -> Unit,
    onPauseUntilTomorrow: () -> Unit,
    onResumeNotifications: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPauseSheet by remember { mutableStateOf(false) }
    var ruleTargetSession by remember { mutableStateOf<Session?>(null) }

    val selectedSession = uiState.selectedSession

    if (isDualPane) {
        Row(modifier = modifier.fillMaxSize()) {
            FeedListPane(
                uiState = uiState,
                rulesState = rulesState,
                connection = connection,
                status = status,
                isPaused = isPaused,
                remainingPauseMs = remainingPauseMs,
                screenPadding = screenPadding,
                searchFocusRequester = searchFocusRequester,
                isEnglish = isEnglish,
                onFilterChange = onFilterChange,
                onQueryChange = onQueryChange,
                onClearFilters = onClearFilters,
                onSelectSession = onSelectSession,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
                onDeleteSession = onDeleteSession,
                onSetQuickRule = onSetQuickRule,
                onClearQuickRule = onClearQuickRule,
                onToggleQuickVip = onToggleQuickVip,
                onStatusPillClick = { showPauseSheet = true },
                modifier = Modifier
                    .width(Dimens.DualPaneListWidth)
                    .fillMaxHeight(),
            )
            VerticalDivider(color = StrokeSubtle, thickness = Dimens.BorderWidth)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(BgMain),
            ) {
                if (selectedSession != null) {
                    SessionDetailContent(
                        session = selectedSession,
                        nowMs = uiState.nowMs,
                        onOpenContactHistory = onOpenContact,
                        onOpenRulePicker = { ruleTargetSession = selectedSession },
                        onDeleteSession = onDeleteSession,
                        onClose = { onSelectSession(null) },
                        isEnglish = isEnglish,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                } else {
                    EmptyStateView(
                        icon = Icons.Rounded.Visibility,
                        title = stringResource(Res.string.feed_select_prompt_title),
                        subtitle = stringResource(Res.string.feed_select_prompt_subtitle),
                    )
                }
            }
        }
    } else {
        FeedListPane(
            uiState = uiState,
            rulesState = rulesState,
            connection = connection,
            status = status,
            isPaused = isPaused,
            remainingPauseMs = remainingPauseMs,
            screenPadding = screenPadding,
            searchFocusRequester = searchFocusRequester,
            isEnglish = isEnglish,
            onFilterChange = onFilterChange,
            onQueryChange = onQueryChange,
            onClearFilters = onClearFilters,
            onSelectSession = onSelectSession,
            onLoadMore = onLoadMore,
            onRetry = onRetry,
            onDeleteSession = onDeleteSession,
            onSetQuickRule = onSetQuickRule,
            onClearQuickRule = onClearQuickRule,
            onToggleQuickVip = onToggleQuickVip,
            onStatusPillClick = { showPauseSheet = true },
            modifier = modifier.fillMaxSize(),
        )

        if (selectedSession != null) {
            SessionDetailBottomSheet(
                session = selectedSession,
                nowMs = uiState.nowMs,
                isEnglish = isEnglish,
                onDismiss = { onSelectSession(null) },
                onOpenContactHistory = onOpenContact,
                onOpenRulePicker = { ruleTargetSession = selectedSession },
                onDeleteSession = onDeleteSession,
            )
        }
    }

    if (showPauseSheet) {
        val pauseSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPauseSheet = false },
            sheetState = pauseSheetState,
            containerColor = BgSurface,
        ) {
            PauseSheetContent(
                isPaused = isPaused,
                remainingPauseMs = remainingPauseMs,
                isEnglish = isEnglish,
                onPauseFor = {
                    onPauseFor(it)
                    showPauseSheet = false
                },
                onPauseUntilTomorrow = {
                    onPauseUntilTomorrow()
                    showPauseSheet = false
                },
                onResume = {
                    onResumeNotifications()
                    showPauseSheet = false
                },
            )
        }
    }

    ruleTargetSession?.let { target ->
        val groupId = if (target.isGroup) target.chatId else ""
        val resolved = rulesState.resolve(
            groupId = groupId,
            contactId = target.senderId,
            isGroupChat = target.isGroup,
        )
        QuickRuleDialog(
            targetName = target.senderDisplayName(),
            resolved = resolved,
            onConfirm = { mode -> onSetQuickRule(target, mode) },
            onResetToDefault = { onClearQuickRule(target) },
            onDismiss = { ruleTargetSession = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedListPane(
    uiState: FeedUiState,
    rulesState: RuleStoreState,
    connection: ClientConnection,
    status: Status,
    isPaused: Boolean,
    remainingPauseMs: Long,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
    isEnglish: Boolean,
    onFilterChange: (FeedFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onSelectSession: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onSetQuickRule: (Session, String) -> Unit,
    onClearQuickRule: (Session) -> Unit,
    onToggleQuickVip: (Session) -> Unit,
    onStatusPillClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    val shouldLoadMore by remember(uiState.nextBefore, uiState.isLoadingMore, uiState.items.size) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            uiState.nextBefore != null && !uiState.isLoadingMore && total > 0 && lastVisible >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    val filterLabels = mapOf(
        FeedFilter.ALL to stringResource(Res.string.feed_filter_all),
        FeedFilter.LIVE to stringResource(Res.string.feed_filter_live),
        FeedFilter.GHOST to stringResource(Res.string.feed_filter_ghost),
        FeedFilter.SENT to stringResource(Res.string.feed_filter_sent),
        FeedFilter.AUDIO to stringResource(Res.string.feed_filter_audio),
        FeedFilter.GROUPS to stringResource(Res.string.feed_filter_groups),
    )

    val todayDate = remember(uiState.nowMs) { dayKey(uiState.nowMs) }
    val groupedSessions = remember(uiState.items) {
        uiState.items.groupBy { dayKey(it.startedAt) }
    }

    Column(
        modifier = modifier
            .background(BgMain)
            .padding(horizontal = screenPadding),
    ) {
        Spacer(modifier = Modifier.height(Dimens.Space16))

        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
            ) {
                Text(
                    text = stringResource(Res.string.feed_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                )
                val today = uiState.overview?.today
                if (today != null) {
                    Text(
                        text = stringResource(
                            Res.string.feed_summary,
                            today.total,
                            today.ghost,
                            today.sent,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }

            ConnectionHeaderPill(
                connection = connection,
                status = status,
                isPaused = isPaused,
                remainingPauseMs = remainingPauseMs,
                isEnglish = isEnglish,
                onPausedClick = onStatusPillClick,
            )
        }

        Spacer(modifier = Modifier.height(Dimens.Space12))

        WwSearchField(
            value = uiState.query,
            onValueChange = onQueryChange,
            focusRequester = searchFocusRequester,
        )

        Spacer(modifier = Modifier.height(Dimens.Space10))

        // "Canlı" only makes sense while someone is typing (keep it if it is the active filter).
        val visibleFilters = FeedFilter.entries.filter {
            it != FeedFilter.LIVE || uiState.liveSessions.isNotEmpty() || uiState.filter == FeedFilter.LIVE
        }
        FilterChipRow(
            items = visibleFilters,
            selected = uiState.filter,
            labelOf = { filterLabels[it] ?: it.name },
            onSelect = onFilterChange,
        )

        Spacer(modifier = Modifier.height(Dimens.Space10))

        val errorMsg = uiState.error ?: rulesState.error ?: (connection as? ClientConnection.Failed)?.reason
        if (errorMsg != null) {
            CoreErrorCard(
                message = errorMsg,
                onRetry = onRetry,
                modifier = Modifier.padding(bottom = Dimens.Space12),
            )
        }

        // Live strip
        if (uiState.liveSessions.isNotEmpty()) {
            SectionHeader(title = stringResource(Res.string.feed_live_strip_title))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                contentPadding = PaddingValues(bottom = Dimens.Space10),
            ) {
                items(
                    items = uiState.liveSessions,
                    key = { "live_${it.id}" },
                ) { liveSession ->
                    LiveSessionChip(
                        session = liveSession,
                        onClick = { onSelectSession(liveSession.id) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }

        when {
            uiState.isLoading && uiState.items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = AccentCyan)
                }
            }
            uiState.items.isEmpty() && errorMsg == null -> {
                if (uiState.emptyState == FeedEmptyState.NO_MATCHES) {
                    EmptyStateView(
                        icon = Icons.Rounded.SearchOff,
                        title = stringResource(Res.string.empty_feed_filtered_title),
                        subtitle = stringResource(Res.string.empty_feed_filtered_subtitle),
                        action = {
                            TextButton(onClick = onClearFilters) {
                                Text(
                                    text = stringResource(Res.string.empty_feed_clear_filters),
                                    color = AccentCyan,
                                )
                            }
                        },
                    )
                } else {
                    EmptyStateView(
                        icon = Icons.Rounded.Visibility,
                        title = stringResource(Res.string.empty_feed_title),
                        subtitle = stringResource(Res.string.empty_feed_subtitle),
                    )
                }
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(Dimens.CardSpacing),
                    contentPadding = PaddingValues(bottom = Dimens.Space24),
                ) {
                    groupedSessions.forEach { (date, daySessions) ->
                        stickyHeader(key = "header_$date") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(BgMain),
                            ) {
                                SectionHeader(
                                    title = formatDayHeader(
                                        date = date,
                                        today = todayDate,
                                        isEnglish = isEnglish,
                                    ),
                                )
                            }
                        }

                        items(
                            items = daySessions,
                            key = { it.id },
                        ) { session ->
                            val resolved = rulesState.resolve(
                                groupId = if (session.isGroup) session.chatId else "",
                                contactId = session.senderId,
                                isGroupChat = session.isGroup,
                            )
                            SessionCard(
                                session = session,
                                nowMs = uiState.nowMs,
                                selected = session.id == uiState.selectedSessionId,
                                isEnglish = isEnglish,
                                onClick = { onSelectSession(session.id) },
                                resolvedRule = resolved,
                                onSetMode = { mode -> onSetQuickRule(session, mode) },
                                onClearRule = { onClearQuickRule(session) },
                                onToggleVip = if (!session.isGroup) {
                                    { onToggleQuickVip(session) }
                                } else {
                                    null
                                },
                                onDelete = { onDeleteSession(session.id) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    if (uiState.isLoadingMore) {
                        item(key = "loading_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(Dimens.Space16),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = AccentCyan)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionHeaderPill(
    connection: ClientConnection,
    status: Status,
    isPaused: Boolean,
    remainingPauseMs: Long,
    isEnglish: Boolean,
    onPausedClick: () -> Unit,
) {
    when {
        isPaused -> {
            val remaining = formatRemainingPause(remainingPauseMs, isEnglish = isEnglish)
            StatusPill(
                text = stringResource(Res.string.status_paused_remaining, remaining),
                color = AccentAmber,
                onClick = onPausedClick,
            )
        }
        connection is ClientConnection.Failed -> {
            StatusPill(
                text = stringResource(Res.string.status_disconnected),
                color = AccentRed,
            )
        }
        connection is ClientConnection.Connecting ||
            status.conn == ConnState.CONNECTING ||
            status.conn == ConnState.PAIRING -> {
            StatusPill(
                text = stringResource(Res.string.status_connecting),
                color = AccentAmber,
            )
        }
        status.conn == ConnState.CONNECTED -> {
            StatusPill(
                text = stringResource(Res.string.status_listening),
                color = AccentGreen,
                onClick = onPausedClick,
            )
        }
        else -> {
            StatusPill(
                text = stringResource(Res.string.status_disconnected),
                color = AccentRed,
            )
        }
    }
}
