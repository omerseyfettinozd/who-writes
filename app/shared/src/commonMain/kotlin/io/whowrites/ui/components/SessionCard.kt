package io.whowrites.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.whowrites.model.Session
import io.whowrites.model.SessionMedia
import io.whowrites.model.SessionReason
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_close
import io.whowrites.shared.resources.action_delete
import io.whowrites.shared.resources.feed_detail_contact_history
import io.whowrites.shared.resources.feed_detail_contact_rule
import io.whowrites.shared.resources.feed_detail_delete
import io.whowrites.shared.resources.feed_detail_delete_message
import io.whowrites.shared.resources.feed_detail_delete_title
import io.whowrites.shared.resources.feed_detail_duration
import io.whowrites.shared.resources.feed_detail_ended
import io.whowrites.shared.resources.feed_detail_ongoing
import io.whowrites.shared.resources.feed_detail_reason
import io.whowrites.shared.resources.feed_detail_signals
import io.whowrites.shared.resources.feed_detail_started
import io.whowrites.shared.resources.feed_detail_state
import io.whowrites.shared.resources.feed_detail_title
import io.whowrites.shared.resources.feed_recorded_duration
import io.whowrites.shared.resources.feed_typed_duration
import io.whowrites.shared.resources.reason_disconnect
import io.whowrites.shared.resources.reason_late_message
import io.whowrites.shared.resources.reason_none
import io.whowrites.shared.resources.reason_paused
import io.whowrites.shared.resources.reason_timeout
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.chatDisplayName
import io.whowrites.util.formatClockTime
import io.whowrites.util.formatClockTimeWithSeconds
import io.whowrites.util.formatDuration
import io.whowrites.util.liveDurationMs
import io.whowrites.util.senderDisplayName
import io.whowrites.viewmodel.ResolvedRuleMode
import org.jetbrains.compose.resources.stringResource

/**
 * Reusable pulsing border alpha for live typing cards (AccentCyan 0.35..0.7, 1200ms).
 */
@Composable
fun rememberLiveBorderAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "liveBorder")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.70f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "liveBorderAlpha",
    )
    return alpha
}

