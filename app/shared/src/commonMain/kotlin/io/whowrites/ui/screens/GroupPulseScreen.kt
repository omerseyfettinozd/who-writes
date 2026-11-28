package io.whowrites.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.whowrites.model.MemberStat
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.day_fri
import io.whowrites.shared.resources.day_full_fri
import io.whowrites.shared.resources.day_full_mon
import io.whowrites.shared.resources.day_full_sat
import io.whowrites.shared.resources.day_full_sun
import io.whowrites.shared.resources.day_full_thu
import io.whowrites.shared.resources.day_full_tue
import io.whowrites.shared.resources.day_full_wed
import io.whowrites.shared.resources.day_mon
import io.whowrites.shared.resources.day_sat
import io.whowrites.shared.resources.day_sun
import io.whowrites.shared.resources.day_thu
import io.whowrites.shared.resources.day_tue
import io.whowrites.shared.resources.day_wed
import io.whowrites.shared.resources.chat_counter_ghost
import io.whowrites.shared.resources.chat_counter_sent
import io.whowrites.shared.resources.group_all_members
import io.whowrites.shared.resources.group_busiest
import io.whowrites.shared.resources.group_heatmap_title
import io.whowrites.shared.resources.group_history_title
import io.whowrites.shared.resources.group_leaders_title
import io.whowrites.shared.resources.group_member_go_contact
import io.whowrites.shared.resources.group_member_mode_label
import io.whowrites.shared.resources.group_member_rules
import io.whowrites.shared.resources.group_members_count
import io.whowrites.shared.resources.group_members_empty
import io.whowrites.shared.resources.group_mode_title
import io.whowrites.shared.resources.group_subtitle
import io.whowrites.shared.resources.group_toggle_members_cd
import io.whowrites.shared.resources.contact_sessions_empty
import io.whowrites.shared.resources.mode_default_in_use
import io.whowrites.shared.resources.mode_group_setting_in_use
import io.whowrites.shared.resources.mode_reset_default
import io.whowrites.ui.components.ActivityHeatmap
import io.whowrites.ui.components.Avatar
import io.whowrites.ui.components.ChatDetailTopBar
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.LiveTypingStrip
import io.whowrites.ui.components.ModePill
import io.whowrites.ui.components.ModeCard
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SegmentedSelector
import io.whowrites.ui.components.SessionHistoryCard
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.WwSecondaryButton
import io.whowrites.ui.components.busiestCell
import io.whowrites.ui.components.ruleModeDescription
import io.whowrites.ui.components.modeShortLabels
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.model.RuleMode
import io.whowrites.util.dayKey
import io.whowrites.util.formatDayHeader
import io.whowrites.util.stripJidDomain
import io.whowrites.viewmodel.GroupPulseUiState
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private val MODES = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)

