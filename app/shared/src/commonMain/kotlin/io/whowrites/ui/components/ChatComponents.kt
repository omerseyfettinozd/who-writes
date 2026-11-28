package io.whowrites.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import io.whowrites.shared.resources.chat_badge_sessions
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.whowrites.model.ChatSummary
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.model.SessionState
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_back
import io.whowrites.shared.resources.action_continue
import io.whowrites.shared.resources.chat_badge_ghost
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
import io.whowrites.shared.resources.detail_copy_name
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
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.CayMedia
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.DividerLine
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.HealthyGreen
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.KurabiyeContainer
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.OnPrimaryContainerBrown
import io.whowrites.ui.theme.SecondaryText
import io.whowrites.ui.theme.SectionHeaderColor
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.TarcinContainer
import io.whowrites.ui.theme.TarcinDark
import io.whowrites.ui.theme.TarcinText
import io.whowrites.ui.theme.WwColors
import io.whowrites.util.formatChatTime
import io.whowrites.util.formatDuration
import io.whowrites.util.formatRemainingPause
import io.whowrites.util.normalizeDisplayText
import io.whowrites.util.senderDisplayName
import io.whowrites.util.uppercaseLocalized
import io.whowrites.viewmodel.ResolvedRuleMode
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private val ALL_MODES = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)

private fun stateTextColor(state: String?): Color = when (state) {
    SessionState.ABANDONED -> TarcinText
    SessionState.SENT -> WwColors.SentFg
    SessionState.COMPOSING, SessionState.PAUSED -> KahvePrimary
    else -> MutedText
}

/**
 * Shared quick-rule menu body used by both Chats (`ChatCard`) and Feed (`FeedDailyRowItem`).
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
            color = MutedText,
            modifier = Modifier.padding(horizontal = Dimens.Space12, vertical = Dimens.Space4),
        )
    }
    ALL_MODES.forEach { m ->
        val current = resolved.selectedMode == m
        DropdownMenuItem(
            text = {
                Text(
                    text = ruleModeShortLabel(m),
                    color = if (current) KahvePrimary else EspressoText,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (current) Icons.Rounded.Check else Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = if (current) KahvePrimary else MutedText,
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
            text = { Text(text = stringResource(Res.string.mode_reset_default), color = MutedText) },
            onClick = {
                onDismiss()
                onClearMode()
            },
        )
    }
    if (!isGroupChat && onToggleVip != null) {
        HorizontalDivider(color = DividerLine)
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(
                        if (resolved.vip) Res.string.chat_menu_vip_off else Res.string.chat_menu_vip_on,
                    ),
                    color = TarcinText,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (resolved.vip) Icons.Rounded.StarBorder else Icons.Rounded.Star,
                    contentDescription = null,
                    tint = TarcinText,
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
 * Sütlü Kahve conversation row (`Sohbetler.dc.html` + §K3): avatar 48dp, title + group/VIP tags,
 * last activity line, and right-aligned badges ("2 yazıp sildi" Tarcin, audio count Cay, total
 * session count Kurabiye pill, and optional ModePill). Long-press / right-click opens quick mode menu.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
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
    var menuAnchorOffset by remember { mutableStateOf<Offset?>(null) }
    var rowWidthPx by remember { mutableStateOf(0) }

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
        val sender = normalizeDisplayText(chat.lastSenderTitle.orEmpty())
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

    val mode = if (resolved.hasOwnRule) resolved.selectedMode else chat.mode?.takeIf { it.isNotBlank() }
    val isVip = if (resolved.hasOwnRule) resolved.vip else chat.vip

    val displayTitle = normalizeDisplayText(chat.title)
    val subtitleText = normalizeDisplayText(lastLine ?: chat.subtitle)
    val hasBadges = chat.audio > 0 || chat.ghost > 0 || chat.total > 0 || mode != null

    val rowBg = when {
        selected -> LatteSurfaceVariant.copy(alpha = 0.7f)
        isHovered -> LatteSurfaceVariant.copy(alpha = 0.45f)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { rowWidthPx = it.width },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinListRowHeight)
                .background(rowBg)
                .hoverable(interactionSource)
                .contextMenuPointerTrigger(
                    onPressPosition = { menuAnchorOffset = it },
                    onSecondaryClick = { menuExpanded = true },
                )
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
                )
                .padding(
                    start = Dimens.RowHorizontalPadding,
                    end = 14.dp,
                    top = Dimens.RowVerticalPadding,
                    bottom = Dimens.RowVerticalPadding,
                ),
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
            verticalAlignment = Alignment.Top,
        ) {
            Avatar(name = displayTitle, size = Dimens.AvatarChats, isGroup = chat.isGroup)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = EspressoText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isVip) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = stringResource(Res.string.contact_vip_cd),
                                tint = TarcinText,
                                modifier = Modifier.size(Dimens.IconVip),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.widthIn(min = 44.dp),
                        contentAlignment = Alignment.TopEnd,
                    ) {
                        if (lastAt != null && lastAt > 0L) {
                            Text(
                                text = formatChatTime(lastAt, nowMs, isEnglish = isEnglish),
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedText,
                                maxLines = 1,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }

                if (subtitleText.isNotBlank()) {
                    SubtitleWithSavedMarker(
                        subtitle = subtitleText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (lastLine != null) stateTextColor(chat.lastState) else MutedText,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2,
                    )
                }

                if (hasBadges) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                        verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
                    ) {
                        if (chat.audio > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.align(Alignment.CenterVertically),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = CayMedia,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = chat.audio.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CayMedia,
                                )
                            }
                        }

                        if (chat.ghost > 0) {
                            Surface(
                                color = TarcinContainer,
                                shape = Shapes.Badge,
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                            ) {
                                Text(
                                    text = stringResource(Res.string.chat_badge_ghost, chat.ghost),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = TarcinDark,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }

                        if (chat.total > 0) {
                            Surface(
                                color = KurabiyeContainer,
                                shape = CircleShape,
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                            ) {
                                val sessionsText = pluralStringResource(
                                    Res.plurals.chat_badge_sessions,
                                    chat.total,
                                    chat.total,
                                )
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 24.dp)
                                        .height(22.dp)
                                        .padding(horizontal = 8.dp)
                                        .semantics { contentDescription = sessionsText },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = sessionsText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = OnPrimaryContainerBrown,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        if (mode != null) {
                            ModePill(mode = mode, short = true)
                        }
                    }
                }
            }
        }

        AnchoredDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            anchorOffset = menuAnchorOffset,
            containerWidthPx = rowWidthPx,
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

/** Label the core appends to subtitles of contacts that are not in the address book. */
const val NOT_SAVED_LABEL = "Rehberde kayıtlı değil"

