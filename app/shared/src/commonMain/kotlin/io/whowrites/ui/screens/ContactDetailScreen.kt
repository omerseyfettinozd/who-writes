package io.whowrites.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.whowrites.model.Contact
import io.whowrites.model.RuleMode
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_add
import io.whowrites.shared.resources.action_back
import io.whowrites.shared.resources.action_cancel
import io.whowrites.shared.resources.contact_detail_participants_count
import io.whowrites.shared.resources.contact_group_add_participant
import io.whowrites.shared.resources.contact_group_no_participant_rules
import io.whowrites.shared.resources.contact_group_participant_rules
import io.whowrites.shared.resources.contact_group_pick_participant
import io.whowrites.shared.resources.contact_hour_distribution
import io.whowrites.shared.resources.contact_rule_card_desc
import io.whowrites.shared.resources.contact_rule_card_title
import io.whowrites.shared.resources.contact_rule_use_default
import io.whowrites.shared.resources.contact_rule_vip
import io.whowrites.shared.resources.contact_sessions_empty
import io.whowrites.shared.resources.contact_sessions_section
import io.whowrites.shared.resources.contact_stat_avg
import io.whowrites.shared.resources.contact_stat_ghost
import io.whowrites.shared.resources.contact_stat_longest
import io.whowrites.shared.resources.contact_stat_sent
import io.whowrites.shared.resources.rules_delete_cd
import io.whowrites.ui.components.Avatar
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.HourHistogram
import io.whowrites.ui.components.ModePill
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SegmentedSelector
import io.whowrites.ui.components.SessionCard
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.StatTile
import io.whowrites.ui.components.SwitchRow
import io.whowrites.ui.components.WwSecondaryButton
import io.whowrites.ui.components.ruleModeLabel
import io.whowrites.ui.theme.AccentBlue
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.displayName
import io.whowrites.util.formatDuration
import io.whowrites.util.stripJidDomain
import io.whowrites.viewmodel.ContactDetailUiState
import org.jetbrains.compose.resources.stringResource

