package io.whowrites.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.whowrites.core.ClientConnection
import io.whowrites.model.ConnState
import io.whowrites.model.RuleMode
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
import io.whowrites.shared.resources.feed_stat_ghost
import io.whowrites.shared.resources.feed_stat_sent
import io.whowrites.shared.resources.feed_stat_today
import io.whowrites.shared.resources.feed_subtitle_connecting
import io.whowrites.shared.resources.feed_subtitle_disconnected
import io.whowrites.shared.resources.feed_subtitle_listening
import io.whowrites.shared.resources.feed_subtitle_paused
import io.whowrites.shared.resources.feed_title
import io.whowrites.shared.resources.status_connecting
import io.whowrites.shared.resources.status_disconnected
import io.whowrites.shared.resources.status_listening
import io.whowrites.shared.resources.status_paused_remaining
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.EmptyStateView
import io.whowrites.ui.components.FeedDailyRowItem
import io.whowrites.ui.components.FeedDayDetailBottomSheet
import io.whowrites.ui.components.FilterChipRow
import io.whowrites.ui.components.GroupedCardRow
import io.whowrites.ui.components.LiveSessionChip
import io.whowrites.ui.components.PauseSheetContent
import io.whowrites.ui.components.QuickRuleDialog
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SessionDetailContent
import io.whowrites.ui.components.StatTile
import io.whowrites.ui.components.StatusPill
import io.whowrites.ui.components.WwSearchField
import io.whowrites.ui.components.groupRowPosition
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.CayMedia
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.TarcinText
import io.whowrites.ui.theme.WwColors
import io.whowrites.util.dayKey
import io.whowrites.util.formatDayHeader
import io.whowrites.util.formatRemainingPause
import io.whowrites.util.groupFeedSessionsByDay
import io.whowrites.util.senderDisplayName
import io.whowrites.viewmodel.CoreErrors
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
    isReconnecting: Boolean = false,
    onFilterChange: (FeedFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onSelectSession: (String?) -> Unit,
    onShowPauseSheetChange: (Boolean) -> Unit,
    onRuleTargetSessionChange: (Session?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onSetQuickRule: (Session, String) -> Unit,
    onClearQuickRule: (Session) -> Unit,
    onMuteSession: (Session) -> Unit,
    onUnmuteSession: (Session) -> Unit,
    onToggleQuickVip: (Session) -> Unit,
    onOpenContact: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onOpenWhatsAppChat: (String?) -> Unit,
    onPauseFor: (Long) -> Unit,
    onPauseUntilTomorrow: () -> Unit,
    onResumeNotifications: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showPauseSheet = uiState.showPauseSheet
    val ruleTargetSession = uiState.ruleTargetSession

    val daySections = remember(uiState.items) { groupFeedSessionsByDay(uiState.items) }
    val selectedRow = remember(daySections, uiState.selectedSessionId) {
        val sid = uiState.selectedSessionId ?: return@remember null
        daySections.asSequence()
            .flatMap { it.rows.asSequence() }
            .firstOrNull { row -> row.sessions.any { it.id == sid } }
    }
    val selectedLiveOnly = remember(selectedRow, uiState.liveSessions, uiState.selectedSessionId) {
        if (selectedRow != null) {
            null
        } else {
            uiState.selectedSessionId?.let { sid ->
                uiState.liveSessions.firstOrNull { it.id == sid }
            }
        }
    }

    val targetForMute = selectedRow?.latestSession ?: selectedLiveOnly
    val isSelectedMuted = remember(targetForMute, rulesState) {
        if (targetForMute == null) {
            false
        } else {
            val groupId = if (targetForMute.isGroup) targetForMute.chatId else ""
            val contactId = if (targetForMute.isGroup) "" else targetForMute.senderId
            val resolved = rulesState.resolve(
                groupId = groupId,
                contactId = contactId,
                isGroupChat = targetForMute.isGroup,
            )
            resolved.hasOwnRule && resolved.selectedMode == RuleMode.LOG
        }
    }

    fun toggleMuteFor(session: Session) {
        val targetRuleSession = if (session.isGroup) session.copy(senderId = "") else session
        val groupId = if (session.isGroup) session.chatId else ""
        val contactId = if (session.isGroup) "" else session.senderId
        val resolved = rulesState.resolve(
            groupId = groupId,
            contactId = contactId,
            isGroupChat = session.isGroup,
        )
        if (resolved.hasOwnRule && resolved.selectedMode == RuleMode.LOG) {
            onUnmuteSession(targetRuleSession)
        } else {
            onMuteSession(targetRuleSession)
        }
    }

    if (isDualPane) {
        Row(modifier = modifier.fillMaxSize()) {
            FeedListPane(
                uiState = uiState,
                daySections = daySections,
                rulesState = rulesState,
                connection = connection,
                status = status,
                isPaused = isPaused,
                remainingPauseMs = remainingPauseMs,
                isCompactLayout = false,
                screenPadding = screenPadding,
                searchFocusRequester = searchFocusRequester,
                isEnglish = isEnglish,
                isReconnecting = isReconnecting,
                onFilterChange = onFilterChange,
                onQueryChange = onQueryChange,
                onClearFilters = onClearFilters,
                onSelectSession = onSelectSession,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
                onDeleteSessions = { ids -> ids.forEach(onDeleteSession) },
                onSetQuickRule = onSetQuickRule,
                onClearQuickRule = onClearQuickRule,
                onToggleQuickVip = onToggleQuickVip,
                onStatusPillClick = { onShowPauseSheetChange(true) },
                modifier = Modifier
                    .width(Dimens.DualPaneListWidth)
                    .fillMaxHeight(),
            )
            VerticalDivider(color = CardOutline, thickness = Dimens.BorderWidth)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(SutBackground),
            ) {
                val timelineMaxHeight = (maxHeight * 0.40f).coerceAtLeast(160.dp)
                if (selectedRow != null) {
                    SessionDetailContent(
                        sessions = selectedRow.sessions,
                        displayTitleOverride = selectedRow.displayTitle,
                        nowMs = uiState.nowMs,
                        onOpenContactHistory = onOpenContact,
                        onOpenRulePicker = { onRuleTargetSessionChange(selectedRow.latestSession) },
                        onDeleteSessions = { ids -> ids.forEach(onDeleteSession) },
                        onClose = { onSelectSession(null) },
                        onCopyText = onCopyText,
                        onOpenWhatsApp = onOpenWhatsAppChat,
                        isMuted = isSelectedMuted,
                        onToggleMute = { toggleMuteFor(selectedRow.latestSession) },
                        isEnglish = isEnglish,
                        timelineMaxHeight = timelineMaxHeight,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                } else if (selectedLiveOnly != null) {
                    SessionDetailContent(
                        sessions = listOf(selectedLiveOnly),
                        nowMs = uiState.nowMs,
                        onOpenContactHistory = onOpenContact,
                        onOpenRulePicker = { onRuleTargetSessionChange(selectedLiveOnly) },
                        onDeleteSessions = { ids -> ids.forEach(onDeleteSession) },
                        onClose = { onSelectSession(null) },
                        onCopyText = onCopyText,
                        onOpenWhatsApp = onOpenWhatsAppChat,
                        isMuted = isSelectedMuted,
                        onToggleMute = { toggleMuteFor(selectedLiveOnly) },
                        isEnglish = isEnglish,
                        timelineMaxHeight = timelineMaxHeight,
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
            daySections = daySections,
            rulesState = rulesState,
            connection = connection,
            status = status,
            isPaused = isPaused,
            remainingPauseMs = remainingPauseMs,
            isCompactLayout = true,
            screenPadding = screenPadding,
            searchFocusRequester = searchFocusRequester,
            isEnglish = isEnglish,
            isReconnecting = isReconnecting,
            onFilterChange = onFilterChange,
            onQueryChange = onQueryChange,
            onClearFilters = onClearFilters,
            onSelectSession = onSelectSession,
            onLoadMore = onLoadMore,
            onRetry = onRetry,
            onDeleteSessions = { ids -> ids.forEach(onDeleteSession) },
            onSetQuickRule = onSetQuickRule,
            onClearQuickRule = onClearQuickRule,
            onToggleQuickVip = onToggleQuickVip,
            onStatusPillClick = { onShowPauseSheetChange(true) },
            modifier = modifier.fillMaxSize(),
        )

        if (selectedRow != null) {
            FeedDayDetailBottomSheet(
                row = selectedRow,
                nowMs = uiState.nowMs,
                isEnglish = isEnglish,
                isMuted = isSelectedMuted,
                onDismiss = { onSelectSession(null) },
                onOpenContactHistory = onOpenContact,
                onOpenRulePicker = { onRuleTargetSessionChange(selectedRow.latestSession) },
                onToggleMute = { toggleMuteFor(selectedRow.latestSession) },
                onDeleteSessions = { ids -> ids.forEach(onDeleteSession) },
                onCopyText = onCopyText,
                onOpenWhatsApp = onOpenWhatsAppChat,
            )
        } else if (selectedLiveOnly != null) {
            io.whowrites.ui.components.SessionDetailBottomSheet(
                session = selectedLiveOnly,
                nowMs = uiState.nowMs,
                isEnglish = isEnglish,
                onDismiss = { onSelectSession(null) },
                onOpenContactHistory = onOpenContact,
                onOpenRulePicker = { onRuleTargetSessionChange(selectedLiveOnly) },
                onDeleteSession = onDeleteSession,
                onCopyText = onCopyText,
                onOpenWhatsApp = onOpenWhatsAppChat,
                isMuted = isSelectedMuted,
                onToggleMute = { toggleMuteFor(selectedLiveOnly) },
            )
        }
    }

    if (showPauseSheet) {
        val pauseSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { onShowPauseSheetChange(false) },
            sheetState = pauseSheetState,
            containerColor = KremaSurface,
            shape = Shapes.SheetTop,
        ) {
            PauseSheetContent(
                isPaused = isPaused,
                remainingPauseMs = remainingPauseMs,
                isEnglish = isEnglish,
                onPauseFor = {
                    onPauseFor(it)
                    onShowPauseSheetChange(false)
                },
                onPauseUntilTomorrow = {
                    onPauseUntilTomorrow()
                    onShowPauseSheetChange(false)
                },
                onResume = {
                    onResumeNotifications()
                    onShowPauseSheetChange(false)
                },
            )
        }
    }

    ruleTargetSession?.let { target ->
        val groupId = if (target.isGroup) target.chatId else ""
        val contactId = if (target.isGroup) "" else target.senderId
        val targetRuleSession = if (target.isGroup) target.copy(senderId = "") else target
        val resolved = rulesState.resolve(
            groupId = groupId,
            contactId = contactId,
            isGroupChat = target.isGroup,
        )
        val label = if (target.isGroup) {
            target.chatTitle.orEmpty().ifBlank { target.chatName }.ifBlank { target.senderDisplayName() }
        } else {
            target.senderDisplayName()
        }
        QuickRuleDialog(
            targetName = label,
            resolved = resolved,
            onConfirm = { mode -> onSetQuickRule(targetRuleSession, mode) },
            onResetToDefault = { onClearQuickRule(targetRuleSession) },
            onDismiss = { onRuleTargetSessionChange(null) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedListPane(
    uiState: FeedUiState,
    daySections: List<io.whowrites.util.FeedDaySection>,
    rulesState: RuleStoreState,
    connection: ClientConnection,
    status: Status,
    isPaused: Boolean,
    remainingPauseMs: Long,
    isCompactLayout: Boolean,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
    isEnglish: Boolean,
    isReconnecting: Boolean,
    onFilterChange: (FeedFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onSelectSession: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onDeleteSessions: (List<String>) -> Unit,
    onSetQuickRule: (Session, String) -> Unit,
    onClearQuickRule: (Session) -> Unit,
    onToggleQuickVip: (Session) -> Unit,
    onStatusPillClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val headerHorizontal = if (isCompactLayout) Dimens.ScreenHeaderPaddingMobile else screenPadding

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

    Column(
        modifier = modifier.background(SutBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = headerHorizontal),
        ) {
            Spacer(modifier = Modifier.height(Dimens.Space20))

            // Header row (`Main.dc.html` lines 22-31)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.feed_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = EspressoText,
                    )
                    Text(
                        text = feedStatusSubtitle(
                            connection = connection,
                            status = status,
                            isPaused = isPaused,
                            isReconnecting = isReconnecting,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedText,
                    )
                }

                ConnectionHeaderPill(
                    connection = connection,
                    status = status,
                    isPaused = isPaused,
                    remainingPauseMs = remainingPauseMs,
                    isEnglish = isEnglish,
                    isReconnecting = isReconnecting,
                    onPausedClick = onStatusPillClick,
                )
            }

            Spacer(modifier = Modifier.height(Dimens.Space14))

            WwSearchField(
                value = uiState.query,
                onValueChange = onQueryChange,
                focusRequester = searchFocusRequester,
            )

            Spacer(modifier = Modifier.height(Dimens.Space12))

            // 3-stat row (`Main.dc.html` lines 38-51 + §K3)
            val today = uiState.overview?.today
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                StatTile(
                    label = stringResource(Res.string.feed_stat_today),
                    value = (today?.total ?: 0).toString(),
                    valueColor = KahvePrimary,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = stringResource(Res.string.feed_stat_ghost),
                    value = (today?.ghost ?: 0).toString(),
                    valueColor = TarcinText,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = stringResource(Res.string.feed_stat_sent),
                    value = (today?.sent ?: 0).toString(),
                    valueColor = CayMedia,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(Dimens.Space10))

            // Filter chips ("Canlı" only while live sessions exist; "Gruplar" included)
            val visibleFilters = FeedFilter.entries.filter {
                it != FeedFilter.LIVE || uiState.liveSessions.isNotEmpty()
            }
            FilterChipRow(
                items = visibleFilters,
                selected = uiState.filter,
                labelOf = { filterLabels[it] ?: it.name },
                dotColorOf = { filter ->
                    when (filter) {
                        FeedFilter.GHOST -> TarcinText
                        FeedFilter.LIVE -> KahvePrimary
                        else -> null
                    }
                },
                onSelect = onFilterChange,
            )

            Spacer(modifier = Modifier.height(Dimens.Space8))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = screenPadding),
        ) {
            val errorMsg = uiState.error ?: rulesState.error ?: (connection as? ClientConnection.Failed)?.let { CoreErrors.CORE_CONNECTION }
            if (errorMsg != null) {
                CoreErrorCard(
                    message = errorMsg,
                    onRetry = onRetry,
                    modifier = Modifier.padding(bottom = Dimens.Space12),
                )
            }

            if (uiState.liveSessions.isNotEmpty()) {
                SectionHeader(
                    title = stringResource(Res.string.feed_live_strip_title),
                    isEnglish = isEnglish,
                )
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
                        CircularProgressIndicator(color = KahvePrimary)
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
                                        color = KahvePrimary,
                                        fontWeight = FontWeight.Bold,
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
                        contentPadding = PaddingValues(bottom = Dimens.Space24),
                    ) {
                        daySections.forEachIndexed { sectionIndex, section ->
                            val isTodaySection = section.date == todayDate
                            stickyHeader(key = "header_${section.date}") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SutBackground)
                                        .padding(top = if (sectionIndex == 0) Dimens.Space6 else Dimens.Space14),
                                ) {
                                    SectionHeader(
                                        title = formatDayHeader(
                                            date = section.date,
                                            today = todayDate,
                                            isEnglish = isEnglish,
                                        ),
                                        isEnglish = isEnglish,
                                    )
                                }
                            }

                            itemsIndexed(
                                items = section.rows,
                                key = { _, row -> row.key },
                            ) { idx, row ->
                                val latest = row.latestSession
                                val ruleGroupId = if (row.isGroup) row.chatId else ""
                                val ruleContactId = if (row.isGroup) "" else latest.senderId
                                val resolved = rulesState.resolve(
                                    groupId = ruleGroupId,
                                    contactId = ruleContactId,
                                    isGroupChat = row.isGroup,
                                )
                                val rowTargetSession = if (row.isGroup) latest.copy(senderId = "") else latest
                                val isRowSelected = uiState.selectedSessionId != null &&
                                    row.sessions.any { it.id == uiState.selectedSessionId }

                                GroupedCardRow(
                                    position = groupRowPosition(idx, section.rows.size),
                                    dividerStartIndent = 70.dp,
                                    modifier = Modifier.animateItem(),
                                ) {
                                    FeedDailyRowItem(
                                        row = row,
                                        isToday = isTodaySection,
                                        nowMs = uiState.nowMs,
                                        selected = isRowSelected,
                                        isEnglish = isEnglish,
                                        onClick = { onSelectSession(latest.id) },
                                        resolvedRule = resolved,
                                        onSetMode = { mode -> onSetQuickRule(rowTargetSession, mode) },
                                        onClearRule = { onClearQuickRule(rowTargetSession) },
                                        onToggleVip = if (!row.isGroup) {
                                            { onToggleQuickVip(latest) }
                                        } else {
                                            null
                                        },
                                        onDeleteDaySessions = {
                                            onDeleteSessions(row.sessions.map { it.id })
                                        },
                                    )
                                }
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
                                    CircularProgressIndicator(color = KahvePrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun feedStatusSubtitle(
    connection: ClientConnection,
    status: Status,
    isPaused: Boolean,
    isReconnecting: Boolean = false,
): String = when {
    isPaused -> stringResource(Res.string.feed_subtitle_paused)
    isReconnecting ||
        connection is ClientConnection.Connecting ||
        status.conn == ConnState.CONNECTING ||
        status.conn == ConnState.PAIRING -> stringResource(Res.string.feed_subtitle_connecting)
    connection is ClientConnection.Failed -> stringResource(Res.string.feed_subtitle_disconnected)
    status.conn == ConnState.CONNECTED -> stringResource(Res.string.feed_subtitle_listening)
    else -> stringResource(Res.string.feed_subtitle_disconnected)
}

@Composable
private fun ConnectionHeaderPill(
    connection: ClientConnection,
    status: Status,
    isPaused: Boolean,
    remainingPauseMs: Long,
    isEnglish: Boolean,
    isReconnecting: Boolean = false,
    onPausedClick: () -> Unit,
) {
    when {
        isPaused -> {
            val remaining = formatRemainingPause(remainingPauseMs, isEnglish = isEnglish)
            StatusPill(
                text = stringResource(Res.string.status_paused_remaining, remaining),
                contentColor = WwColors.ConnectingFg,
                containerColor = WwColors.ConnectingBg,
                onClick = onPausedClick,
            )
        }
        isReconnecting ||
            connection is ClientConnection.Connecting ||
            status.conn == ConnState.CONNECTING ||
            status.conn == ConnState.PAIRING -> {
            StatusPill(
                text = stringResource(Res.string.status_connecting),
                contentColor = WwColors.ConnectingFg,
                containerColor = WwColors.ConnectingBg,
            )
        }
        connection is ClientConnection.Failed -> {
            StatusPill(
                text = stringResource(Res.string.status_disconnected),
                contentColor = WwColors.ErrorFg,
                containerColor = WwColors.ErrorBg,
                borderColor = WwColors.ErrorStroke,
            )
        }
        status.conn == ConnState.CONNECTED -> {
            StatusPill(
                text = stringResource(Res.string.status_listening),
                contentColor = WwColors.ListeningFg,
                containerColor = WwColors.ListeningBg,
                dotColor = WwColors.ListeningDot,
                onClick = onPausedClick,
            )
        }
        else -> {
            StatusPill(
                text = stringResource(Res.string.status_disconnected),
                contentColor = WwColors.ErrorFg,
                containerColor = WwColors.ErrorBg,
                borderColor = WwColors.ErrorStroke,
            )
        }
    }
}