/** Splits the core subtitle into the plain text and whether it carried the not-in-contacts marker. */
fun splitNotSavedLabel(subtitle: String): Pair<String, Boolean> {
    if (!subtitle.contains(NOT_SAVED_LABEL)) return subtitle to false
    val cleaned = subtitle
        .replace(" · $NOT_SAVED_LABEL", "")
        .replace(NOT_SAVED_LABEL, "")
        .trim()
        .trimEnd('·')
        .trim()
    return cleaned to true
}

/** The single small pill used everywhere for "not in contacts". */
@Composable
fun NotInContactsPill(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = LatteSurfaceVariant,
        shape = Shapes.Pill,
        border = BorderStroke(Dimens.BorderWidth, CardOutline),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
        ) {
            Icon(
                imageVector = Icons.Rounded.PersonOff,
                contentDescription = null,
                tint = MutedText,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = stringResource(Res.string.detail_unsaved_cd),
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
                maxLines = 1,
            )
        }
    }
}

/** Subtitle text followed by the not-in-contacts pill when the core marked it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitleWithSavedMarker(
    subtitle: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val (text, unsaved) = splitNotSavedLabel(subtitle)
    if (!unsaved) {
        if (text.isNotBlank()) {
            Text(text = text, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
        }
        return
    }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (text.isNotBlank()) {
            Text(text = text, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
        NotInContactsPill()
    }
}

/** 20sp title that wraps up to three lines and drops to 18sp before it ever truncates. */
@Composable
fun AutoShrinkTitle(text: String, modifier: Modifier = Modifier) {
    val base = MaterialTheme.typography.titleLarge
    var small by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        style = if (small) base.copy(fontSize = 18.sp, lineHeight = 24.sp) else base,
        color = EspressoText,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
        onTextLayout = { if (it.hasVisualOverflow && !small) small = true },
    )
}