@Composable
fun ContactDetailContent(
    uiState: ContactDetailUiState,
    screenPadding: Dp,
    showBackButton: Boolean,
    isEnglish: Boolean,
    onBack: () -> Unit,
    onSetMode: (String) -> Unit,
    onClearRule: () -> Unit,
    onSetVip: (Boolean) -> Unit,
    onSetParticipantRule: (String, String) -> Unit,
    onDeleteParticipantRule: (String) -> Unit,
    onLoadMoreSessions: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var showAddParticipantDialog by remember { mutableStateOf(false) }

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

    val allModes = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)
    val modeLabels = allModes.associateWith { ruleModeLabel(it) }
    val participantsById = remember(uiState.participants) {
        uiState.participants.associateBy { it.id }
    }

    val contactName = uiState.contact?.displayName() ?: stripJidDomain(uiState.contactId)
    val subtitle = if (uiState.isGroup) {
        stringResource(Res.string.contact_detail_participants_count, uiState.participants.size)
    } else {
        uiState.contact?.phone?.ifBlank { null } ?: stripJidDomain(uiState.contactId)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain),
    ) {
        if (showBackButton) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Dimens.Space8, vertical = Dimens.Space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(Res.string.action_back),
                        tint = TextPrimary,
                    )
                }
                Text(
                    text = contactName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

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

            // Header: Avatar 64, name, phone / participant count
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space16),
                ) {
                    Avatar(name = contactName, size = Dimens.AvatarLarge)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
                    ) {
                        Text(
                            text = contactName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
            }

            // 2x2 Stats Grid
            uiState.stats?.let { stats ->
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

                // 24-hour distribution bar chart
                item(key = "hour_histogram") {
                    SettingsCard(title = stringResource(Res.string.contact_hour_distribution)) {
                        HourHistogram(hours = stats.hourHistogram)
                    }
                }
            }

            // Rule Card
            item(key = "rule_card") {
                SettingsCard(
                    title = stringResource(Res.string.contact_rule_card_title),
                    description = stringResource(Res.string.contact_rule_card_desc),
                    headerTrailing = if (uiState.rule != null) {
                        {
                            TextButton(
                                onClick = onClearRule,
                                enabled = !uiState.isSavingRule,
                            ) {
                                Text(
                                    text = stringResource(Res.string.contact_rule_use_default),
                                    color = AccentCyan,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    } else {
                        null
                    },
                ) {
                    SegmentedSelector(
                        options = allModes,
                        selected = uiState.rule?.mode,
                        labelOf = { modeLabels[it] ?: it },
                        onSelect = onSetMode,
                    )
                    Spacer(modifier = Modifier.height(Dimens.Space8))
                    SwitchRow(
                        title = stringResource(Res.string.contact_rule_vip),
                        checked = uiState.rule?.vip == true,
                        onCheckedChange = onSetVip,
                        enabled = !uiState.isSavingRule,
                    )

                    if (uiState.isGroup) {
                        HorizontalDivider(
                            color = StrokeSubtle,
                            modifier = Modifier.padding(vertical = Dimens.Space10),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(Res.string.contact_group_participant_rules),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            WwSecondaryButton(
                                text = stringResource(Res.string.contact_group_add_participant),
                                onClick = { showAddParticipantDialog = true },
                                icon = Icons.Rounded.Add,
                                enabled = uiState.participants.isNotEmpty() && !uiState.isSavingRule,
                            )
                        }
                        Spacer(modifier = Modifier.height(Dimens.Space8))

                        if (uiState.participantRules.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.contact_group_no_participant_rules),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space8)) {
                                uiState.participantRules.forEach { pRule ->
                                    val pName = participantsById[pRule.contactId]?.displayName()
                                        ?: stripJidDomain(pRule.contactId)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                                    ) {
                                        Text(
                                            text = pName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        ModePill(mode = pRule.mode)
                                        if (pRule.id != null) {
                                            IconButton(
                                                onClick = { onDeleteParticipantRule(pRule.id) },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = stringResource(Res.string.rules_delete_cd),
                                                    tint = AccentRed,
                                                    modifier = Modifier.size(Dimens.IconInline),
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

            // Sessions history section
            item(key = "sessions_header") {
                SectionHeader(title = stringResource(Res.string.contact_sessions_section))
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
                items(
                    items = uiState.sessions,
                    key = { it.id },
                ) { session ->
                    SessionCard(
                        session = session,
                        nowMs = uiState.nowMs,
                        isEnglish = isEnglish,
                        onClick = {},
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

    if (showAddParticipantDialog) {
        AddParticipantRuleDialog(
            participants = uiState.participants,
            onConfirm = { participantId, mode ->
                onSetParticipantRule(participantId, mode)
                showAddParticipantDialog = false
            },
            onDismiss = { showAddParticipantDialog = false },
        )
    }
}

@Composable
private fun AddParticipantRuleDialog(
    participants: List<Contact>,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedParticipant by remember(participants) { mutableStateOf(participants.firstOrNull()?.id) }
    var selectedMode by remember { mutableStateOf(RuleMode.GHOST) }
    val allModes = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)
    val modeLabels = allModes.associateWith { ruleModeLabel(it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgSurface,
        title = {
            Text(
                text = stringResource(Res.string.contact_group_pick_participant),
                color = TextPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space12)) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
                ) {
                    items(items = participants, key = { it.id }) { participant ->
                        val isSelected = participant.id == selectedParticipant
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedParticipant = participant.id }
                                .padding(vertical = Dimens.Space8, horizontal = Dimens.Space6),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
                        ) {
                            Avatar(name = participant.displayName(), size = 32.dp)
                            Text(
                                text = participant.displayName(),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (isSelected) AccentCyan else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                SegmentedSelector(
                    options = allModes,
                    selected = selectedMode,
                    labelOf = { modeLabels[it] ?: it },
                    onSelect = { selectedMode = it },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedParticipant != null,
                onClick = {
                    val target = selectedParticipant ?: return@TextButton
                    onConfirm(target, selectedMode)
                },
            ) {
                Text(
                    text = stringResource(Res.string.action_add),
                    color = AccentBlue,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(Res.string.action_cancel), color = TextMuted)
            }
        },
    )
}
