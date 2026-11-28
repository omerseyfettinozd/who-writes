package io.whowrites.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.whowrites.model.Contact
import io.whowrites.model.QuietHours
import io.whowrites.model.Rule
import io.whowrites.model.RuleMode
import io.whowrites.model.Timing
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_cancel
import io.whowrites.shared.resources.action_confirm
import io.whowrites.shared.resources.action_continue
import io.whowrites.shared.resources.contact_vip_cd
import io.whowrites.shared.resources.day_fri
import io.whowrites.shared.resources.day_mon
import io.whowrites.shared.resources.day_sat
import io.whowrites.shared.resources.day_sun
import io.whowrites.shared.resources.day_thu
import io.whowrites.shared.resources.day_tue
import io.whowrites.shared.resources.day_wed
import io.whowrites.shared.resources.rules_audio_desc
import io.whowrites.shared.resources.rules_audio_switch
import io.whowrites.shared.resources.rules_audio_title
import io.whowrites.shared.resources.rules_contact_in_groups
import io.whowrites.shared.resources.rules_default_dm
import io.whowrites.shared.resources.rules_default_group
import io.whowrites.shared.resources.rules_defaults_desc
import io.whowrites.shared.resources.rules_defaults_title
import io.whowrites.shared.resources.rules_delete_cd
import io.whowrites.shared.resources.rules_list_desc
import io.whowrites.shared.resources.rules_list_empty
import io.whowrites.shared.resources.rules_list_title
import io.whowrites.shared.resources.rules_pause_1h
import io.whowrites.shared.resources.rules_pause_30m
import io.whowrites.shared.resources.rules_pause_8h
import io.whowrites.shared.resources.rules_pause_active
import io.whowrites.shared.resources.rules_pause_desc
import io.whowrites.shared.resources.rules_pause_title
import io.whowrites.shared.resources.rules_pause_tomorrow
import io.whowrites.shared.resources.rules_quiet_desc
import io.whowrites.shared.resources.rules_quiet_enable
import io.whowrites.shared.resources.rules_quiet_end
import io.whowrites.shared.resources.rules_quiet_pick_time
import io.whowrites.shared.resources.rules_quiet_start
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
import io.whowrites.shared.resources.rules_timing_title
import io.whowrites.shared.resources.rules_title
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.ModePill
import io.whowrites.ui.components.SegmentedSelector
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.SliderRow
import io.whowrites.ui.components.SwitchRow
import io.whowrites.ui.components.WwFilterChip
import io.whowrites.ui.components.WwPrimaryButton
import io.whowrites.ui.components.WwSecondaryButton
import io.whowrites.ui.components.ruleModeLabel
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentBlue
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.displayName
import io.whowrites.util.formatDecimalSeconds
import io.whowrites.util.formatRemainingPause
import io.whowrites.util.stripJidDomain
import io.whowrites.viewmodel.RulesUiState
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesScreen(
    uiState: RulesUiState,
    screenPadding: Dp,
    isEnglish: Boolean,
    onSetDefaultDmMode: (String) -> Unit,
    onSetDefaultGroupMode: (String) -> Unit,
    onSetContactRulesApplyInGroups: (Boolean) -> Unit,
    onUpdateQuietHours: (QuietHours) -> Unit,
    onPauseFor: (Long) -> Unit,
    onPauseUntilTomorrow: () -> Unit,
    onResumePause: () -> Unit,
    onSetRateLimit: (Int) -> Unit,
    onSetNotifyAudio: (Boolean) -> Unit,
    onUpdateTiming: (Timing) -> Unit,
    onResetTimingDefaults: () -> Unit,
    onDeleteRule: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = uiState.settings
    val allModes = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)
    val modeLabels = allModes.associateWith { ruleModeLabel(it) }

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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .padding(horizontal = screenPadding),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
        contentPadding = PaddingValues(top = Dimens.Space16, bottom = Dimens.Space24),
    ) {
        item(key = "title") {
            Text(
                text = stringResource(Res.string.rules_title),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        }

        if (uiState.error != null) {
            item(key = "error") {
                CoreErrorCard(message = uiState.error, onRetry = onRetry)
            }
        }

        // 1. Default modes
        item(key = "defaults") {
            SettingsCard(
                title = stringResource(Res.string.rules_defaults_title),
                description = stringResource(Res.string.rules_defaults_desc),
            ) {
                Text(
                    text = stringResource(Res.string.rules_default_dm),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Spacer(modifier = Modifier.height(Dimens.Space6))
                SegmentedSelector(
                    options = allModes,
                    selected = settings.defaultDmMode,
                    labelOf = { modeLabels[it] ?: it },
                    onSelect = onSetDefaultDmMode,
                )
                Spacer(modifier = Modifier.height(Dimens.Space12))
                Text(
                    text = stringResource(Res.string.rules_default_group),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Spacer(modifier = Modifier.height(Dimens.Space6))
                SegmentedSelector(
                    options = allModes,
                    selected = settings.defaultGroupMode,
                    labelOf = { modeLabels[it] ?: it },
                    onSelect = onSetDefaultGroupMode,
                )
                Spacer(modifier = Modifier.height(Dimens.Space8))
                SwitchRow(
                    title = stringResource(Res.string.rules_contact_in_groups),
                    checked = settings.contactRulesApplyInGroups,
                    onCheckedChange = onSetContactRulesApplyInGroups,
                )
            }
        }

        // 2. Quiet hours
        item(key = "quiet_hours") {
            val qh = settings.quietHours
            SettingsCard(
                title = stringResource(Res.string.rules_quiet_title),
                description = stringResource(Res.string.rules_quiet_desc),
            ) {
                SwitchRow(
                    title = stringResource(Res.string.rules_quiet_enable),
                    checked = qh.enabled,
                    onCheckedChange = { onUpdateQuietHours(qh.copy(enabled = it)) },
                )
                Spacer(modifier = Modifier.height(Dimens.Space8))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
                ) {
                    WwSecondaryButton(
                        text = "${stringResource(Res.string.rules_quiet_start)}: ${qh.start}",
                        onClick = { pickStartTime = true },
                        icon = Icons.Rounded.Schedule,
                        modifier = Modifier.weight(1f),
                    )
                    WwSecondaryButton(
                        text = "${stringResource(Res.string.rules_quiet_end)}: ${qh.end}",
                        onClick = { pickEndTime = true },
                        icon = Icons.Rounded.Schedule,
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
                    color = AccentAmber,
                )
            }
        }

        // 3. Pause
        item(key = "pause") {
            SettingsCard(
                title = stringResource(Res.string.rules_pause_title),
                description = stringResource(Res.string.rules_pause_desc),
            ) {
                if (uiState.isPaused) {
                    val remaining = formatRemainingPause(uiState.remainingPauseMs, isEnglish = isEnglish)
                    Text(
                        text = stringResource(Res.string.rules_pause_active, remaining),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AccentAmber,
                    )
                    Spacer(modifier = Modifier.height(Dimens.Space10))
                    WwPrimaryButton(
                        text = stringResource(Res.string.action_continue),
                        onClick = onResumePause,
                        icon = Icons.Rounded.PlayArrow,
                        containerColor = AccentGreen,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                        verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    ) {
                        WwSecondaryButton(
                            text = stringResource(Res.string.rules_pause_30m),
                            onClick = { onPauseFor(30L * 60_000L) },
                        )
                        WwSecondaryButton(
                            text = stringResource(Res.string.rules_pause_1h),
                            onClick = { onPauseFor(60L * 60_000L) },
                        )
                        WwSecondaryButton(
                            text = stringResource(Res.string.rules_pause_8h),
                            onClick = { onPauseFor(8L * 60L * 60_000L) },
                        )
                        WwSecondaryButton(
                            text = stringResource(Res.string.rules_pause_tomorrow),
                            onClick = onPauseUntilTomorrow,
                        )
                    }
                }
            }
        }

        // 4. Rate limit
        item(key = "rate_limit") {
            val shownLimit = rateDraft.roundToInt().coerceIn(1, 20)
            SettingsCard(
                title = stringResource(Res.string.rules_rate_title),
                description = stringResource(Res.string.rules_rate_desc),
            ) {
                SliderRow(
                    title = stringResource(Res.string.rules_rate_label, shownLimit),
                    value = rateDraft,
                    valueRange = 1f..20f,
                    steps = 18,
                    valueLabel = shownLimit.toString(),
                    onValueChange = { rateDraft = it },
                    onValueChangeFinished = {
                        onSetRateLimit(rateDraft.roundToInt().coerceIn(1, 20))
                    },
                )
            }
        }

        // 5. Voice recording notifications
        item(key = "audio") {
            SettingsCard(
                title = stringResource(Res.string.rules_audio_title),
                description = stringResource(Res.string.rules_audio_desc),
            ) {
                SwitchRow(
                    title = stringResource(Res.string.rules_audio_switch),
                    checked = settings.notifyAudio,
                    onCheckedChange = onSetNotifyAudio,
                )
            }
        }

        // 6. Detection sensitivity (collapsible)
        item(key = "timing") {
            SettingsCard(
                title = stringResource(Res.string.rules_timing_title),
                description = stringResource(Res.string.rules_timing_desc),
                headerTrailing = {
                    IconButton(onClick = { timingExpanded = !timingExpanded }) {
                        Icon(
                            imageVector = if (timingExpanded) {
                                Icons.Rounded.ExpandLess
                            } else {
                                Icons.Rounded.ExpandMore
                            },
                            contentDescription = stringResource(Res.string.rules_timing_title),
                            tint = TextMuted,
                        )
                    }
                },
            ) {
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
                                onUpdateTiming(
                                    settings.timing.copy(expireAfterMs = expireDraftSec.roundToLong() * 1000L),
                                )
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
                                onUpdateTiming(
                                    settings.timing.copy(sendGraceMs = graceDraftSec.roundToLong() * 1000L),
                                )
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
                                formatDecimalSeconds(minGhostMs),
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
                                onUpdateTiming(
                                    settings.timing.copy(lateMessageWindowMs = lateDraftSec.roundToLong() * 1000L),
                                )
                            },
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onResetTimingDefaults) {
                                Text(
                                    text = stringResource(Res.string.rules_timing_reset),
                                    color = AccentCyan,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Custom rule list
        item(key = "rule_list") {
            SettingsCard(
                title = stringResource(Res.string.rules_list_title),
                description = stringResource(Res.string.rules_list_desc),
            ) {
                if (uiState.rules.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.rules_list_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                } else {
                    Column {
                        uiState.rules.forEachIndexed { idx, rule ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = StrokeSubtle,
                                    modifier = Modifier.padding(vertical = Dimens.Space6),
                                )
                            }
                            RuleListRow(
                                rule = rule,
                                contactsById = uiState.contactsById,
                                onDelete = { rule.id?.let(onDeleteRule) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (pickStartTime) {
        TimePickerDialog(
            initialTime = settings.quietHours.start,
            onConfirm = { formatted ->
                onUpdateQuietHours(settings.quietHours.copy(start = formatted))
                pickStartTime = false
            },
            onDismiss = { pickStartTime = false },
        )
    }

    if (pickEndTime) {
        TimePickerDialog(
            initialTime = settings.quietHours.end,
            onConfirm = { formatted ->
                onUpdateQuietHours(settings.quietHours.copy(end = formatted))
                pickEndTime = false
            },
            onDismiss = { pickEndTime = false },
        )
    }
}

@Composable
private fun RuleListRow(
    rule: Rule,
    contactsById: Map<String, Contact>,
    onDelete: () -> Unit,
) {
    val label = formatRuleTarget(rule, contactsById)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = false) {}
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
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (rule.vip) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = stringResource(Res.string.contact_vip_cd),
                    tint = AccentAmber,
                    modifier = Modifier.size(Dimens.IconVip),
                )
            }
        }
        ModePill(mode = rule.mode)
        if (rule.id != null) {
            IconButton(onClick = onDelete) {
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

private fun formatRuleTarget(rule: Rule, contactsById: Map<String, Contact>): String {
    val groupName = rule.groupId.takeIf { it.isNotEmpty() }?.let { gid ->
        contactsById[gid]?.displayName() ?: stripJidDomain(gid)
    }
    val contactName = rule.contactId.takeIf { it.isNotEmpty() }?.let { cid ->
        contactsById[cid]?.displayName() ?: stripJidDomain(cid)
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
        containerColor = BgSurface,
        title = {
            Text(
                text = stringResource(Res.string.rules_quiet_pick_time),
                color = TextPrimary,
            )
        },
        text = {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = BgSurfaceAlt,
                    selectorColor = AccentCyan,
                    containerColor = BgSurface,
                    timeSelectorSelectedContainerColor = AccentCyan.copy(alpha = 0.22f),
                    timeSelectorUnselectedContainerColor = BgSurfaceAlt,
                    timeSelectorSelectedContentColor = AccentCyan,
                    timeSelectorUnselectedContentColor = TextPrimary,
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
