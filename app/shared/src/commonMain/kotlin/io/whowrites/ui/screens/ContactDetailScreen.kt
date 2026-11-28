package io.whowrites.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.contact_hour_distribution
import io.whowrites.shared.resources.contact_rule_card_title
import io.whowrites.shared.resources.contact_sessions_empty
import io.whowrites.shared.resources.contact_stat_avg
import io.whowrites.shared.resources.contact_stat_ghost
import io.whowrites.shared.resources.contact_stat_longest
import io.whowrites.shared.resources.contact_stat_sent
import io.whowrites.shared.resources.detail_history_title
import io.whowrites.shared.resources.detail_no_activity_subtitle
import io.whowrites.shared.resources.detail_no_activity_title
import io.whowrites.shared.resources.detail_vip_title
import io.whowrites.shared.resources.mode_default_in_use
import io.whowrites.ui.components.ChatDetailTopBar
import io.whowrites.ui.components.CompactEmptyNote
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.HourHistogram
import io.whowrites.ui.components.ModeCard
import io.whowrites.ui.components.QuickRuleDialog
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SessionDetailBottomSheet
import io.whowrites.ui.components.SessionHistoryCard
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.StatTile
import io.whowrites.ui.components.SwitchRow
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.dayKey
import io.whowrites.util.formatDayHeader
import io.whowrites.util.formatDuration
import io.whowrites.util.stripJidDomain
import io.whowrites.util.whatsAppDigits
import io.whowrites.viewmodel.ContactDetailUiState
import io.whowrites.viewmodel.RuleStoreState
import org.jetbrains.compose.resources.stringResource

/** Minimum number of sessions before the hour histogram is meaningful (DESIGN v2.1 §D). */
private const val HISTOGRAM_MIN_SESSIONS = 3

/**
 * Person detail, DESIGN v2.1 §D: NR-style top bar, mode card first, stats only when there is
 * data, hour histogram for >= 3 sessions, then the paged history.
 */
