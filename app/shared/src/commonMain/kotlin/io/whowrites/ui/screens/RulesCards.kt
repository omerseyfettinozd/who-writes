package io.whowrites.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.whowrites.model.QuietHours
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Timing
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_cancel
import io.whowrites.shared.resources.action_confirm
import io.whowrites.shared.resources.action_delete
import io.whowrites.shared.resources.contact_vip_cd
import io.whowrites.shared.resources.day_fri
import io.whowrites.shared.resources.day_mon
import io.whowrites.shared.resources.day_sat
import io.whowrites.shared.resources.day_sun
import io.whowrites.shared.resources.day_thu
import io.whowrites.shared.resources.day_tue
import io.whowrites.shared.resources.day_wed
import io.whowrites.shared.resources.rules_advanced_toggle
import io.whowrites.shared.resources.rules_audio_desc
import io.whowrites.shared.resources.rules_audio_switch
import io.whowrites.shared.resources.rules_contact_in_groups
import io.whowrites.shared.resources.rules_default_dm
import io.whowrites.shared.resources.rules_default_group
import io.whowrites.shared.resources.rules_defaults_desc
import io.whowrites.shared.resources.rules_defaults_title
import io.whowrites.shared.resources.rules_delete_cd
import io.whowrites.shared.resources.rules_delete_confirm_title
import io.whowrites.shared.resources.rules_list_desc
import io.whowrites.shared.resources.rules_list_empty
import io.whowrites.shared.resources.rules_list_title
import io.whowrites.shared.resources.rules_quiet_desc
import io.whowrites.shared.resources.rules_quiet_enable
import io.whowrites.shared.resources.rules_quiet_pick_time
import io.whowrites.shared.resources.rules_quiet_range
import io.whowrites.shared.resources.rules_quiet_title
import io.whowrites.shared.resources.rules_quiet_vip_note
import io.whowrites.shared.resources.rules_rate_desc
import io.whowrites.shared.resources.rules_rate_label
import io.whowrites.shared.resources.rules_rate_title
import io.whowrites.shared.resources.rules_timing_desc
import io.whowrites.shared.resources.rules_timing_expire
import io.whowrites.shared.resources.rules_timing_grace
import io.whowrites.shared.resources.rules_timing_late
import io.whowrites.shared.resources.rules_timing_min_ghost
import io.whowrites.shared.resources.rules_timing_reset
import io.whowrites.shared.resources.rules_timing_seconds
import io.whowrites.shared.resources.rules_timing_seconds_dec
import io.whowrites.shared.resources.settings_rules_desc
import io.whowrites.shared.resources.settings_rules_title
import io.whowrites.shared.resources.settings_sound_switch
import io.whowrites.ui.components.ConfirmActionDialog
import io.whowrites.ui.components.ModePill
import io.whowrites.ui.components.SegmentedSelector
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.SliderRow
import io.whowrites.ui.components.SwitchRow
import io.whowrites.ui.components.TimeChipButton
import io.whowrites.ui.components.WwFilterChip
import io.whowrites.ui.components.modeShortLabels
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.DividerLine
import io.whowrites.ui.theme.ErrorRed
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.KurabiyeContainer
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.OnPrimaryContainerBrown
import io.whowrites.ui.theme.OnPrimaryCream
import io.whowrites.ui.theme.TarcinText
import io.whowrites.util.formatDecimalSeconds
import io.whowrites.util.normalizeDisplayText
import io.whowrites.util.stripJidDomain
import io.whowrites.viewmodel.RulesUiState
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val MODES = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)

@Composable
private fun SubSectionTitle(text: String, description: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space4)) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            color = EspressoText,
        )
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        color = DividerLine,
        thickness = Dimens.BorderWidth,
        modifier = Modifier.padding(vertical = Dimens.Space12),
    )
}

