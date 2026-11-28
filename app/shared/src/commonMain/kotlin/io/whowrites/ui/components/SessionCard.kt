package io.whowrites.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.whowrites.model.RuleMode
import io.whowrites.model.Session
import io.whowrites.model.SessionMedia
import io.whowrites.model.SessionReason
import io.whowrites.model.SessionState
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_close
import io.whowrites.shared.resources.action_copied
import io.whowrites.shared.resources.action_delete
import io.whowrites.shared.resources.detail_bubble_ghost_audio_label
import io.whowrites.shared.resources.detail_bubble_ghost_label
import io.whowrites.shared.resources.detail_copy_name
import io.whowrites.shared.resources.detail_copy_number
import io.whowrites.shared.resources.feed_detail_action_rule
import io.whowrites.shared.resources.feed_detail_action_whatsapp
import io.whowrites.shared.resources.feed_detail_delete
import io.whowrites.shared.resources.feed_detail_delete_message
import io.whowrites.shared.resources.feed_detail_delete_records
import io.whowrites.shared.resources.feed_detail_delete_records_message
import io.whowrites.shared.resources.feed_detail_delete_records_title
import io.whowrites.shared.resources.feed_detail_delete_title
import io.whowrites.shared.resources.feed_detail_header_meta
import io.whowrites.shared.resources.feed_detail_mute_group
import io.whowrites.shared.resources.feed_detail_mute_person
import io.whowrites.shared.resources.feed_detail_open_all_history
import io.whowrites.shared.resources.feed_detail_unmute
import io.whowrites.shared.resources.feed_recorded_duration
import io.whowrites.shared.resources.feed_row_count_other
import io.whowrites.shared.resources.feed_row_count_other_ghost
import io.whowrites.shared.resources.feed_row_count_today
import io.whowrites.shared.resources.feed_row_count_today_ghost
import io.whowrites.shared.resources.feed_typed_duration
import io.whowrites.shared.resources.reason_disconnect
import io.whowrites.shared.resources.reason_late_message
import io.whowrites.shared.resources.reason_none
import io.whowrites.shared.resources.reason_paused
import io.whowrites.shared.resources.reason_timeout
import io.whowrites.ui.theme.BubbleWhite
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.DividerLine
import io.whowrites.ui.theme.ErrorRed
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.SecondaryButtonBg
import io.whowrites.ui.theme.SecondaryText
import io.whowrites.ui.theme.SectionHeaderColor
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.TarcinBodyText
import io.whowrites.ui.theme.TarcinBorder
import io.whowrites.ui.theme.TarcinContainer
import io.whowrites.ui.theme.TarcinDark
import io.whowrites.ui.theme.TarcinText
import io.whowrites.ui.theme.avatarPaletteForName
import io.whowrites.util.FeedDailyRow
import io.whowrites.util.dayKey
import io.whowrites.util.formatClockTime
import io.whowrites.util.formatDayPill
import io.whowrites.util.formatDuration
import io.whowrites.util.liveDurationMs
import io.whowrites.util.normalizeDisplayText
import io.whowrites.util.phoneDigitsFromJid
import io.whowrites.util.senderDisplayName
import io.whowrites.viewmodel.ResolvedRuleMode
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * Reusable pulsing border alpha for live typing cards (Kahve 0.40..0.85, 1200ms).
 */
@Composable
fun rememberLiveBorderAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "liveBorder")
    val alpha by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "liveBorderAlpha",
    )
    return alpha
}

