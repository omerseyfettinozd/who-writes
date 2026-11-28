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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.whowrites.model.MemberStat
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.chat_counter_ghost
import io.whowrites.shared.resources.chat_counter_sent
import io.whowrites.shared.resources.contact_sessions_empty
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
import io.whowrites.shared.resources.group_all_members
import io.whowrites.shared.resources.group_busiest
import io.whowrites.shared.resources.group_heatmap_title
import io.whowrites.shared.resources.group_history_title
import io.whowrites.shared.resources.group_leaders_empty
import io.whowrites.shared.resources.group_leaders_title
import io.whowrites.shared.resources.group_member_go_contact
import io.whowrites.shared.resources.group_member_mode_label
import io.whowrites.shared.resources.group_member_rules
import io.whowrites.shared.resources.group_members_count
import io.whowrites.shared.resources.group_members_count_excluding_you
import io.whowrites.shared.resources.group_members_count_partial
import io.whowrites.shared.resources.group_members_empty
import io.whowrites.shared.resources.group_mode_title
import io.whowrites.shared.resources.group_subtitle
import io.whowrites.shared.resources.group_toggle_members_cd
import io.whowrites.shared.resources.mode_default_in_use
import io.whowrites.shared.resources.mode_reset_default
import io.whowrites.ui.components.ActivityHeatmap
import io.whowrites.ui.components.Avatar
import io.whowrites.ui.components.ChatDetailTopBar
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.GroupedCardRow
import io.whowrites.ui.components.LiveTypingStrip
import io.whowrites.ui.components.ModeCard
import io.whowrites.ui.components.ModePill
import io.whowrites.ui.components.PrivacyBottomPill
import io.whowrites.ui.components.QuickRuleDialog
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SegmentedSelector
import io.whowrites.ui.components.SessionBubbleCard
import io.whowrites.ui.components.SessionDetailBottomSheet
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.WwCard
import io.whowrites.ui.components.WwSecondaryButton
import io.whowrites.ui.components.busiestCell
import io.whowrites.ui.components.groupRowPosition
import io.whowrites.ui.components.modeShortLabels
import io.whowrites.ui.components.modeSourceNote
import io.whowrites.ui.components.ruleModeDescription
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.TarcinText
import io.whowrites.ui.theme.WwColors
import io.whowrites.util.dayKey
import io.whowrites.util.normalizeDisplayText
import io.whowrites.util.senderDisplayName
import io.whowrites.util.stripJidDomain
import io.whowrites.viewmodel.GroupPulseUiState
import io.whowrites.viewmodel.ModeSource
import io.whowrites.viewmodel.ResolvedRuleMode
import io.whowrites.viewmodel.RuleStoreState
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private val MODES = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)

