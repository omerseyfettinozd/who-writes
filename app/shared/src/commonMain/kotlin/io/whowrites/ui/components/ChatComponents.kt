package io.whowrites.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.whowrites.model.ChatSummary
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.model.SessionState
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_back
import io.whowrites.shared.resources.action_continue
import io.whowrites.shared.resources.chat_counter_audio
import io.whowrites.shared.resources.chat_counter_ghost
import io.whowrites.shared.resources.chat_counter_sent
import io.whowrites.shared.resources.chat_last_group
import io.whowrites.shared.resources.chat_last_state
import io.whowrites.shared.resources.chat_last_state_duration
import io.whowrites.shared.resources.chat_menu_vip_off
import io.whowrites.shared.resources.chat_menu_vip_on
import io.whowrites.shared.resources.chat_verb_abandoned
import io.whowrites.shared.resources.chat_verb_composing
import io.whowrites.shared.resources.chat_verb_other
import io.whowrites.shared.resources.chat_verb_sent
import io.whowrites.shared.resources.contact_vip_cd
import io.whowrites.shared.resources.detail_copied
import io.whowrites.shared.resources.detail_copy_number
import io.whowrites.shared.resources.detail_open_whatsapp
import io.whowrites.shared.resources.detail_unsaved_cd
import io.whowrites.shared.resources.feed_pause_sheet_desc
import io.whowrites.shared.resources.feed_pause_sheet_title
import io.whowrites.shared.resources.group_typing_now
import io.whowrites.shared.resources.mode_reset_default
import io.whowrites.shared.resources.privacy_open_whatsapp
import io.whowrites.shared.resources.rules_pause_1h
import io.whowrites.shared.resources.rules_pause_30m
import io.whowrites.shared.resources.rules_pause_8h
import io.whowrites.shared.resources.rules_pause_active
import io.whowrites.shared.resources.rules_pause_tomorrow
import io.whowrites.shared.resources.state_abandoned
import io.whowrites.shared.resources.state_blip
import io.whowrites.shared.resources.state_composing
import io.whowrites.shared.resources.state_sent
import io.whowrites.shared.resources.state_unknown
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentPurple
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.formatChatTime
import io.whowrites.util.formatDuration
import io.whowrites.util.formatRemainingPause
import io.whowrites.util.senderDisplayName
import io.whowrites.viewmodel.ResolvedRuleMode
import org.jetbrains.compose.resources.stringResource

private val ALL_MODES = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)

private fun stateColor(state: String?): Color = when (state) {
    SessionState.ABANDONED -> AccentRed
    SessionState.SENT -> AccentGreen
    SessionState.COMPOSING, SessionState.PAUSED -> AccentCyan
    else -> TextMuted
}

/**
 * Shared quick-rule menu body used by both Chats (`ChatCard`) and Feed (`SessionCard`).
 */
@Composable
fun ColumnScope.RuleQuickMenuItems(
    resolved: ResolvedRuleMode,
    isGroupChat: Boolean,
    onDismiss: () -> Unit,
    onSetMode: (String) -> Unit,
    onClearMode: () -> Unit,
    onToggleVip: (() -> Unit)? = null,
) {
    if (!resolved.hasOwnRule) {
        Text(
            text = modeSourceNote(resolved.source),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = Dimens.Space12, vertical = Dimens.Space4),
        )
    }
    ALL_MODES.forEach { m ->
        val current = resolved.selectedMode == m
        DropdownMenuItem(
            text = {
                Text(
                    text = ruleModeLabel(m),
                    color = if (current) AccentCyan else TextPrimary,
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (current) Icons.Rounded.Check else Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = if (current) AccentCyan else TextMuted,
                    modifier = Modifier.size(Dimens.IconInline),
                )
            },
            onClick = {
                onDismiss()
                onSetMode(m)
            },
        )
    }
    if (resolved.hasOwnRule) {
        DropdownMenuItem(
            text = { Text(text = stringResource(Res.string.mode_reset_default), color = TextMuted) },
            onClick = {
                onDismiss()
                onClearMode()
            },
        )
    }
    if (!isGroupChat && onToggleVip != null) {
        HorizontalDivider(color = StrokeSubtle)
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(
                        if (resolved.vip) Res.string.chat_menu_vip_off else Res.string.chat_menu_vip_on,
                    ),
                    color = AccentAmber,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (resolved.vip) Icons.Rounded.StarBorder else Icons.Rounded.Star,
                    contentDescription = null,
                    tint = AccentAmber,
                    modifier = Modifier.size(Dimens.IconInline),
                )
            },
            onClick = {
                onDismiss()
                onToggleVip()
            },
        )
    }
}