/**
 * Compact horizontal live-strip card shown at the top of Feed when someone is typing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiveSessionChip(
    session: Session,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderAlpha = rememberLiveBorderAlpha()
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val name = session.senderDisplayName()

    Surface(
        modifier = modifier
            .widthIn(min = 148.dp, max = 220.dp)
            .clip(Shapes.Card)
            .hoverable(interactionSource)
            .combinedClickable(onClick = onClick),
        color = if (isHovered) BgSurfaceAlt else BgSurface,
        shape = Shapes.Card,
        border = BorderStroke(Dimens.BorderWidth, AccentCyan.copy(alpha = borderAlpha)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.Space12, vertical = Dimens.Space10),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
        ) {
            Avatar(name = name, size = 34.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TypingDots(color = AccentCyan, dotSize = Dimens.TypingDotSize)
            }
        }
    }
}

/**
 * Session card per DESIGN §3.1, supporting live ticking duration, pulsing cyan border,
 * desktop hover, long-press and right-click quick rule + confirmed delete menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SessionCard(
    session: Session,
    nowMs: Long,
    onClick: () -> Unit,
    resolvedRule: ResolvedRuleMode? = null,
    onSetMode: ((String) -> Unit)? = null,
    onClearRule: (() -> Unit)? = null,
    onToggleVip: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    selected: Boolean = false,
    isEnglish: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isLive = session.isOpen
    val liveAlpha = if (isLive) rememberLiveBorderAlpha() else 1f
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val borderColor = when {
        isLive -> AccentCyan.copy(alpha = liveAlpha)
        selected -> AccentCyan.copy(alpha = 0.65f)
        else -> StrokeSubtle
    }
    val containerColor = when {
        selected -> BgSurfaceAlt
        isHovered -> BgSurfaceAlt
        else -> BgSurface
    }

    val senderName = session.senderDisplayName()
    val durationText = formatDuration(session.liveDurationMs(nowMs), isEnglish = isEnglish)
    val durationLabel = if (session.media == SessionMedia.AUDIO) {
        stringResource(Res.string.feed_recorded_duration, durationText)
    } else {
        stringResource(Res.string.feed_typed_duration, durationText)
    }

    val hasRuleMenu = resolvedRule != null && onSetMode != null && onClearRule != null
    val hasMenu = hasRuleMenu || onDelete != null

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Shapes.Card)
                .hoverable(interactionSource)
                .pointerInput(hasMenu) {
                    if (!hasMenu) return@pointerInput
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
                    onLongClick = if (hasMenu) {
                        { menuExpanded = true }
                    } else {
                        null
                    },
                ),
            color = containerColor,
            shape = Shapes.Card,
            border = BorderStroke(Dimens.BorderWidth, borderColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Dimens.CardPadding),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
                verticalAlignment = Alignment.Top,
            ) {
                Avatar(name = senderName, size = Dimens.AvatarSmall)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space6),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = senderName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isLive) {
                            TypingDots(color = AccentCyan)
                        } else {
                            Text(
                                text = formatClockTime(session.startedAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }

                    if (session.isGroup) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = null,
                                tint = AccentAmber,
                                modifier = Modifier.size(Dimens.IconVip),
                            )
                            Text(
                                text = session.chatDisplayName(),
                                style = MaterialTheme.typography.bodySmall,
                                color = AccentAmber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    ) {
                        SessionStateBadge(
                            state = session.state,
                            media = session.media,
                            showLiveDots = false,
                        )
                        Text(
                            text = durationLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (hasMenu) {
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = BgSurface,
            ) {
                if (resolvedRule != null && onSetMode != null && onClearRule != null) {
                    RuleQuickMenuItems(
                        resolved = resolvedRule,
                        isGroupChat = session.isGroup,
                        onDismiss = { menuExpanded = false },
                        onSetMode = onSetMode,
                        onClearMode = onClearRule,
                        onToggleVip = if (!session.isGroup) onToggleVip else null,
                    )
                }
                if (onDelete != null) {
                    if (hasRuleMenu) {
                        HorizontalDivider(color = StrokeSubtle)
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(Res.string.feed_detail_delete),
                                color = AccentRed,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = AccentRed,
                                modifier = Modifier.size(Dimens.IconInline),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            confirmDelete = true
                        },
                    )
                }
            }
        }
    }

    if (confirmDelete && onDelete != null) {
        ConfirmActionDialog(
            title = stringResource(Res.string.feed_detail_delete_title),
            message = stringResource(Res.string.feed_detail_delete_message),
            confirmText = stringResource(Res.string.action_delete),
            confirmColor = AccentRed,
            onConfirm = onDelete,
            onDismiss = { confirmDelete = false },
        )
    }
}

/**
 * Compact history card used on contact and group detail screens: status badge + duration on
 * the left, clock time on the right. [showSender] adds the sender title on top (group history).
 * Tapping opens session details ([onClick]); long-press / right-click opens confirmed delete when
 * [onDelete] is provided.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SessionHistoryCard(
    session: Session,
    nowMs: Long,
    showSender: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isEnglish: Boolean = false,
) {
    val isLive = session.isOpen
    val liveAlpha = if (isLive) rememberLiveBorderAlpha() else 1f
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val durationText = formatDuration(session.liveDurationMs(nowMs), isEnglish = isEnglish)
    val durationLabel = if (session.media == SessionMedia.AUDIO) {
        stringResource(Res.string.feed_recorded_duration, durationText)
    } else {
        stringResource(Res.string.feed_typed_duration, durationText)
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Shapes.Card)
                .hoverable(interactionSource)
                .pointerInput(onDelete != null) {
                    if (onDelete == null) return@pointerInput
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
                    onLongClick = if (onDelete != null) {
                        { menuExpanded = true }
                    } else {
                        null
                    },
                ),
            color = if (isHovered) BgSurfaceAlt else BgSurface,
            shape = Shapes.Card,
            border = BorderStroke(
                Dimens.BorderWidth,
                if (isLive) AccentCyan.copy(alpha = liveAlpha) else StrokeSubtle,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Dimens.Space12, vertical = Dimens.Space10),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space6),
            ) {
                if (showSender) {
                    Text(
                        text = session.senderDisplayName(),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                ) {
                    SessionStateBadge(state = session.state, media = session.media, showLiveDots = false)
                    Text(
                        text = durationLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    if (isLive) {
                        TypingDots(color = AccentCyan)
                    } else {
                        Text(
                            text = formatClockTime(session.startedAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
            }
        }
        if (onDelete != null) {
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = BgSurface,
            ) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(Res.string.feed_detail_delete), color = AccentRed) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = AccentRed,
                            modifier = Modifier.size(Dimens.IconInline),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        confirmDelete = true
                    },
                )
            }
        }
    }

    if (confirmDelete && onDelete != null) {
        ConfirmActionDialog(
            title = stringResource(Res.string.feed_detail_delete_title),
            message = stringResource(Res.string.feed_detail_delete_message),
            confirmText = stringResource(Res.string.action_delete),
            confirmColor = AccentRed,
            onConfirm = onDelete,
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
fun sessionReasonLabel(reason: String): String = when (reason) {
    SessionReason.PAUSED -> stringResource(Res.string.reason_paused)
    SessionReason.TIMEOUT -> stringResource(Res.string.reason_timeout)
    SessionReason.DISCONNECT -> stringResource(Res.string.reason_disconnect)
    SessionReason.LATE_MESSAGE -> stringResource(Res.string.reason_late_message)
    else -> stringResource(Res.string.reason_none)
}

/**
 * Shared bottom-sheet wrapper around [SessionDetailContent] used by Feed, Contact Detail,
 * and Group Pulse.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailBottomSheet(
    session: Session,
    nowMs: Long,
    isEnglish: Boolean,
    onDismiss: () -> Unit,
    onOpenContactHistory: ((String) -> Unit)?,
    onOpenRulePicker: () -> Unit,
    onDeleteSession: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BgSurface,
    ) {
        SessionDetailContent(
            session = session,
            nowMs = nowMs,
            onOpenContactHistory = onOpenContactHistory?.let { open ->
                { contactId ->
                    onDismiss()
                    open(contactId)
                }
            },
            onOpenRulePicker = onOpenRulePicker,
            onDeleteSession = { id ->
                onDeleteSession(id)
                onDismiss()
            },
            isEnglish = isEnglish,
            modifier = Modifier.verticalScroll(rememberScrollState()),
        )
    }
}

/**
 * Detailed session inspector rendered inside either a mobile ModalBottomSheet or a desktop side pane.
 */