/**
 * "Bildirim kuralları" card: default modes, contact-rules-in-groups switch,
 * quiet hours (single-row "00:00 → 08:00"), rate limit, voice-note switch and collapsible
 * advanced timings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationRulesCard(
    uiState: RulesUiState,
    sound: Boolean = true,
    onSetSound: (Boolean) -> Unit = {},
    isEnglish: Boolean = false,
    onSetDefaultDmMode: (String) -> Unit,
    onSetDefaultGroupMode: (String) -> Unit,
    onSetContactRulesApplyInGroups: (Boolean) -> Unit,
    onUpdateQuietHours: (QuietHours) -> Unit,
    onSetRateLimit: (Int) -> Unit,
    onSetNotifyAudio: (Boolean) -> Unit,
    onUpdateTiming: (Timing) -> Unit,
    onResetTimingDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = uiState.settings

    var pickStartTime by remember { mutableStateOf(false) }
    var pickEndTime by remember { mutableStateOf(false) }
    var timingExpanded by remember { mutableStateOf(false) }

    var rateDraft by remember(settings.rateLimitPer10Min) {
        mutableFloatStateOf(settings.rateLimitPer10Min.coerceIn(1, 20).toFloat())
    }
    var expireDraftSec by remember(settings.timing.expireAfterMs) {
        mutableFloatStateOf((settings.timing.expireAfterMs / 1000f).coerceIn(10f, 60f))
    }
    var graceDraftSec by remember(settings.timing.sendGraceMs) {
        mutableFloatStateOf((settings.timing.sendGraceMs / 1000f).coerceIn(2f, 15f))
    }
    var minGhostDraftSec by remember(settings.timing.minGhostTypingMs) {
        mutableFloatStateOf((settings.timing.minGhostTypingMs / 1000f).coerceIn(0.5f, 5f))
    }
    var lateDraftSec by remember(settings.timing.lateMessageWindowMs) {
        mutableFloatStateOf((settings.timing.lateMessageWindowMs / 1000f).coerceIn(5f, 60f))
    }

    val dayItems = listOf(
        1 to stringResource(Res.string.day_mon),
        2 to stringResource(Res.string.day_tue),
        3 to stringResource(Res.string.day_wed),
        4 to stringResource(Res.string.day_thu),
        5 to stringResource(Res.string.day_fri),
        6 to stringResource(Res.string.day_sat),
        7 to stringResource(Res.string.day_sun),
    )
    val qh = settings.quietHours
    val shortLabels = modeShortLabels()

    SettingsCard(
        title = stringResource(Res.string.settings_rules_title),
        description = stringResource(Res.string.settings_rules_desc),
        modifier = modifier,
    ) {
        SubSectionTitle(
            text = stringResource(Res.string.rules_defaults_title),
            description = stringResource(Res.string.rules_defaults_desc),
        )
        Spacer(modifier = Modifier.height(Dimens.Space10))
        Text(
            text = stringResource(Res.string.rules_default_dm),
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )
        Spacer(modifier = Modifier.height(Dimens.Space6))
        SegmentedSelector(
            options = MODES,
            selected = settings.defaultDmMode,
            labelOf = { shortLabels[it] ?: it },
            onSelect = onSetDefaultDmMode,
        )
        Spacer(modifier = Modifier.height(Dimens.Space12))
        Text(
            text = stringResource(Res.string.rules_default_group),
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )
        Spacer(modifier = Modifier.height(Dimens.Space6))
        SegmentedSelector(
            options = MODES,
            selected = settings.defaultGroupMode,
            labelOf = { shortLabels[it] ?: it },
            onSelect = onSetDefaultGroupMode,
        )
        Spacer(modifier = Modifier.height(Dimens.Space8))
        SwitchRow(
            title = stringResource(Res.string.rules_contact_in_groups),
            checked = settings.contactRulesApplyInGroups,
            onCheckedChange = onSetContactRulesApplyInGroups,
        )

        SectionDivider()

        SubSectionTitle(
            text = stringResource(Res.string.rules_quiet_title),
            description = stringResource(Res.string.rules_quiet_desc),
        )
        Spacer(modifier = Modifier.height(Dimens.Space6))
        SwitchRow(
            title = stringResource(Res.string.rules_quiet_enable),
            checked = qh.enabled,
            onCheckedChange = { onUpdateQuietHours(qh.copy(enabled = it)) },
        )
        Text(
            text = stringResource(Res.string.rules_quiet_range),
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
            modifier = Modifier.alpha(if (qh.enabled) 1f else 0.45f),
        )
        Spacer(modifier = Modifier.height(Dimens.Space6))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            TimeChipButton(
                time = qh.start,
                onClick = { pickStartTime = true },
                enabled = qh.enabled,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "→",
                style = MaterialTheme.typography.titleMedium,
                color = MutedText,
                modifier = Modifier.alpha(if (qh.enabled) 1f else 0.45f),
            )
            TimeChipButton(
                time = qh.end,
                onClick = { pickEndTime = true },
                enabled = qh.enabled,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(Dimens.Space10))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space6),
        ) {
            dayItems.forEach { (dayNum, label) ->
                val active = dayNum in qh.days
                WwFilterChip(
                    label = label,
                    selected = active,
                    enabled = qh.enabled,
                    onClick = {
                        val nextDays = if (active) {
                            qh.days.filterNot { it == dayNum }
                        } else {
                            (qh.days + dayNum).distinct().sorted()
                        }
                        onUpdateQuietHours(qh.copy(days = nextDays))
                    },
                )
            }
        }
        Spacer(modifier = Modifier.height(Dimens.Space8))
        Text(
            text = stringResource(Res.string.rules_quiet_vip_note),
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )

        SectionDivider()

        val shownLimit = rateDraft.roundToInt().coerceIn(1, 20)
        SubSectionTitle(
            text = stringResource(Res.string.rules_rate_title),
            description = stringResource(Res.string.rules_rate_desc),
        )
        SliderRow(
            title = stringResource(Res.string.rules_rate_label, shownLimit),
            value = rateDraft,
            valueRange = 1f..20f,
            steps = 18,
            valueLabel = shownLimit.toString(),
            onValueChange = { rateDraft = it },
            onValueChangeFinished = { onSetRateLimit(rateDraft.roundToInt().coerceIn(1, 20)) },
        )

        SectionDivider()

        SwitchRow(
            title = stringResource(Res.string.rules_audio_switch),
            subtitle = stringResource(Res.string.rules_audio_desc),
            checked = settings.notifyAudio,
            onCheckedChange = onSetNotifyAudio,
        )

        Spacer(modifier = Modifier.height(Dimens.Space6))

        SwitchRow(
            title = stringResource(Res.string.settings_sound_switch),
            checked = sound,
            onCheckedChange = onSetSound,
        )

        SectionDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                SubSectionTitle(
                    text = stringResource(Res.string.rules_advanced_toggle),
                    description = stringResource(Res.string.rules_timing_desc),
                )
            }
            IconButton(
                onClick = { timingExpanded = !timingExpanded },
                modifier = Modifier.size(Dimens.MinTouchTarget),
            ) {
                Icon(
                    imageVector = if (timingExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(Res.string.rules_advanced_toggle),
                    tint = MutedText,
                )
            }
        }
        AnimatedVisibility(visible = timingExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space6)) {
                val expireSec = expireDraftSec.roundToInt()
                SliderRow(
                    title = stringResource(Res.string.rules_timing_expire),
                    value = expireDraftSec,
                    valueRange = 10f..60f,
                    valueLabel = stringResource(Res.string.rules_timing_seconds, expireSec),
                    onValueChange = { expireDraftSec = it },
                    onValueChangeFinished = {
                        onUpdateTiming(settings.timing.copy(expireAfterMs = expireDraftSec.roundToLong() * 1000L))
                    },
                )

                val graceSec = graceDraftSec.roundToInt()
                SliderRow(
                    title = stringResource(Res.string.rules_timing_grace),
                    value = graceDraftSec,
                    valueRange = 2f..15f,
                    valueLabel = stringResource(Res.string.rules_timing_seconds, graceSec),
                    onValueChange = { graceDraftSec = it },
                    onValueChangeFinished = {
                        onUpdateTiming(settings.timing.copy(sendGraceMs = graceDraftSec.roundToLong() * 1000L))
                    },
                )

                val minGhostMs = ((minGhostDraftSec * 2f).roundToInt() * 500L).coerceIn(500L, 5000L)
                SliderRow(
                    title = stringResource(Res.string.rules_timing_min_ghost),
                    value = minGhostDraftSec,
                    valueRange = 0.5f..5f,
                    steps = 8,
                    valueLabel = stringResource(
                        Res.string.rules_timing_seconds_dec,
                        formatDecimalSeconds(minGhostMs, isEnglish = isEnglish),
                    ),
                    onValueChange = { minGhostDraftSec = it },
                    onValueChangeFinished = {
                        val snapped = ((minGhostDraftSec * 2f).roundToInt() * 500L).coerceIn(500L, 5000L)
                        onUpdateTiming(settings.timing.copy(minGhostTypingMs = snapped))
                    },
                )

                val lateSec = lateDraftSec.roundToInt()
                SliderRow(
                    title = stringResource(Res.string.rules_timing_late),
                    value = lateDraftSec,
                    valueRange = 5f..60f,
                    valueLabel = stringResource(Res.string.rules_timing_seconds, lateSec),
                    onValueChange = { lateDraftSec = it },
                    onValueChangeFinished = {
                        onUpdateTiming(settings.timing.copy(lateMessageWindowMs = lateDraftSec.roundToLong() * 1000L))
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onResetTimingDefaults) {
                        Text(
                            text = stringResource(Res.string.rules_timing_reset),
                            color = KahvePrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    if (pickStartTime) {
        TimePickerDialog(
            initialTime = qh.start,
            onConfirm = { formatted ->
                onUpdateQuietHours(qh.copy(start = formatted))
                pickStartTime = false
            },
            onDismiss = { pickStartTime = false },
        )
    }
    if (pickEndTime) {
        TimePickerDialog(
            initialTime = qh.end,
            onConfirm = { formatted ->
                onUpdateQuietHours(qh.copy(end = formatted))
                pickEndTime = false
            },
            onDismiss = { pickEndTime = false },
        )
    }
}

/** "Özel kurallar" card: per contact / group / member rules with delete. */
@Composable
fun CustomRulesCard(
    uiState: RulesUiState,
    onDeleteRule: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDeleteRule by remember { mutableStateOf<Rule?>(null) }

    SettingsCard(
        title = stringResource(Res.string.rules_list_title),
        description = stringResource(Res.string.rules_list_desc),
        modifier = modifier,
    ) {
        if (uiState.rules.isEmpty()) {
            Text(
                text = stringResource(Res.string.rules_list_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )
        } else {
            Column {
                uiState.rules.forEachIndexed { idx, rule ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = DividerLine,
                            thickness = Dimens.BorderWidth,
                            modifier = Modifier.padding(vertical = Dimens.Space6),
                        )
                    }
                    RuleListRow(
                        rule = rule,
                        titlesById = uiState.titlesById,
                        onDelete = { pendingDeleteRule = rule },
                    )
                }
            }
        }
    }

    pendingDeleteRule?.let { target ->
        val targetId = target.id
        if (targetId != null) {
            ConfirmActionDialog(
                title = stringResource(Res.string.rules_delete_confirm_title),
                message = formatRuleTarget(target, uiState.titlesById),
                confirmText = stringResource(Res.string.action_delete),
                confirmColor = ErrorRed,
                onConfirm = { onDeleteRule(targetId) },
                onDismiss = { pendingDeleteRule = null },
            )
        }
    }
}