/**
 * Notification-Recorder style conversation card (DESIGN v2.1 §C): avatar, title + time, last
 * activity line in the state colour, coloured non-zero counters and the rule mode pill.
 * Long-press / right-click opens a quick mode menu fed by [resolved].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatCard(
    chat: ChatSummary,
    resolved: ResolvedRuleMode,
    nowMs: Long,
    selected: Boolean,
    isEnglish: Boolean,
    onClick: () -> Unit,
    onSetMode: (String) -> Unit,
    onClearMode: () -> Unit,
    onToggleVip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val lastAt = chat.lastActivityAt
    val hasActivity = lastAt != null && lastAt > 0L

    val stateLabel = when (chat.lastState) {
        SessionState.ABANDONED -> stringResource(Res.string.state_abandoned)
        SessionState.SENT -> stringResource(Res.string.state_sent)
        SessionState.COMPOSING, SessionState.PAUSED -> stringResource(Res.string.state_composing)
        SessionState.BLIP -> stringResource(Res.string.state_blip)
        else -> stringResource(Res.string.state_unknown)
    }
    val verb = when (chat.lastState) {
        SessionState.ABANDONED -> stringResource(Res.string.chat_verb_abandoned)
        SessionState.SENT -> stringResource(Res.string.chat_verb_sent)
        SessionState.COMPOSING, SessionState.PAUSED -> stringResource(Res.string.chat_verb_composing)
        else -> stringResource(Res.string.chat_verb_other)
    }
    val typedMs = chat.lastTypedMs ?: 0L
    val durationText = formatDuration(typedMs, isEnglish = isEnglish)
    val lastLine: String? = if (!hasActivity) {
        null
    } else if (chat.isGroup) {
        val sender = chat.lastSenderTitle.orEmpty()
        if (sender.isBlank()) {
            stringResource(Res.string.chat_last_state, stateLabel)
        } else {
            stringResource(Res.string.chat_last_group, sender, verb)
        }
    } else if (typedMs > 0L) {
        stringResource(Res.string.chat_last_state_duration, stateLabel, durationText)
    } else {
        stringResource(Res.string.chat_last_state, stateLabel)
    }

    val ghostText = if (chat.ghost > 0) stringResource(Res.string.chat_counter_ghost, chat.ghost) else null
    val sentText = if (chat.sent > 0) stringResource(Res.string.chat_counter_sent, chat.sent) else null
    val audioText = if (chat.audio > 0) stringResource(Res.string.chat_counter_audio, chat.audio) else null
    val counters = buildAnnotatedString {
        var first = true
        fun part(text: String?, color: Color) {
            if (text == null) return
            if (!first) withStyle(SpanStyle(color = TextMuted)) { append(" · ") }
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(text) }
            first = false
        }
        part(ghostText, AccentRed)
        part(sentText, AccentGreen)
        part(audioText, AccentPurple)
    }
    val hasCounters = counters.text.isNotEmpty()
    val mode = if (resolved.hasOwnRule) resolved.selectedMode else chat.mode?.takeIf { it.isNotBlank() }
    val isVip = if (resolved.hasOwnRule) resolved.vip else chat.vip

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Shapes.Card)
                .hoverable(interactionSource)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                menuExpanded = true
                            }
                        }
                    }
                }
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
                ),
            color = if (selected || isHovered) BgSurfaceAlt else BgSurface,
            shape = Shapes.Card,
            border = BorderStroke(
                Dimens.BorderWidth,
                if (selected) AccentCyan.copy(alpha = 0.65f) else StrokeSubtle,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Dimens.Space12),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(name = chat.title, size = 44.dp, isGroup = chat.isGroup)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                        ) {
                            Text(
                                text = chat.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (isVip) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = stringResource(Res.string.contact_vip_cd),
                                    tint = AccentAmber,
                                    modifier = Modifier.size(Dimens.IconVip),
                                )
                            }
                        }
                        if (lastAt != null && lastAt > 0L) {
                            Text(
                                text = formatChatTime(lastAt, nowMs, isEnglish = isEnglish),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                maxLines = 1,
                            )
                        }
                    }

                    if (lastLine != null) {
                        Text(
                            text = lastLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = stateColor(chat.lastState),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                        ) {
                            Text(
                                text = chat.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (mode != null) ModePill(mode = mode, short = true)
                        }
                    }

                    if (lastLine != null && (hasCounters || mode != null)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                        ) {
                            Text(
                                text = counters,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            if (mode != null) ModePill(mode = mode, short = true)
                        }
                    }
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            containerColor = BgSurface,
        ) {
            RuleQuickMenuItems(
                resolved = resolved,
                isGroupChat = chat.isGroup,
                onDismiss = { menuExpanded = false },
                onSetMode = onSetMode,
                onClearMode = onClearMode,
                onToggleVip = if (!chat.isGroup) onToggleVip else null,
            )
        }
    }
}

/**
 * NR-style detail top bar (BgSurface, bottom border): back, avatar 40, title/subtitle and
 * optional copy-number and open-in-WhatsApp actions. Actions that have no target are hidden.
 */