/**
 * Sütlü Kahve detail top bar (`SohbetDetay.dc.html`): 68dp Krema bar, bottom #EADCC8 border,
 * back button (>=44dp), avatar 40dp, Fraunces 18sp title + subtitle, copy & WhatsApp actions.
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
            delay(1_500L)
            copied = false
        }
    }
    val displayTitle = normalizeDisplayText(title)
    val displaySubtitle = normalizeDisplayText(subtitle)

    Column(modifier = modifier.fillMaxWidth().background(KremaSurface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.DetailTopBarHeight)
                .padding(
                    start = if (showBack) Dimens.Space8 else Dimens.Space16,
                    end = Dimens.Space8,
                    top = Dimens.Space8,
                    bottom = Dimens.Space8,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(Dimens.MinTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(Res.string.action_back),
                        tint = EspressoText,
                    )
                }
            }
            Avatar(name = displayTitle, size = Dimens.AvatarSmall, isGroup = isGroup)
            Spacer(modifier = Modifier.width(Dimens.Space10))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                AutoShrinkTitle(text = displayTitle)
                if (showUnsavedIcon) {
                    NotInContactsPill()
                }
                if (displaySubtitle.isNotBlank()) {
                    Text(
                        text = displaySubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onCopyNumber != null) {
                IconButton(
                    onClick = {
                        onCopyNumber()
                        copied = true
                    },
                    modifier = Modifier.size(Dimens.MinTouchTarget),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(
                            when {
                                copied -> Res.string.detail_copied
                                isGroup -> Res.string.detail_copy_name
                                else -> Res.string.detail_copy_number
                            },
                        ),
                        tint = if (copied) HealthyGreen else SecondaryText,
                    )
                }
            }
            if (onOpenWhatsApp != null) {
                IconButton(
                    onClick = onOpenWhatsApp,
                    modifier = Modifier.size(Dimens.MinTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Chat,
                        contentDescription = stringResource(
                            if (isGroup) Res.string.privacy_open_whatsapp else Res.string.detail_open_whatsapp,
                        ),
                        tint = CayMedia,
                    )
                }
            }
        }
        HorizontalDivider(color = CardOutline, thickness = Dimens.BorderWidth)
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
    WwCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = Dimens.CardPadding,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = EspressoText,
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
        Spacer(modifier = Modifier.height(Dimens.Space8))
        if (!hasRule) {
            Text(
                text = defaultNote,
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )
            Spacer(modifier = Modifier.height(Dimens.Space8))
        }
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
            color = MutedText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (footer != null) {
            footer()
        }
    }
}

/** Placeholder-sized empty note for use inside lists. */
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
                tint = KahvePrimary,
                modifier = Modifier.size(Dimens.IconEmpty),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = EspressoText,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Group "now typing" strip: person chips with Kahve typing dots inside a pulsing Kahve border.
 */
@Composable
fun LiveTypingStrip(
    sessions: List<Session>,
    isEnglish: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val borderAlpha = rememberLiveBorderAlpha()
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = KremaSurface,
        shape = Shapes.Card,
        border = BorderStroke(Dimens.BorderWidth, KahvePrimary.copy(alpha = borderAlpha)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(Dimens.Space14),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            Text(
                text = stringResource(Res.string.group_typing_now).uppercaseLocalized(isEnglish),
                style = MaterialTheme.typography.labelMedium,
                color = KahvePrimary,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                sessions.forEach { s ->
                    val name = s.senderDisplayName()
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(LatteSurfaceVariant)
                            .padding(
                                start = Dimens.Space4,
                                end = Dimens.Space10,
                                top = Dimens.Space4,
                                bottom = Dimens.Space4,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                    ) {
                        Avatar(name = name, size = 24.dp)
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = EspressoText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 140.dp),
                        )
                        TypingDots(color = KahvePrimary, dotSize = Dimens.Space4)
                    }
                }
            }
        }
    }
}

/**
 * 7 (Mon..Sun) x 24 (hour) heatmap per DESIGN v2.2 §K2.
 * Empty cells use #EFE4D4; active cells use #6F4326 alpha 0.15..1.0.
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
                                color = MutedText,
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
                                LatteSurfaceVariant
                            } else {
                                WwColors.ChartBar.copy(alpha = 0.15f + 0.85f * (v.toFloat() / maxValue.toFloat()))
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
                            color = MutedText,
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
            .navigationBarsPadding()
            .padding(horizontal = Dimens.Space20, vertical = Dimens.Space8)
            .padding(bottom = Dimens.Space16),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space10),
    ) {
        Text(
            text = stringResource(Res.string.feed_pause_sheet_title),
            style = MaterialTheme.typography.headlineSmall,
            color = EspressoText,
        )
        if (isPaused) {
            Text(
                text = stringResource(
                    Res.string.rules_pause_active,
                    formatRemainingPause(remainingPauseMs, isEnglish = isEnglish),
                ),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = KahvePrimary,
            )
        } else {
            Text(
                text = stringResource(Res.string.feed_pause_sheet_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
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
                containerColor = HealthyGreen,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(Dimens.Space16))
    }
}