@Composable
fun ContactDetailContent(
    uiState: ContactDetailUiState,
    rulesState: RuleStoreState,
    screenPadding: Dp,
    showBackButton: Boolean,
    isEnglish: Boolean,
    onBack: () -> Unit,
    onSetMode: (String) -> Unit,
    onClearRule: () -> Unit,
    onSetVip: (Boolean) -> Unit,
    onLoadMoreSessions: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onRetry: () -> Unit,
    onCopyNumber: (String) -> Unit,
    onOpenWhatsAppChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var selectedSessionId by remember(uiState.contactId) { mutableStateOf<String?>(null) }
    var showQuickRule by remember(uiState.contactId) { mutableStateOf(false) }

    val shouldLoadMore by remember(uiState.nextBefore, uiState.isLoadingMore, uiState.sessions.size) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            uiState.nextBefore != null && !uiState.isLoadingMore && total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMoreSessions()
    }

    val chat = uiState.chat
    val title = chat?.title?.ifBlank { null } ?: stripJidDomain(uiState.contactId)
    val digits = whatsAppDigits(chat?.phone)
    val todayDate = remember(uiState.nowMs) { dayKey(uiState.nowMs) }
    val grouped = remember(uiState.sessions) { uiState.sessions.groupBy { dayKey(it.startedAt) } }
    val resolvedRule = if (rulesState.isLoaded) {
        rulesState.resolve(groupId = "", contactId = uiState.contactId, isGroupChat = false)
    } else {
        null
    }
    val selectedMode = resolvedRule?.selectedMode ?: uiState.effectiveMode
    val hasOwnRule = resolvedRule?.hasOwnRule ?: (uiState.rule != null)
    val vip = resolvedRule?.vip ?: uiState.vip

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain),
    ) {
        ChatDetailTopBar(
            title = title,
            subtitle = chat?.subtitle.orEmpty(),
            isGroup = false,
            showUnsavedIcon = chat != null && !chat.isSaved && !chat.phone.isNullOrBlank(),
            showBack = showBackButton,
            onBack = onBack,
            onCopyNumber = digits?.let { d -> { onCopyNumber("+$d") } },
            onOpenWhatsApp = digits?.let { d -> { onOpenWhatsAppChat(d) } },
        )

        if (uiState.isLoading && uiState.stats == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = AccentCyan)
            }
            return
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
            contentPadding = PaddingValues(top = Dimens.Space16, bottom = Dimens.Space24),
        ) {
            if (uiState.error != null) {
                item(key = "error") {
                    CoreErrorCard(message = uiState.error, onRetry = onRetry)
                }
            }

            // Mode card first: the most important action on this screen.
            item(key = "mode_card") {
                ModeCard(
                    title = stringResource(Res.string.contact_rule_card_title),
                    selectedMode = selectedMode,
                    hasRule = hasOwnRule,
                    defaultNote = stringResource(Res.string.mode_default_in_use),
                    saving = false,
                    onSelect = onSetMode,
                    onReset = onClearRule,
                    footer = {
                        Spacer(modifier = Modifier.height(Dimens.Space6))
                        SwitchRow(
                            title = stringResource(Res.string.detail_vip_title),
                            checked = vip,
                            onCheckedChange = onSetVip,
                        )
                    },
                )
            }

            val stats = uiState.stats
            if (stats == null || stats.total <= 0) {
                if (stats != null) {
                    item(key = "no_activity") {
                        CompactEmptyNote(
                            icon = Icons.Rounded.Edit,
                            title = stringResource(Res.string.detail_no_activity_title),
                            subtitle = stringResource(Res.string.detail_no_activity_subtitle),
                        )
                    }
                }
            } else {
                item(key = "stats_grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space8)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                        ) {
                            StatTile(
                                label = stringResource(Res.string.contact_stat_ghost),
                                value = stats.ghost.toString(),
                                valueColor = AccentRed,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                label = stringResource(Res.string.contact_stat_sent),
                                value = stats.sent.toString(),
                                valueColor = AccentGreen,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                        ) {
                            StatTile(
                                label = stringResource(Res.string.contact_stat_avg),
                                value = formatDuration(stats.avgTypedMs, isEnglish = isEnglish),
                                valueColor = AccentCyan,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                label = stringResource(Res.string.contact_stat_longest),
                                value = formatDuration(stats.longestTypedMs, isEnglish = isEnglish),
                                valueColor = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (stats.total >= HISTOGRAM_MIN_SESSIONS && stats.hourHistogram.any { it > 0 }) {
                    item(key = "hour_histogram") {
                        SettingsCard(title = stringResource(Res.string.contact_hour_distribution)) {
                            HourHistogram(hours = stats.hourHistogram)
                        }
                    }
                }
            }

            item(key = "history_header") {
                SectionHeader(title = stringResource(Res.string.detail_history_title))
            }

            if (uiState.sessions.isEmpty()) {
                item(key = "sessions_empty") {
                    Text(
                        text = stringResource(Res.string.contact_sessions_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            } else {
                grouped.forEach { (date, daySessions) ->
                    item(key = "day_$date") {
                        SectionHeader(
                            title = formatDayHeader(date = date, today = todayDate, isEnglish = isEnglish),
                        )
                    }
                    items(daySessions, key = { it.id }) { session ->
                        SessionHistoryCard(
                            session = session,
                            nowMs = uiState.nowMs,
                            showSender = false,
                            isEnglish = isEnglish,
                            onClick = { selectedSessionId = session.id },
                            onDelete = { onDeleteSession(session.id) },
                            modifier = Modifier.animateItem(),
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
                        CircularProgressIndicator(color = AccentCyan)
                    }
                }
            }
        }
    }

    val selectedSession = selectedSessionId?.let { id -> uiState.sessions.firstOrNull { it.id == id } }
    if (selectedSession != null) {
        SessionDetailBottomSheet(
            session = selectedSession,
            nowMs = uiState.nowMs,
            isEnglish = isEnglish,
            onDismiss = { selectedSessionId = null },
            onOpenContactHistory = null,
            onOpenRulePicker = { showQuickRule = true },
            onDeleteSession = onDeleteSession,
        )
    }

    if (showQuickRule && uiState.contactId.isNotBlank()) {
        val dialogResolved = rulesState.resolve(
            groupId = "",
            contactId = uiState.contactId,
            isGroupChat = false,
        )
        QuickRuleDialog(
            targetName = title,
            resolved = dialogResolved,
            onConfirm = onSetMode,
            onResetToDefault = onClearRule,
            onDismiss = { showQuickRule = false },
        )
    }
}