@Composable
fun ChatDetailTopBar(
    title: String,
    subtitle: String,
    isGroup: Boolean,
    showUnsavedIcon: Boolean,
    showBack: Boolean,
    onBack: () -> Unit,
    onCopyNumber: (() -> Unit)?,
    onOpenWhatsApp: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1_500L)
            copied = false
        }
    }
    Column(modifier = modifier.fillMaxWidth().background(BgSurface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (showBack) Dimens.Space8 else Dimens.Space16,
                    end = Dimens.Space8,
                    top = Dimens.Space8,
                    bottom = Dimens.Space8,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(Res.string.action_back),
                        tint = TextPrimary,
                    )
                }
            }
            Avatar(name = title, size = Dimens.AvatarSmall, isGroup = isGroup)
            Spacer(modifier = Modifier.width(Dimens.Space10))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
                    ) {
                        if (showUnsavedIcon) {
                            Icon(
                                imageVector = Icons.Rounded.PersonOff,
                                contentDescription = stringResource(Res.string.detail_unsaved_cd),
                                tint = AccentAmber,
                                modifier = Modifier.size(Dimens.IconVip),
                            )
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (onCopyNumber != null) {
                IconButton(
                    onClick = {
                        onCopyNumber()
                        copied = true
                    },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(
                            if (copied) Res.string.detail_copied else Res.string.detail_copy_number,
                        ),
                        tint = if (copied) AccentGreen else AccentCyan,
                    )
                }
            }
            if (onOpenWhatsApp != null) {
                IconButton(onClick = onOpenWhatsApp) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Chat,
                        contentDescription = stringResource(
                            if (isGroup) Res.string.privacy_open_whatsapp else Res.string.detail_open_whatsapp,
                        ),
                        tint = AccentGreen,
                    )
                }
            }
        }
        HorizontalDivider(color = StrokeSubtle, thickness = Dimens.BorderWidth)
    }
}