/**
 * "Grup Nabzı" (`SohbetDetay.dc.html` + DESIGN v2.2 §K3): live typing strip, group mode card,
 * leaderboard (Tarcin bars), heatmap (Kahve alpha), expandable grouped member list, chat-bubble
 * history with sender names in avatar color, and bottom privacy lock pill.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupPulseContent(
    uiState: GroupPulseUiState,
    rulesState: RuleStoreState,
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
    onCopyText: ((String) -> Unit)? = null,
    dismissOverlaysToken: Int = 0,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var membersExpanded by remember(uiState.groupId) { mutableStateOf(false) }
    var selectedMemberId by remember(uiState.groupId) { mutableStateOf<String?>(null) }
    var selectedSessionId by remember(uiState.groupId) { mutableStateOf<String?>(null) }
    var ruleTargetSession by remember(uiState.groupId) { mutableStateOf<Session?>(null) }
    var scrollTick by remember(uiState.groupId) { mutableIntStateOf(0) }

    LaunchedEffect(dismissOverlaysToken) {
        if (dismissOverlaysToken > 0) {
            selectedMemberId = null
            selectedSessionId = null
            ruleTargetSession = null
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

    val pulse = uiState.pulse
    val group = pulse?.group ?: uiState.groupSummary
    val members = pulse?.members.orEmpty()
    val ghostLeaders = pulse?.leaders.orEmpty().filter { it.ghost > 0 }
    val live = pulse?.live.orEmpty()
    val heatmap = pulse?.heatmap.orEmpty()
    val hasHeatmap = heatmap.any { row -> row.any { it > 0 } }

    val title = normalizeDisplayText(group?.title?.ifBlank { null } ?: stripJidDomain(uiState.groupId))
    val memberTotal = group?.memberCount ?: members.size
    val typedCount = members.count { it.total > 0 }
    val groupSubtitle = group?.subtitle
    val subtitle = when {
        pulse != null -> stringResource(Res.string.group_subtitle, memberTotal, typedCount)
        !groupSubtitle.isNullOrBlank() -> groupSubtitle
        else -> ""
    }

    val todayDate = remember(uiState.nowMs) { dayKey(uiState.nowMs) }
    val grouped = remember(uiState.sessions) { uiState.sessions.groupBy { dayKey(it.startedAt) } }

    val membersIndex = (if (uiState.error != null) 1 else 0) +
        (if (live.isNotEmpty()) 1 else 0) + 1 +
        (if (pulse != null) 1 else 0) +
        (if (hasHeatmap) 1 else 0)
    LaunchedEffect(scrollTick) {
        if (scrollTick > 0) listState.animateScrollToItem(membersIndex)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SutBackground),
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
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = screenPadding),
            contentPadding = PaddingValues(top = Dimens.Space16, bottom = 72.dp),
        ) {
            if (uiState.error != null) {
                item(key = "error") {
                    CoreErrorCard(
                        message = uiState.error,
                        onRetry = onRetry,
                        modifier = Modifier.padding(bottom = Dimens.Space10),
                    )
                }
            }

            if (live.isNotEmpty()) {
                item(key = "live") {
                    LiveTypingStrip(
                        sessions = live,
                        isEnglish = isEnglish,
                        modifier = Modifier.padding(bottom = Dimens.Space10),
                    )
                }
            }

            item(key = "mode_card") {
                val resolvedGroup = if (rulesState.isLoaded) {
                    rulesState.resolve(groupId = uiState.groupId, contactId = "", isGroupChat = true)
                } else {
                    val gm = group?.mode?.takeIf { it.isNotBlank() }
                    ResolvedRuleMode(
                        selectedMode = gm ?: rulesState.settings.defaultGroupMode,
                        hasOwnRule = gm != null,
                        source = if (gm != null) ModeSource.OWN_RULE else ModeSource.DEFAULT_GROUP,
                        vip = false,
                        rule = null,
                    )
                }
                ModeCard(
                    title = stringResource(Res.string.group_mode_title),
                    selectedMode = resolvedGroup.selectedMode,
                    hasRule = resolvedGroup.hasOwnRule,
                    defaultNote = stringResource(Res.string.mode_default_in_use),
                    saving = false,
                    onSelect = onSetGroupMode,
                    onReset = onClearGroupRule,
                    modifier = Modifier.padding(bottom = Dimens.Space10),
                    footer = {
                        if (members.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(Dimens.Space6))
                            Row(
                                modifier = Modifier
                                    .clip(Shapes.Button)
                                    .heightIn(min = Dimens.MinTouchTarget)
                                    .clickable {
                                        membersExpanded = true
                                        scrollTick++
                                    }
                                    .padding(horizontal = Dimens.Space4, vertical = Dimens.Space6),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = KahvePrimary,
                                    modifier = Modifier.size(Dimens.IconInline),
                                )
                                Text(
                                    text = stringResource(Res.string.group_member_rules, uiState.memberRuleCount),
                                    color = KahvePrimary,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                    },
                )
            }

            if (pulse != null) {
                item(key = "leaders") {
                    if (ghostLeaders.isNotEmpty()) {
                        val maxGhost = ghostLeaders.maxOf { it.ghost }.coerceAtLeast(1)
                        SettingsCard(
                            title = stringResource(Res.string.group_leaders_title),
                            modifier = Modifier.padding(bottom = Dimens.Space10),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space10)) {
                                ghostLeaders.take(5).forEachIndexed { index, member ->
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
                                    modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
                                    contentPadding = PaddingValues(horizontal = Dimens.Space8, vertical = Dimens.Space6),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.group_all_members),
                                        color = KahvePrimary,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    )
                                }
                            }
                        }
                    } else {
                        WwCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = Dimens.Space10),
                        ) {
                            Text(
                                text = stringResource(Res.string.group_leaders_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (hasHeatmap) {
                item(key = "heatmap") {
                    val busiest = pulse?.busiest?.takeIf { it.day in 0..6 && it.hour in 0..23 }
                        ?.let { it.day to it.hour } ?: busiestCell(heatmap)
                    SettingsCard(
                        title = stringResource(Res.string.group_heatmap_title),
                        modifier = Modifier.padding(bottom = Dimens.Space10),
                    ) {
                        ActivityHeatmap(grid = heatmap, dayLabels = dayShort)
                        if (busiest != null) {
                            Spacer(modifier = Modifier.height(Dimens.Space8))
                            Text(
                                text = stringResource(
                                    Res.string.group_busiest,
                                    dayFull[busiest.first],
                                    busiest.second.toString().padStart(2, '0') + ":00",
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = KahvePrimary,
                            )
                        }
                    }
                }
            }

            item(key = "members_header") {
                val membersTitle = when {
                    members.isNotEmpty() && memberTotal == members.size + 1 ->
                        stringResource(Res.string.group_members_count_excluding_you, members.size)
                    members.isNotEmpty() && memberTotal > members.size ->
                        stringResource(Res.string.group_members_count_partial, members.size, memberTotal)
                    else ->
                        stringResource(Res.string.group_members_count, members.size)
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Dimens.Space10)
                        .heightIn(min = Dimens.MinTouchTarget)
                        .clip(Shapes.Card)
                        .clickable { membersExpanded = !membersExpanded },
                    color = KremaSurface,
                    shape = Shapes.Card,
                    border = BorderStroke(Dimens.BorderWidth, CardOutline),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimens.CardPadding, vertical = Dimens.Space14),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = membersTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = EspressoText,
                        )
                        Icon(
                            imageVector = if (membersExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(Res.string.group_toggle_members_cd),
                            tint = MutedText,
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
                            color = MutedText,
                            modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = Dimens.Space6),
                        )
                    }
                } else {
                    itemsIndexed(items = members, key = { _, m -> "member_${m.id}" }) { idx, member ->
                        GroupedCardRow(
                            position = groupRowPosition(idx, members.size),
                            dividerStartIndent = 70.dp,
                        ) {
                            MemberRow(member = member, onClick = { selectedMemberId = member.id })
                        }
                    }
                    item(key = "members_bottom_spacer") {
                        Spacer(modifier = Modifier.height(Dimens.Space10))
                    }
                }
            }

            item(key = "history_header") {
                SectionHeader(
                    title = stringResource(Res.string.group_history_title),
                    isEnglish = isEnglish,
                    modifier = Modifier.padding(bottom = Dimens.Space6),
                )
            }
            if (uiState.sessions.isEmpty()) {
                item(key = "history_empty") {
                    Text(
                        text = stringResource(Res.string.contact_sessions_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                        modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = Dimens.Space6),
                    )
                }
            } else {
                grouped.forEach { (date, daySessions) ->
                    item(key = "day_$date") {
                        Box(modifier = Modifier.padding(bottom = Dimens.Space10)) {
                            DayPillSeparator(
                                date = date,
                                today = todayDate,
                                isEnglish = isEnglish,
                            )
                        }
                    }
                    itemsIndexed(daySessions, key = { _, s -> s.id }) { idx, session ->
                        val nextSameSender = idx + 1 < daySessions.size &&
                            daySessions[idx + 1].senderId == session.senderId
                        SessionBubbleCard(
                            session = session,
                            nowMs = uiState.nowMs,
                            showSender = true,
                            stackedWithNext = nextSameSender,
                            isEnglish = isEnglish,
                            onClick = { selectedSessionId = session.id },
                            onDelete = { onDeleteSession(session.id) },
                            modifier = Modifier
                                .animateItem()
                                .padding(bottom = Dimens.Space10),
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

    val selectedMember = selectedMemberId?.let { id -> members.firstOrNull { it.id == id } }
    if (selectedMember != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val resolvedMember = if (rulesState.isLoaded) {
            rulesState.resolve(groupId = uiState.groupId, contactId = selectedMember.id, isGroupChat = true)
        } else {
            val own = selectedMember.mode?.takeIf { it.isNotBlank() }
            val grp = group?.mode?.takeIf { it.isNotBlank() }
            ResolvedRuleMode(
                selectedMode = own ?: grp ?: rulesState.settings.defaultGroupMode,
                hasOwnRule = own != null,
                source = when {
                    own != null -> ModeSource.OWN_RULE
                    grp != null -> ModeSource.GROUP_RULE
                    else -> ModeSource.DEFAULT_GROUP
                },
                vip = false,
                rule = null,
            )
        }
        ModalBottomSheet(
            onDismissRequest = { selectedMemberId = null },
            sheetState = sheetState,
            containerColor = KremaSurface,
            shape = Shapes.SheetTop,
        ) {
            MemberModeSheet(
                member = selectedMember,
                resolved = resolvedMember,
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

    val selectedSession = selectedSessionId?.let { id -> uiState.sessions.firstOrNull { it.id == id } }
    if (selectedSession != null) {
        SessionDetailBottomSheet(
            session = selectedSession,
            nowMs = uiState.nowMs,
            isEnglish = isEnglish,
            onDismiss = { selectedSessionId = null },
            onOpenContactHistory = null,
            onOpenRulePicker = { ruleTargetSession = selectedSession },
            onDeleteSession = onDeleteSession,
            onCopyText = onCopyText,
            onOpenWhatsApp = { _ -> onOpenWhatsApp() },
        )
    }

    ruleTargetSession?.let { target ->
        val resolved = rulesState.resolve(
            groupId = uiState.groupId,
            contactId = target.senderId,
            isGroupChat = true,
        )
        QuickRuleDialog(
            targetName = target.senderDisplayName(),
            resolved = resolved,
            onConfirm = { mode -> onSetParticipantMode(target.senderId, mode) },
            onResetToDefault = { onClearParticipantRule(target.senderId) },
            onDismiss = { ruleTargetSession = null },
        )
    }
}

@Composable
private fun LeaderRow(rank: Int, member: MemberStat, maxGhost: Int) {
    val memberTitle = normalizeDisplayText(member.title)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = MutedText,
            modifier = Modifier.width(16.dp),
        )
        Avatar(name = memberTitle, size = 32.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
        ) {
            Text(
                text = memberTitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = EspressoText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(LatteSurfaceVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((member.ghost.toFloat() / maxGhost).coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(WwColors.LeaderBar),
                )
            }
        }
        Text(
            text = member.ghost.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = TarcinText,
            modifier = Modifier.width(32.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun MemberRow(member: MemberStat, onClick: () -> Unit) {
    val memberTitle = normalizeDisplayText(member.title)
    val memberSubtitle = normalizeDisplayText(member.subtitle)
    val ghostText = if (member.ghost > 0) stringResource(Res.string.chat_counter_ghost, member.ghost) else null
    val sentText = if (member.sent > 0) stringResource(Res.string.chat_counter_sent, member.sent) else null
    val counters = buildAnnotatedString {
        var first = true
        fun part(text: String?, color: androidx.compose.ui.graphics.Color) {
            if (text == null) return
            if (!first) withStyle(SpanStyle(color = MutedText)) { append(" · ") }
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(text) }
            first = false
        }
        part(ghostText, TarcinText)
        part(sentText, WwColors.SentFg)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinListRowHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = Dimens.RowHorizontalPadding, vertical = Dimens.RowVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
    ) {
        Avatar(name = memberTitle, size = 38.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = memberTitle,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                color = EspressoText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = memberSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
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

@Composable
private fun MemberModeSheet(
    member: MemberStat,
    resolved: ResolvedRuleMode,
    onSetMode: (String) -> Unit,
    onReset: () -> Unit,
    onOpenContact: () -> Unit,
) {
    val memberTitle = normalizeDisplayText(member.title)
    val memberSubtitle = normalizeDisplayText(member.subtitle)
    val hasRule = resolved.hasOwnRule
    val shortLabels = modeShortLabels()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = Dimens.Space20)
            .padding(top = Dimens.Space8, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
        ) {
            Avatar(name = memberTitle, size = Dimens.AvatarChats)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = memberTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = EspressoText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = memberSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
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
                color = MutedText,
                modifier = Modifier.weight(1f),
            )
            if (hasRule) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
                ) {
                    Text(
                        text = stringResource(Res.string.mode_reset_default),
                        color = KahvePrimary,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
        if (!hasRule) {
            Text(
                text = modeSourceNote(resolved.source),
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
        }
        SegmentedSelector(
            options = MODES,
            selected = resolved.selectedMode,
            labelOf = { shortLabels[it] ?: it },
            onSelect = onSetMode,
        )
        Text(
            text = ruleModeDescription(resolved.selectedMode),
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        WwSecondaryButton(
            text = stringResource(Res.string.group_member_go_contact),
            onClick = onOpenContact,
            icon = Icons.Rounded.Person,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