/**
 * Compact horizontal live-strip chip shown at the top of Feed when someone is typing.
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
            .clip(Shapes.StatCard)
            .hoverable(interactionSource)
            .combinedClickable(onClick = onClick),
        color = if (isHovered) LatteSurfaceVariant else KremaSurface,
        shape = Shapes.StatCard,
        border = BorderStroke(Dimens.BorderWidth, KahvePrimary.copy(alpha = borderAlpha)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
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
                    color = EspressoText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TypingDots(color = KahvePrimary, dotSize = Dimens.TypingDotSize)
            }
        }
    }
}

/**
 * Single daily row per contact or group inside a day card (`Main.dc.html` + DESIGN v2.2 §K3).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FeedDailyRowItem(
    row: FeedDailyRow,
    isToday: Boolean,
    nowMs: Long,
    onClick: () -> Unit,
    resolvedRule: ResolvedRuleMode,
    onSetMode: (String) -> Unit,
    onClearRule: () -> Unit,
    onToggleVip: (() -> Unit)?,
    onDeleteDaySessions: () -> Unit,
    selected: Boolean = false,
    isEnglish: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }
    var menuAnchorOffset by remember { mutableStateOf<Offset?>(null) }
    var rowWidthPx by remember { mutableStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    val displayTitle = normalizeDisplayText(row.displayTitle)

    val latest = row.latestSession
    val bgColor = when {
        selected -> LatteSurfaceVariant.copy(alpha = 0.7f)
        isHovered -> LatteSurfaceVariant.copy(alpha = 0.45f)
        else -> Color.Transparent
    }

    val durationText = formatDuration(latest.liveDurationMs(nowMs), isEnglish = isEnglish)
    val latestDuration = if (latest.media == SessionMedia.AUDIO) {
        stringResource(Res.string.feed_recorded_duration, durationText)
    } else {
        stringResource(Res.string.feed_typed_duration, durationText)
    }

    val summaryLine = if (row.totalCount > 1) {
        val baseCount = if (isToday) {
            if (row.ghostCount > 0) {
                stringResource(Res.string.feed_row_count_today_ghost, row.totalCount, row.ghostCount)
            } else {
                stringResource(Res.string.feed_row_count_today, row.totalCount)
            }
        } else {
            if (row.ghostCount > 0) {
                stringResource(Res.string.feed_row_count_other_ghost, row.totalCount, row.ghostCount)
            } else {
                stringResource(Res.string.feed_row_count_other, row.totalCount)
            }
        }
        buildAnnotatedString {
            val dotIdx = baseCount.indexOf(" · ")
            if (dotIdx >= 0 && row.ghostCount > 0) {
                withStyle(SpanStyle(color = SecondaryText)) {
                    append(baseCount.substring(0, dotIdx + 3))
                }
                withStyle(SpanStyle(color = TarcinText, fontWeight = FontWeight.Bold)) {
                    append(baseCount.substring(dotIdx + 3))
                }
            } else {
                withStyle(SpanStyle(color = SecondaryText)) {
                    append(baseCount)
                }
            }
        }
    } else {
        buildAnnotatedString {
            if (row.isGroup) {
                withStyle(SpanStyle(color = MutedText, fontWeight = FontWeight.SemiBold)) {
                    append(latest.senderDisplayName())
                    append(" · ")
                }
            }
            withStyle(SpanStyle(color = SecondaryText)) {
                append(latestDuration)
            }
        }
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
                .background(bgColor)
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
                    top = Dimens.Space14,
                    bottom = Dimens.Space14,
                ),
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
            verticalAlignment = Alignment.Top,
        ) {
            Avatar(
                name = displayTitle,
                size = Dimens.AvatarRow,
                isGroup = row.isGroup,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = EspressoText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier.widthIn(min = 44.dp),
                        contentAlignment = Alignment.TopEnd,
                    ) {
                        if (row.isLive) {
                            TypingDots(color = KahvePrimary)
                        } else {
                            Text(
                                text = formatClockTime(latest.startedAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedText,
                                maxLines = 1,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                ) {
                    SessionStateBadge(
                        state = latest.state,
                        media = latest.media,
                        showLiveDots = false,
                    )
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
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
                resolved = resolvedRule,
                isGroupChat = row.isGroup,
                onDismiss = { menuExpanded = false },
                onSetMode = onSetMode,
                onClearMode = onClearRule,
                onToggleVip = if (!row.isGroup) onToggleVip else null,
            )
            HorizontalDivider(color = DividerLine)
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (row.totalCount > 1) {
                            stringResource(Res.string.feed_detail_delete_records)
                        } else {
                            stringResource(Res.string.feed_detail_delete)
                        },
                        color = ErrorRed,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = ErrorRed,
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

    if (confirmDelete) {
        ConfirmActionDialog(
            title = stringResource(
                if (row.totalCount > 1) {
                    Res.string.feed_detail_delete_records_title
                } else {
                    Res.string.feed_detail_delete_title
                },
            ),
            message = if (row.totalCount > 1) {
                stringResource(Res.string.feed_detail_delete_records_message, row.totalCount)
            } else {
                stringResource(Res.string.feed_detail_delete_message)
            },
            confirmText = stringResource(Res.string.action_delete),
            confirmColor = ErrorRed,
            onConfirm = onDeleteDaySessions,
            onDismiss = { confirmDelete = false },
        )
    }
}

/**
 * Chat-bubble session card used in Contact Detail and Group Pulse (`SohbetDetay.dc.html` + §K3).
 * Abandoned sessions use Tarcin container fill + dashed #C46A45 border; groups show sender name
 * in that sender's avatar content color.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SessionBubbleCard(
    session: Session,
    nowMs: Long,
    showSender: Boolean,
    stackedWithNext: Boolean = false,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isEnglish: Boolean = false,
) {
    val isLive = session.isOpen
    val isAbandoned = session.state == SessionState.ABANDONED
    val isAudio = session.media == SessionMedia.AUDIO || session.media == SessionMedia.MIXED
    val liveAlpha = if (isLive) rememberLiveBorderAlpha() else 1f
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }
    var menuAnchorOffset by remember { mutableStateOf<Offset?>(null) }
    var bubbleWidthPx by remember { mutableStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }

    val durationText = formatDuration(session.liveDurationMs(nowMs), isEnglish = isEnglish)
    val durationLabel = if (isAudio) {
        stringResource(Res.string.feed_recorded_duration, durationText)
    } else {
        stringResource(Res.string.feed_typed_duration, durationText)
    }
    val bubbleShape = if (stackedWithNext && !isAbandoned) Shapes.BubbleStacked else Shapes.BubbleSingle
    val senderName = session.senderDisplayName()
    val senderColor = avatarPaletteForName(senderName).content

    val containerColor = when {
        isAbandoned -> TarcinContainer
        isHovered -> LatteSurfaceVariant.copy(alpha = 0.45f)
        else -> BubbleWhite
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { bubbleWidthPx = it.width }
                .clip(bubbleShape)
                .background(containerColor)
                .drawBehind {
                    val outline = bubbleShape.createOutline(size, layoutDirection, this)
                    if (isAbandoned) {
                        drawOutline(
                            outline = outline,
                            color = TarcinBorder,
                            style = Stroke(
                                width = 1.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                            ),
                        )
                    } else {
                        val borderColor = if (isLive) {
                            KahvePrimary.copy(alpha = liveAlpha)
                        } else {
                            CardOutline
                        }
                        drawOutline(
                            outline = outline,
                            color = borderColor,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }
                .hoverable(interactionSource)
                .contextMenuPointerTrigger(
                    enabled = onDelete != null,
                    onPressPosition = { menuAnchorOffset = it },
                    onSecondaryClick = { menuExpanded = true },
                )
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = if (onDelete != null) {
                        { menuExpanded = true }
                    } else {
                        null
                    },
                )
                .padding(horizontal = Dimens.Space12, vertical = Dimens.Space8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                verticalAlignment = Alignment.Top,
            ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showSender) {
                    Text(
                        text = senderName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = senderColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (isAbandoned) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = null,
                            tint = TarcinDark,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(
                                if (isAudio) {
                                    Res.string.detail_bubble_ghost_audio_label
                                } else {
                                    Res.string.detail_bubble_ghost_label
                                },
                            ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TarcinDark,
                        )
                    }
                    Text(
                        text = durationLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TarcinBodyText,
                    )
                } else {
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
                            style = MaterialTheme.typography.bodyLarge,
                            color = EspressoText,
                        )
                        if (isLive) {
                            TypingDots(color = KahvePrimary)
                        }
                    }
                }
            }
            Box(
                modifier = Modifier.widthIn(min = 44.dp),
                contentAlignment = Alignment.TopEnd,
            ) {
                if (!isLive || isAbandoned) {
                    Text(
                        text = formatClockTime(session.startedAt),
                        fontSize = 12.sp,
                        color = if (isAbandoned) TarcinDark else MutedText,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                    )
                }
            }
            }
        }

        if (onDelete != null) {
            AnchoredDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                anchorOffset = menuAnchorOffset,
                containerWidthPx = bubbleWidthPx,
            ) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(Res.string.feed_detail_delete), color = ErrorRed) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = ErrorRed,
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
            confirmColor = ErrorRed,
            onConfirm = onDelete,
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
fun sessionReasonOrNull(reason: String): String? = when (reason) {
    SessionReason.PAUSED -> stringResource(Res.string.reason_paused)
    SessionReason.TIMEOUT -> stringResource(Res.string.reason_timeout)
    SessionReason.DISCONNECT -> stringResource(Res.string.reason_disconnect)
    SessionReason.LATE_MESSAGE -> stringResource(Res.string.reason_late_message)
    else -> null
}

@Composable
fun sessionReasonLabel(reason: String): String =
    sessionReasonOrNull(reason) ?: stringResource(Res.string.reason_none)

/**
 * Shared bottom-sheet wrapper for single-session details (Contact Detail & Group Pulse).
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
    onCopyText: ((String) -> Unit)? = null,
    onOpenWhatsApp: ((String?) -> Unit)? = null,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = KremaSurface,
        shape = Shapes.SheetTop,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val timelineMaxHeight = if (maxHeight < 2000.dp) {
                (maxHeight * 0.40f).coerceAtLeast(140.dp)
            } else {
                280.dp
            }
            SessionDetailContent(
                sessions = listOf(session),
                nowMs = nowMs,
                onOpenContactHistory = onOpenContactHistory?.let { open ->
                    { contactId ->
                        onDismiss()
                        open(contactId)
                    }
                },
                onOpenRulePicker = onOpenRulePicker,
                onDeleteSessions = { ids ->
                    ids.forEach(onDeleteSession)
                    onDismiss()
                },
                onClose = onDismiss,
                onCopyText = onCopyText,
                onOpenWhatsApp = onOpenWhatsApp,
                isMuted = isMuted,
                onToggleMute = onToggleMute,
                isEnglish = isEnglish,
                timelineMaxHeight = timelineMaxHeight,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        }
    }
}

/**
 * NR Detay bottom sheet for a daily contact/group row on Feed (`Detay.dc.html` + §K3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedDayDetailBottomSheet(
    row: FeedDailyRow,
    nowMs: Long,
    isEnglish: Boolean,
    isMuted: Boolean,
    onDismiss: () -> Unit,
    onOpenContactHistory: (String) -> Unit,
    onOpenRulePicker: () -> Unit,
    onToggleMute: () -> Unit,
    onDeleteSessions: (List<String>) -> Unit,
    onCopyText: (String) -> Unit,
    onOpenWhatsApp: (String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = KremaSurface,
        shape = Shapes.SheetTop,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val timelineMaxHeight = if (maxHeight < 2000.dp) {
                (maxHeight * 0.40f).coerceAtLeast(140.dp)
            } else {
                280.dp
            }
            SessionDetailContent(
                sessions = row.sessions,
                displayTitleOverride = row.displayTitle,
                nowMs = nowMs,
                onOpenContactHistory = { targetId ->
                    onDismiss()
                    onOpenContactHistory(targetId)
                },
                onOpenRulePicker = onOpenRulePicker,
                onDeleteSessions = { ids ->
                    onDeleteSessions(ids)
                    onDismiss()
                },
                onClose = onDismiss,
                onCopyText = onCopyText,
                onOpenWhatsApp = onOpenWhatsApp,
                isMuted = isMuted,
                onToggleMute = onToggleMute,
                isEnglish = isEnglish,
                timelineMaxHeight = timelineMaxHeight,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        }
    }
}

/**
 * NR Detay content (`Detay.dc.html` + §K3): avatar header + close, Sut-background timeline box
 * of sessions, full-width "Tüm geçmişi aç" CTA, 3-column square action buttons (Copy / WhatsApp /
 * Rule), and grouped Mute + Delete list card.
 */