/**
 * "Grup Nabzı", DESIGN v2.1 §E: live typing strip, group mode card, leaderboard, heatmap,
 * expandable members (per-member mode sheet) and the group history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupPulseContent(
    uiState: GroupPulseUiState,
    defaultGroupMode: String,
    screenPadding: Dp,
    showBackButton: Boolean,
    isEnglish: Boolean,
    onBack: () -> Unit,
    onSetGroupMode: (String) -> Unit,
    onClearGroupRule: () -> Unit,
    onSetParticipantMode: (String, String) -> Unit,
    onClearParticipantRule: (String) -> Unit,
    onOpenContact: (String) -> Unit,
    onLoadMoreSessions: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var membersExpanded by remember(uiState.groupId) { mutableStateOf(false) }
    var selectedMemberId by remember(uiState.groupId) { mutableStateOf<String?>(null) }
    var scrollTick by remember(uiState.groupId) { mutableIntStateOf(0) }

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

    val pulse = uiState.pulse
    val group = pulse?.group
    val members = pulse?.members.orEmpty()
    val leaders = pulse?.leaders.orEmpty()
    val live = pulse?.live.orEmpty()
    val heatmap = pulse?.heatmap.orEmpty()
    val hasHeatmap = heatmap.any { row -> row.any { it > 0 } }

    val title = group?.title?.ifBlank { null } ?: stripJidDomain(uiState.groupId)
    val memberTotal = group?.memberCount ?: members.size
    val typedCount = members.count { it.total > 0 }
    val subtitle = if (pulse != null) {
        stringResource(Res.string.group_subtitle, memberTotal, typedCount)
    } else {
        ""
    }

    val todayDate = remember(uiState.nowMs) { dayKey(uiState.nowMs) }
    val grouped = remember(uiState.sessions) { uiState.sessions.groupBy { dayKey(it.startedAt) } }

    // Index of the "members" header item, used by "Üye kuralları" / "Tüm üyeler" jumps.
    val membersIndex = (if (uiState.error != null) 1 else 0) +
        (if (live.isNotEmpty()) 1 else 0) + 1 +
        (if (leaders.isNotEmpty()) 1 else 0) +
        (if (hasHeatmap) 1 else 0)
    LaunchedEffect(scrollTick) {
        if (scrollTick > 0) listState.animateScrollToItem(membersIndex)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain),
    ) {
        ChatDetailTopBar(
            title = title,
            subtitle = subtitle,
            isGroup = true,
            showUnsavedIcon = false,
            showBack = showBackButton,
            onBack = onBack,
            onCopyNumber = null,
            onOpenWhatsApp = onOpenWhatsApp,
        )

        if (uiState.isLoading && pulse == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentCyan)
            }
            return
        }

        val dayShort = listOf(
            stringResource(Res.string.day_mon), stringResource(Res.string.day_tue),
            stringResource(Res.string.day_wed), stringResource(Res.string.day_thu),
            stringResource(Res.string.day_fri), stringResource(Res.string.day_sat),
            stringResource(Res.string.day_sun),
        )
        val dayFull = listOf(
            stringResource(Res.string.day_full_mon), stringResource(Res.string.day_full_tue),
            stringResource(Res.string.day_full_wed), stringResource(Res.string.day_full_thu),
            stringResource(Res.string.day_full_fri), stringResource(Res.string.day_full_sat),
            stringResource(Res.string.day_full_sun),
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
            contentPadding = PaddingValues(top = Dimens.Space16, bottom = Dimens.Space24),
        ) {
            if (uiState.error != null) {
                item(key = "error") { CoreErrorCard(message = uiState.error, onRetry = onRetry) }
            }

            if (live.isNotEmpty()) {
                item(key = "live") { LiveTypingStrip(sessions = live) }
            }

            // Group mode card
            item(key = "mode_card") {
                val groupMode = group?.mode?.takeIf { it.isNotBlank() }
                ModeCard(
                    title = stringResource(Res.string.group_mode_title),
                    selectedMode = groupMode ?: defaultGroupMode,
                    hasRule = groupMode != null,
                    defaultNote = stringResource(Res.string.mode_default_in_use),
                    saving = uiState.isSaving,
                    onSelect = onSetGroupMode,
                    onReset = onClearGroupRule,
                    footer = {
                        if (members.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(Dimens.Space6))
                            TextButton(
                                onClick = {
                                    membersExpanded = true
                                    scrollTick++
                                },
                            ) {
                                Text(
                                    text = stringResource(Res.string.group_member_rules, uiState.memberRuleCount),
                                    color = AccentCyan,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    },
                )
            }

            // Leaderboard
            if (leaders.isNotEmpty()) {
                item(key = "leaders") {
                    val maxGhost = leaders.maxOf { it.ghost }.coerceAtLeast(1)
                    SettingsCard(title = stringResource(Res.string.group_leaders_title)) {
                        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space10)) {
                            leaders.take(5).forEachIndexed { index, member ->
                                LeaderRow(rank = index + 1, member = member, maxGhost = maxGhost)
                            }
                        }
                        if (members.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(Dimens.Space6))
                            TextButton(
                                onClick = {
                                    membersExpanded = true
                                    scrollTick++
                                },
                            ) {
                                Text(
                                    text = stringResource(Res.string.group_all_members),
                                    color = AccentCyan,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }

            // Heatmap
            if (hasHeatmap) {
                item(key = "heatmap") {
                    val busiest = pulse?.busiest?.takeIf { it.day in 0..6 && it.hour in 0..23 }
                        ?.let { it.day to it.hour } ?: busiestCell(heatmap)
                    SettingsCard(title = stringResource(Res.string.group_heatmap_title)) {
                        ActivityHeatmap(grid = heatmap, dayLabels = dayShort)
                        if (busiest != null) {
                            Spacer(modifier = Modifier.height(Dimens.Space8))
                            Text(
                                text = stringResource(
                                    Res.string.group_busiest,
                                    dayFull[busiest.first],
                                    busiest.second.toString().padStart(2, '0') + ":00",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = AccentCyan,
                            )
                        }
                    }
                }
            }

            // Members (expandable)
            item(key = "members_header") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Shapes.Card)
                        .clickable { membersExpanded = !membersExpanded },
                    color = BgSurface,
                    shape = Shapes.Card,
                    border = BorderStroke(Dimens.BorderWidth, StrokeSubtle),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimens.CardPadding, vertical = Dimens.Space12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(Res.string.group_members_count, members.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Icon(
                            imageVector = if (membersExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(Res.string.group_toggle_members_cd),
                            tint = TextMuted,
                        )
                    }
                }
            }
            if (membersExpanded) {
                if (members.isEmpty()) {
                    item(key = "members_empty") {
                        Text(
                            text = stringResource(Res.string.group_members_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                } else {
                    items(items = members, key = { "member_${it.id}" }) { member ->
                        MemberRow(member = member, onClick = { selectedMemberId = member.id })
                    }
                }
            }

            // History
            item(key = "history_header") {
                SectionHeader(title = stringResource(Res.string.group_history_title))
            }
            if (uiState.sessions.isEmpty()) {
                item(key = "history_empty") {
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
                            showSender = true,
                            isEnglish = isEnglish,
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

    val selectedMember = selectedMemberId?.let { id -> members.firstOrNull { it.id == id } }
    if (selectedMember != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedMemberId = null },
            sheetState = sheetState,
            containerColor = BgSurface,
        ) {
            MemberModeSheet(
                member = selectedMember,
                effectiveMode = selectedMember.mode?.takeIf { it.isNotBlank() }
                    ?: group?.mode?.takeIf { it.isNotBlank() }
                    ?: defaultGroupMode,
                inheritsGroup = group?.mode?.isNotBlank() == true,
                saving = uiState.isSaving,
                onSetMode = { onSetParticipantMode(selectedMember.id, it) },
                onReset = { onClearParticipantRule(selectedMember.id) },
                onOpenContact = {
                    val id = selectedMember.id
                    scope.launch {
                        sheetState.hide()
                        selectedMemberId = null
                        onOpenContact(id)
                    }
                },
            )
        }
    }
}

@Composable
private fun LeaderRow(rank: Int, member: MemberStat, maxGhost: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.width(16.dp),
        )
        Avatar(name = member.title, size = 32.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
        ) {
            Text(
                text = member.title,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(BgSurfaceAlt),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((member.ghost.toFloat() / maxGhost).coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(AccentRed.copy(alpha = 0.6f)),
                )
            }
        }
        Text(
            text = member.ghost.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = AccentRed,
            modifier = Modifier.width(32.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun MemberRow(member: MemberStat, onClick: () -> Unit) {
    val ghostText = if (member.ghost > 0) stringResource(Res.string.chat_counter_ghost, member.ghost) else null
    val sentText = if (member.sent > 0) stringResource(Res.string.chat_counter_sent, member.sent) else null
    val counters = buildAnnotatedString {
        var first = true
        fun part(text: String?, color: androidx.compose.ui.graphics.Color) {
            if (text == null) return
            if (!first) withStyle(SpanStyle(color = TextMuted)) { append(" · ") }
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(text) }
            first = false
        }
        part(ghostText, AccentRed)
        part(sentText, AccentGreen)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Shapes.Card)
            .clickable(onClick = onClick),
        color = BgSurface,
        shape = Shapes.Card,
        border = BorderStroke(Dimens.BorderWidth, StrokeSubtle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.Space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
        ) {
            Avatar(name = member.title, size = 36.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
            ) {
                Text(
                    text = member.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = member.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (counters.text.isNotEmpty()) {
                    Text(
                        text = counters,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                    )
                }
            }
            val mode = member.mode?.takeIf { it.isNotBlank() }
            if (mode != null) ModePill(mode = mode, short = true)
        }
    }
}

@Composable
private fun MemberModeSheet(
    member: MemberStat,
    effectiveMode: String,
    inheritsGroup: Boolean,
    saving: Boolean,
    onSetMode: (String) -> Unit,
    onReset: () -> Unit,
    onOpenContact: () -> Unit,
) {
    val hasRule = !member.mode.isNullOrBlank()
    val shortLabels = modeShortLabels()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.Space20, vertical = Dimens.Space8),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
        ) {
            Avatar(name = member.title, size = 48.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = member.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = member.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.group_member_mode_label),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.weight(1f),
            )
            if (hasRule) {
                TextButton(onClick = onReset, enabled = !saving) {
                    Text(
                        text = stringResource(Res.string.mode_reset_default),
                        color = AccentCyan,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (!hasRule) {
            Text(
                text = stringResource(
                    if (inheritsGroup) Res.string.mode_group_setting_in_use else Res.string.mode_default_in_use,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
        SegmentedSelector(
            options = MODES,
            selected = effectiveMode,
            labelOf = { shortLabels[it] ?: it },
            onSelect = { if (!saving) onSetMode(it) },
        )
        Text(
            text = ruleModeDescription(effectiveMode),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        WwSecondaryButton(
            text = stringResource(Res.string.group_member_go_contact),
            onClick = onOpenContact,
            icon = Icons.Rounded.Person,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(Dimens.Space16))
    }
}