@Composable
private fun RuleListRow(
    rule: Rule,
    titlesById: Map<String, String>,
    onDelete: () -> Unit,
) {
    val label = formatRuleTarget(rule, titlesById)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .padding(vertical = Dimens.Space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = EspressoText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (rule.vip) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = stringResource(Res.string.contact_vip_cd),
                    tint = TarcinText,
                    modifier = Modifier.size(Dimens.IconVip),
                )
            }
        }
        ModePill(mode = rule.mode, short = true)
        if (rule.id != null) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(Dimens.MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(Res.string.rules_delete_cd),
                    tint = ErrorRed,
                    modifier = Modifier.size(Dimens.IconInline),
                )
            }
        }
    }
}

private fun formatRuleTarget(rule: Rule, titlesById: Map<String, String>): String {
    val groupName = rule.groupId.takeIf { it.isNotEmpty() }?.let { gid ->
        normalizeDisplayText(titlesById[gid] ?: stripJidDomain(gid))
    }
    val contactName = rule.contactId.takeIf { it.isNotEmpty() }?.let { cid ->
        normalizeDisplayText(titlesById[cid] ?: stripJidDomain(cid))
    }
    return when {
        groupName != null && contactName != null -> "$contactName · $groupName"
        groupName != null -> groupName
        contactName != null -> contactName
        else -> rule.id.orEmpty()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialTime: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val parts = initialTime.split(":")
    val initialHour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 0
    val initialMinute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    val state = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KremaSurface,
        title = {
            Text(
                text = stringResource(Res.string.rules_quiet_pick_time),
                style = MaterialTheme.typography.titleLarge,
                color = EspressoText,
            )
        },
        text = {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = LatteSurfaceVariant,
                    clockDialSelectedContentColor = OnPrimaryCream,
                    clockDialUnselectedContentColor = EspressoText,
                    selectorColor = KahvePrimary,
                    containerColor = KremaSurface,
                    timeSelectorSelectedContainerColor = KurabiyeContainer,
                    timeSelectorUnselectedContainerColor = LatteSurfaceVariant,
                    timeSelectorSelectedContentColor = OnPrimaryContainerBrown,
                    timeSelectorUnselectedContentColor = EspressoText,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val formatted = "${state.hour.toString().padStart(2, '0')}:" +
                        state.minute.toString().padStart(2, '0')
                    onConfirm(formatted)
                },
            ) {
                Text(
                    text = stringResource(Res.string.action_confirm),
                    color = KahvePrimary,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(Res.string.action_cancel), color = MutedText)
            }
        },
    )
}