@Composable
fun SessionDetailContent(
    sessions: List<Session>,
    nowMs: Long,
    onOpenContactHistory: ((String) -> Unit)?,
    onOpenRulePicker: () -> Unit,
    onDeleteSessions: (List<String>) -> Unit,
    onClose: (() -> Unit)? = null,
    onCopyText: ((String) -> Unit)? = null,
    onOpenWhatsApp: ((String?) -> Unit)? = null,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    displayTitleOverride: String? = null,
    isEnglish: Boolean = false,
    timelineMaxHeight: Dp = 280.dp,
    modifier: Modifier = Modifier,
) {
    val primary = sessions.firstOrNull() ?: return
    var confirmDelete by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1_500L)
            copiedFeedback = false
        }
    }

    val rawTitle = displayTitleOverride ?: if (primary.isGroup) {
        primary.chatName.ifBlank { primary.chatTitle.orEmpty() }.ifBlank { primary.senderDisplayName() }
    } else {
        primary.senderDisplayName()
    }
    val title = normalizeDisplayText(rawTitle)
    val today = remember(nowMs) { dayKey(nowMs) }
    val dayLabel = formatDayPill(dayKey(primary.startedAt), today, isEnglish = isEnglish)
    val clockLabel = formatClockTime(primary.startedAt)
    val headerMeta = stringResource(
        Res.string.feed_detail_header_meta,
        "$dayLabel $clockLabel",
        sessions.size,
    )
    val targetChatId = if (primary.isGroup) primary.chatId else primary.senderId
    val digits = if (primary.isGroup) null else phoneDigitsFromJid(primary.senderId)
    val copyPayload = when {
        primary.isGroup -> title
        digits != null -> "+$digits"
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = Dimens.Space20)
            .padding(top = Dimens.Space12, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space16),
    ) {
        // Header row (`Detay.dc.html` lines 32-44)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
        ) {
            Avatar(name = title, size = Dimens.AvatarChats, isGroup = primary.isGroup)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = EspressoText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = headerMeta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onClose != null) {
                Box(
                    modifier = Modifier
                        .size(Dimens.MinTouchTarget)
                        .clip(CircleShape)
                        .background(SecondaryButtonBg)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(Res.string.action_close),
                        tint = SecondaryText,
                        modifier = Modifier.size(Dimens.IconSearch),
                    )
                }
            }
        }

        // Sut-background timeline box (`Detay.dc.html` lines 46-55), capped at 40% height with inner scroll
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = timelineMaxHeight),
            color = SutBackground,
            shape = Shapes.TimelineBox,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(Dimens.Space12),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                sessions.forEach { s ->
                    TimelineSessionBubble(
                        session = s,
                        nowMs = nowMs,
                        showSender = primary.isGroup,
                        isEnglish = isEnglish,
                    )
                }
            }
        }

        // Primary full-width button ("Tüm geçmişi aç")
        if (onOpenContactHistory != null) {
            ButtonFullWidthCta(
                text = stringResource(Res.string.feed_detail_open_all_history),
                onClick = { onOpenContactHistory(targetChatId) },
            )
        }

        // 3 square action buttons: Copy / WhatsApp / Rule
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            if (onCopyText != null && copyPayload != null) {
                SquareActionButton(
                    icon = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    label = stringResource(
                        when {
                            copiedFeedback -> Res.string.action_copied
                            primary.isGroup -> Res.string.detail_copy_name
                            else -> Res.string.detail_copy_number
                        },
                    ),
                    onClick = {
                        onCopyText(copyPayload)
                        copiedFeedback = true
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (onOpenWhatsApp != null) {
                SquareActionButton(
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    label = stringResource(Res.string.feed_detail_action_whatsapp),
                    onClick = { onOpenWhatsApp(digits) },
                    modifier = Modifier.weight(1f),
                )
            }
            SquareActionButton(
                icon = Icons.Rounded.Tune,
                label = stringResource(Res.string.feed_detail_action_rule),
                onClick = onOpenRulePicker,
                modifier = Modifier.weight(1f),
            )
        }

        // Grouped action card: Mute + Delete (`Detay.dc.html` lines 71-81)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KremaSurface,
            shape = Shapes.SquareAction,
            border = BorderStroke(Dimens.BorderWidth, CardOutline),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column {
                if (onToggleMute != null) {
                    val muteLabel = when {
                        isMuted -> stringResource(Res.string.feed_detail_unmute)
                        primary.isGroup -> stringResource(Res.string.feed_detail_mute_group)
                        else -> stringResource(Res.string.feed_detail_mute_person)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable(onClick = onToggleMute)
                            .padding(horizontal = Dimens.Space16),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.Rounded.NotificationsActive else Icons.Rounded.DoNotDisturbOn,
                            contentDescription = null,
                            tint = SectionHeaderColor,
                            modifier = Modifier.size(Dimens.IconSearch),
                        )
                        Text(
                            text = muteLabel,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = EspressoText,
                        )
                    }
                    HorizontalDivider(
                        color = DividerLine,
                        thickness = Dimens.BorderWidth,
                        modifier = Modifier.padding(start = 48.dp),
                    )
                }

                val deleteText = if (sessions.size > 1) {
                    stringResource(Res.string.feed_detail_delete_records)
                } else {
                    stringResource(Res.string.feed_detail_delete)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { confirmDelete = true }
                        .padding(horizontal = Dimens.Space16),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = ErrorRed,
                        modifier = Modifier.size(Dimens.IconSearch),
                    )
                    Text(
                        text = deleteText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = ErrorRed,
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmActionDialog(
            title = stringResource(
                if (sessions.size > 1) {
                    Res.string.feed_detail_delete_records_title
                } else {
                    Res.string.feed_detail_delete_title
                },
            ),
            message = if (sessions.size > 1) {
                stringResource(Res.string.feed_detail_delete_records_message, sessions.size)
            } else {
                stringResource(Res.string.feed_detail_delete_message)
            },
            confirmText = stringResource(Res.string.action_delete),
            confirmColor = ErrorRed,
            onConfirm = { onDeleteSessions(sessions.map { it.id }) },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun TimelineSessionBubble(
    session: Session,
    nowMs: Long,
    showSender: Boolean,
    isEnglish: Boolean,
) {
    val isAbandoned = session.state == SessionState.ABANDONED
    val durationText = formatDuration(session.liveDurationMs(nowMs), isEnglish = isEnglish)
    val reasonText = sessionReasonOrNull(session.reason)
    val senderName = session.senderDisplayName()
    val senderColor = avatarPaletteForName(senderName).content
    val summaryText = buildString {
        append(formatClockTime(session.startedAt))
        append(" · ")
        append(durationText)
        if (!reasonText.isNullOrBlank()) {
            append(" · ")
            append(reasonText)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Shapes.BubbleSingle)
            .background(if (isAbandoned) TarcinContainer else BubbleWhite)
            .drawBehind {
                val outline = Shapes.BubbleSingle.createOutline(size, layoutDirection, this)
                if (isAbandoned) {
                    drawOutline(
                        outline = outline,
                        color = TarcinBorder,
                        style = Stroke(
                            width = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                        ),
                    )
                } else {
                    drawOutline(
                        outline = outline,
                        color = CardOutline,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            .padding(horizontal = Dimens.Space14, vertical = Dimens.Space10),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (showSender) {
                Text(
                    text = senderName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = senderColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                SessionStateBadge(
                    state = session.state,
                    media = session.media,
                    showLiveDots = false,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (session.isOpen) {
                    TypingDots(color = KahvePrimary)
                }
            }
            Text(
                text = summaryText,
                fontSize = 13.sp,
                color = if (isAbandoned) TarcinBodyText else MutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ButtonFullWidthCta(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(Shapes.Button)
            .clickable(onClick = onClick),
        color = KahvePrimary,
        shape = Shapes.Button,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.Space20, vertical = Dimens.Space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8, Alignment.CenterHorizontally),
        ) {
            Text(
                text = text,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = io.whowrites.ui.theme.OnPrimaryCream,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = io.whowrites.ui.theme.OnPrimaryCream,
                modifier = Modifier.size(Dimens.IconInline),
            )
        }
    }
}

@Composable
private fun SquareActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clip(Shapes.SquareAction)
            .clickable(onClick = onClick),
        color = SecondaryButtonBg,
        shape = Shapes.SquareAction,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = Dimens.Space10),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimens.Space6, Alignment.CenterVertically),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = KahvePrimary,
                modifier = Modifier.size(Dimens.IconNav),
            )
            Text(
                text = label,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                color = EspressoText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