/**
 * Notification-mode card: 4-way short-label selector, one-line description of the selected mode,
 * "default in use" note or "reset to default" button, plus optional [footer] content.
 */
@Composable
fun ModeCard(
    title: String,
    selectedMode: String,
    hasRule: Boolean,
    defaultNote: String,
    saving: Boolean,
    onSelect: (String) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val shortLabels = modeShortLabels()
    SettingsCard(
        title = title,
        modifier = modifier,
        headerTrailing = {
            TextButton(
                onClick = onReset,
                enabled = hasRule,
                modifier = Modifier.alpha(if (hasRule) 1f else 0f),
            ) {
                Text(
                    text = stringResource(Res.string.mode_reset_default),
                    color = AccentCyan,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
    ) {
        Text(
            text = defaultNote,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.alpha(if (!hasRule) 1f else 0f),
        )
        Spacer(modifier = Modifier.height(Dimens.Space6))
        SegmentedSelector(
            options = ALL_MODES,
            selected = selectedMode,
            labelOf = { shortLabels[it] ?: it },
            onSelect = onSelect,
        )
        Spacer(modifier = Modifier.height(Dimens.Space8))
        Text(
            text = ruleModeDescription(selectedMode),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (footer != null) {
            footer()
        }
    }
}

/** Placeholder-sized empty note for use inside lists (EmptyStateView fills the whole screen). */
@Composable
fun CompactEmptyNote(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    WwCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimens.Space6),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AccentCyan,
                modifier = Modifier.size(Dimens.IconEmpty),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Group "now typing" strip (DESIGN v2.1 §E): person chips with typing dots inside a pulsing
 * AccentCyan border.
 */
@Composable
fun LiveTypingStrip(
    sessions: List<Session>,
    modifier: Modifier = Modifier,
) {
    val borderAlpha = rememberLiveBorderAlpha()
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = BgSurface,
        shape = Shapes.Card,
        border = BorderStroke(Dimens.BorderWidth, AccentCyan.copy(alpha = borderAlpha)),
    ) {
        Column(
            modifier = Modifier.padding(Dimens.Space12),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            Text(
                text = stringResource(Res.string.group_typing_now).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = AccentCyan,
                letterSpacing = 0.8.sp,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                sessions.forEach { s ->
                    val name = s.senderDisplayName()
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(BgSurfaceAlt)
                            .padding(start = Dimens.Space4, end = Dimens.Space10, top = Dimens.Space4, bottom = Dimens.Space4),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                    ) {
                        Avatar(name = name, size = 24.dp)
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 140.dp),
                        )
                        TypingDots(color = AccentCyan, dotSize = Dimens.Space4)
                    }
                }
            }
        }
    }
}

/**
 * 7 (Mon..Sun) x 24 (hour) heatmap. Cells are up to 10dp squares with 2dp gaps and scale down
 * to fit narrow screens; intensity is AccentCyan alpha 0.12..1.0.
 */
