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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.contact_hour_distribution
import io.whowrites.shared.resources.contact_rule_card_title
import io.whowrites.shared.resources.contact_sessions_empty
import io.whowrites.shared.resources.contact_stat_avg
import io.whowrites.shared.resources.contact_stat_ghost
import io.whowrites.shared.resources.contact_stat_longest
import io.whowrites.shared.resources.contact_stat_sent
import io.whowrites.shared.resources.detail_history_title
import io.whowrites.shared.resources.detail_no_activity_from_group_subtitle
import io.whowrites.shared.resources.detail_no_activity_subtitle
import io.whowrites.shared.resources.detail_no_activity_title
import io.whowrites.shared.resources.detail_sessions_count
import io.whowrites.shared.resources.detail_vip_title
import io.whowrites.shared.resources.mode_default_in_use
import io.whowrites.ui.components.ChatDetailTopBar
import io.whowrites.ui.components.CompactEmptyNote
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.HourHistogram
import io.whowrites.ui.components.ModeCard
import io.whowrites.ui.components.PrivacyBottomPill
import io.whowrites.ui.components.QuickRuleDialog
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SessionBubbleCard
import io.whowrites.ui.components.SessionDetailBottomSheet
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.StatTile
import io.whowrites.ui.components.SwitchRow
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.TarcinText
import io.whowrites.ui.theme.WwColors
import io.whowrites.util.dayKey
import io.whowrites.util.formatDayPill
import io.whowrites.util.formatDuration
import io.whowrites.util.normalizeDisplayText
import io.whowrites.util.stripJidDomain
import io.whowrites.util.whatsAppDigits
import io.whowrites.viewmodel.ContactDetailUiState
import io.whowrites.viewmodel.RuleStoreState
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** Minimum number of sessions before the hour histogram is meaningful (DESIGN v2.1 §D). */
private const val HISTOGRAM_MIN_SESSIONS = 3

/**
 * Person detail (`SohbetDetay.dc.html` + DESIGN v2.2 §K3): Krema top bar, mode card + VIP,
 * 2x2 Krema stat cards, Kahve hour histogram, chat-bubble sessions (dashed Tarcin for abandoned),
 * and bottom privacy lock pill.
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
    dismissOverlaysToken: Int = 0,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var selectedSessionId by remember(uiState.contactId) { mutableStateOf<String?>(null) }
    var showQuickRule by remember(uiState.contactId) { mutableStateOf(false) }

    LaunchedEffect(dismissOverlaysToken) {
        if (dismissOverlaysToken > 0) {
            selectedSessionId = null
            showQuickRule = false
        }
    }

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
    val title = normalizeDisplayText(chat?.title?.ifBlank { null } ?: stripJidDomain(uiState.contactId))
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

    val totalCount = uiState.stats?.total ?: chat?.total ?: uiState.sessions.size
    val rawSubtitle = normalizeDisplayText(chat?.subtitle.orEmpty())
    val showUnsavedBadge = (chat != null && !chat.isSaved && !chat.phone.isNullOrBlank()) ||
        rawSubtitle.contains("Rehberde kayıtlı değil")
    val baseSubtitle = rawSubtitle
        .replace(" · Rehberde kayıtlı değil", "")
        .replace("Rehberde kayıtlı değil", "")
        .trim()
    val headerSubtitle = when {
        baseSubtitle.isNotBlank() && totalCount > 0 ->
            "$baseSubtitle · ${stringResource(Res.string.detail_sessions_count, totalCount)}"
        baseSubtitle.isNotBlank() -> baseSubtitle
        totalCount > 0 -> stringResource(Res.string.detail_sessions_count, totalCount)
        else -> ""
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SutBackground),
    ) {
        ChatDetailTopBar(
            title = title,
            subtitle = headerSubtitle,
            isGroup = false,
            showUnsavedIcon = showUnsavedBadge,
            showBack = showBackButton,
            onBack = onBack,
            onCopyNumber = digits?.let { d -> { onCopyNumber("+$d") } },
            onOpenWhatsApp = digits?.let { d -> { onOpenWhatsAppChat(d) } },
        )

        if (uiState.isLoading && uiState.stats == null) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = KahvePrimary)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = screenPadding, vertical = Dimens.Space12),
            ) {
                PrivacyBottomPill()
            }
            return
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space10),
            contentPadding = PaddingValues(top = Dimens.Space16, bottom = 72.dp),
        ) {
            if (uiState.error != null) {
                item(key = "error") {
                    CoreErrorCard(message = uiState.error, onRetry = onRetry)
                }
            }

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
                            subtitle = stringResource(
                                if (uiState.openedFromGroup) {
                                    Res.string.detail_no_activity_from_group_subtitle
                                } else {
                                    Res.string.detail_no_activity_subtitle
                                },
                            ),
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
                                valueColor = TarcinText,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                label = stringResource(Res.string.contact_stat_sent),
                                value = stats.sent.toString(),
                                valueColor = WwColors.SentFg,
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
                                valueColor = KahvePrimary,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                label = stringResource(Res.string.contact_stat_longest),
                                value = formatDuration(stats.longestTypedMs, isEnglish = isEnglish),
                                valueColor = EspressoText,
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
                SectionHeader(
                    title = stringResource(Res.string.detail_history_title),
                    isEnglish = isEnglish,
                )
            }

            if (uiState.sessions.isEmpty()) {
                item(key = "sessions_empty") {
                    Text(
                        text = stringResource(Res.string.contact_sessions_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                        modifier = Modifier.padding(horizontal = Dimens.Space8),
                    )
                }
            } else {
                grouped.forEach { (date, daySessions) ->
                    item(key = "day_$date") {
                        DayPillSeparator(
                            date = date,
                            today = todayDate,
                            isEnglish = isEnglish,
                        )
                    }
                    itemsIndexed(daySessions, key = { _, s -> s.id }) { idx, session ->
                        val nextSameSender = idx + 1 < daySessions.size &&
                            daySessions[idx + 1].senderId == session.senderId
                        SessionBubbleCard(
                            session = session,
                            nowMs = uiState.nowMs,
                            showSender = false,
                            stackedWithNext = nextSameSender,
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
                        CircularProgressIndicator(color = KahvePrimary)
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(SutBackground)
                .padding(horizontal = screenPadding, vertical = Dimens.Space12),
        ) {
            PrivacyBottomPill()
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
            onCopyText = digits?.let { d -> { onCopyNumber("+$d") } },
            onOpenWhatsApp = digits?.let { d -> { _ -> onOpenWhatsAppChat(d) } },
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

/**
 * Centered Latte day separator pill (`SohbetDetay.dc.html` line 42: "Bugün", "Dün", "25 Kas").
 */
@Composable
internal fun DayPillSeparator(
    date: LocalDate,
    today: LocalDate,
    isEnglish: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Dimens.Space4),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = LatteSurfaceVariant,
            shape = RoundedCornerShape(10.dp),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Text(
                text = formatDayPill(date = date, today = today, isEnglish = isEnglish),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MutedText,
                modifier = Modifier.padding(horizontal = Dimens.Space12, vertical = Dimens.Space4),
            )
        }
    }
}