@Composable
fun SessionDetailContent(
    session: Session,
    nowMs: Long,
    onOpenContactHistory: ((String) -> Unit)?,
    onOpenRulePicker: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onClose: (() -> Unit)? = null,
    isEnglish: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val senderName = session.senderDisplayName()
    val durationText = formatDuration(session.liveDurationMs(nowMs), isEnglish = isEnglish)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Dimens.Space20),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space16),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.feed_detail_title),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(Res.string.action_close),
                        tint = TextMuted,
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
        ) {
            Avatar(name = senderName, size = 48.dp)
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space4)) {
                Text(
                    text = senderName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                session.senderSubtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                if (session.isGroup) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = AccentAmber,
                            modifier = Modifier.size(Dimens.IconVip),
                        )
                        Text(
                            text = session.chatDisplayName(),
                            style = MaterialTheme.typography.bodySmall,
                            color = AccentAmber,
                        )
                    }
                }
            }
        }

        WwCard {
            DetailMetaRow(
                label = stringResource(Res.string.feed_detail_state),
                trailing = {
                    SessionStateBadge(state = session.state, media = session.media)
                },
            )
            HorizontalDivider(
                color = StrokeSubtle,
                modifier = Modifier.padding(vertical = Dimens.Space8),
            )
            DetailKeyValueRow(
                label = stringResource(Res.string.feed_detail_started),
                value = formatClockTimeWithSeconds(session.startedAt),
            )
            HorizontalDivider(
                color = StrokeSubtle,
                modifier = Modifier.padding(vertical = Dimens.Space8),
            )
            DetailKeyValueRow(
                label = stringResource(Res.string.feed_detail_ended),
                value = session.endedAt?.let { formatClockTimeWithSeconds(it) }
                    ?: stringResource(Res.string.feed_detail_ongoing),
            )
            HorizontalDivider(
                color = StrokeSubtle,
                modifier = Modifier.padding(vertical = Dimens.Space8),
            )
            DetailKeyValueRow(
                label = stringResource(Res.string.feed_detail_duration),
                value = durationText,
            )
            HorizontalDivider(
                color = StrokeSubtle,
                modifier = Modifier.padding(vertical = Dimens.Space8),
            )
            DetailKeyValueRow(
                label = stringResource(Res.string.feed_detail_signals),
                value = session.signals.toString(),
            )
            HorizontalDivider(
                color = StrokeSubtle,
                modifier = Modifier.padding(vertical = Dimens.Space8),
            )
            DetailKeyValueRow(
                label = stringResource(Res.string.feed_detail_reason),
                value = sessionReasonLabel(session.reason),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space8)) {
            if (onOpenContactHistory != null) {
                WwPrimaryButton(
                    text = stringResource(Res.string.feed_detail_contact_history),
                    onClick = { onOpenContactHistory(session.senderId) },
                    icon = Icons.Rounded.History,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            WwSecondaryButton(
                text = stringResource(Res.string.feed_detail_contact_rule),
                onClick = onOpenRulePicker,
                icon = Icons.Rounded.Tune,
                modifier = Modifier.fillMaxWidth(),
            )
            WwDangerButton(
                text = stringResource(Res.string.feed_detail_delete),
                onClick = { confirmDelete = true },
                icon = Icons.Rounded.Delete,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(Dimens.Space4))
    }

    if (confirmDelete) {
        ConfirmActionDialog(
            title = stringResource(Res.string.feed_detail_delete_title),
            message = stringResource(Res.string.feed_detail_delete_message),
            confirmText = stringResource(Res.string.action_delete),
            confirmColor = AccentRed,
            onConfirm = { onDeleteSession(session.id) },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun DetailKeyValueRow(label: String, value: String) {
    DetailMetaRow(
        label = label,
        trailing = {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = TextPrimary,
            )
        },
    )
}

@Composable
private fun DetailMetaRow(
    label: String,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        trailing()
    }
}