@Composable
fun ActivityHeatmap(
    grid: List<List<Int>>,
    dayLabels: List<String>,
    modifier: Modifier = Modifier,
) {
    val cells = List(7) { d -> List(24) { h -> grid.getOrNull(d)?.getOrNull(h)?.coerceAtLeast(0) ?: 0 } }
    val maxValue = cells.maxOf { row -> row.maxOrNull() ?: 0 }
    val labelWidth = 30.dp
    val rowSpacing = Dimens.Space4
    val gap = 2.dp
    val minRowHeight = with(LocalDensity.current) { 14.sp.toDp() }.coerceAtLeast(16.dp)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val cell = ((maxWidth - labelWidth - rowSpacing - gap * 23) / 24).coerceIn(4.dp, 10.dp)
        val rowHeight = maxOf(cell, minRowHeight)
        val gridHeight = rowHeight * 7 + gap * 6
        val gridWidth = cell * 24 + gap * 23

        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(rowSpacing)) {
                Column(
                    modifier = Modifier.width(labelWidth),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    dayLabels.take(7).forEach { label ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = TextMuted,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Canvas(modifier = Modifier.width(gridWidth).height(gridHeight)) {
                    val cellPx = cell.toPx()
                    val rowHeightPx = rowHeight.toPx()
                    val gapPx = gap.toPx()
                    val verticalCenterOffset = (rowHeightPx - cellPx) / 2f
                    val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    for (d in 0 until 7) {
                        val cellTop = d * (rowHeightPx + gapPx) + verticalCenterOffset
                        for (h in 0 until 24) {
                            val v = cells[d][h]
                            val color = if (v <= 0 || maxValue <= 0) {
                                BgSurfaceAlt
                            } else {
                                AccentCyan.copy(alpha = 0.12f + 0.88f * (v.toFloat() / maxValue.toFloat()))
                            }
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(h * (cellPx + gapPx), cellTop),
                                size = Size(cellPx, cellPx),
                                cornerRadius = radius,
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(rowSpacing)) {
                Spacer(modifier = Modifier.width(labelWidth))
                Box(modifier = Modifier.width(gridWidth)) {
                    listOf(0, 6, 12, 18).forEach { hour ->
                        Text(
                            text = hour.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.padding(start = (cell + gap) * hour),
                        )
                    }
                }
            }
        }
    }
}

/** Finds the busiest (day, hour) cell of a heatmap; null if everything is zero. */
fun busiestCell(grid: List<List<Int>>): Pair<Int, Int>? {
    var best: Pair<Int, Int>? = null
    var bestValue = 0
    for (d in 0 until 7) {
        for (h in 0 until 24) {
            val v = grid.getOrNull(d)?.getOrNull(h) ?: 0
            if (v > bestValue) {
                bestValue = v
                best = d to h
            }
        }
    }
    return best
}

/**
 * Bottom-sheet content for pausing notifications from the Feed status pill:
 * 30 dk · 1 saat · 8 saat · Yarına kadar · Devam et (only while paused).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PauseSheetContent(
    isPaused: Boolean,
    remainingPauseMs: Long,
    isEnglish: Boolean,
    onPauseFor: (Long) -> Unit,
    onPauseUntilTomorrow: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.Space20, vertical = Dimens.Space8),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space10),
    ) {
        Text(
            text = stringResource(Res.string.feed_pause_sheet_title),
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
        )
        if (isPaused) {
            Text(
                text = stringResource(
                    Res.string.rules_pause_active,
                    formatRemainingPause(remainingPauseMs, isEnglish = isEnglish),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = AccentAmber,
            )
        } else {
            Text(
                text = stringResource(Res.string.feed_pause_sheet_desc),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        WwSecondaryButton(
            text = stringResource(Res.string.rules_pause_30m),
            onClick = { onPauseFor(30L * 60_000L) },
            modifier = Modifier.fillMaxWidth(),
        )
        WwSecondaryButton(
            text = stringResource(Res.string.rules_pause_1h),
            onClick = { onPauseFor(60L * 60_000L) },
            modifier = Modifier.fillMaxWidth(),
        )
        WwSecondaryButton(
            text = stringResource(Res.string.rules_pause_8h),
            onClick = { onPauseFor(8L * 60L * 60_000L) },
            modifier = Modifier.fillMaxWidth(),
        )
        WwSecondaryButton(
            text = stringResource(Res.string.rules_pause_tomorrow),
            onClick = onPauseUntilTomorrow,
            modifier = Modifier.fillMaxWidth(),
        )
        if (isPaused) {
            WwPrimaryButton(
                text = stringResource(Res.string.action_continue),
                onClick = onResume,
                icon = Icons.Rounded.PlayArrow,
                containerColor = AccentGreen,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(Dimens.Space16))
    }
}
