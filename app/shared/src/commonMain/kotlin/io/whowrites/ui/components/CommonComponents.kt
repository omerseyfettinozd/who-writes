package io.whowrites.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_cancel
import io.whowrites.shared.resources.detail_privacy_footer
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.DividerLine
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.SectionHeaderColor
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.WarmNoteText
import io.whowrites.util.uppercaseLocalized
import org.jetbrains.compose.resources.stringResource

/**
 * Full-round status indicator pill (DESIGN v2.2 §K1–K2).
 */
@Composable
fun StatusPill(
    text: String,
    contentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    dotColor: Color? = contentColor,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
) {
    val pill = @Composable {
        Surface(
            color = containerColor,
            shape = Shapes.Pill,
            border = borderColor?.let { BorderStroke(Dimens.BorderWidth, it) },
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.heightIn(min = 36.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Dimens.Space14, vertical = Dimens.Space6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                if (dotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(dotColor.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(Dimens.StatusDotSize)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
                }
                Text(
                    text = text,
                    color = contentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }

    if (onClick != null) {
        Box(
            modifier = modifier
                .heightIn(min = Dimens.MinTouchTarget)
                .clip(Shapes.Pill)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            pill()
        }
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            pill()
        }
    }
}

/**
 * Centered empty-state placeholder with a circular Latte icon badge, title, and subtitle.
 */
@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    iconTint: Color = KahvePrimary,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(Dimens.Space32),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            color = LatteSurfaceVariant,
            shape = CircleShape,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.size(Dimens.EmptyIconContainer),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(Dimens.IconEmpty),
                )
            }
        }
        Spacer(modifier = Modifier.height(Dimens.Space16))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = EspressoText,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(Dimens.Space6))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(Dimens.Space12))
            action()
        }
    }
}

/**
 * Confirmation modal dialog styled in Sütlü Kahve palette.
 */
@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmText: String,
    confirmColor: Color,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String = stringResource(Res.string.action_cancel),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KremaSurface,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = EspressoText,
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MutedText,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) {
                Text(text = confirmText, color = confirmColor, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = dismissText, color = MutedText, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

/**
 * Standard Sütlü Kahve card: 22dp corners, zero shadow, 1dp #EADCC8 outline, Krema fill.
 */
@Composable
fun WwCard(
    modifier: Modifier = Modifier,
    borderColor: Color = CardOutline,
    containerColor: Color = KremaSurface,
    contentPadding: Dp = Dimens.CardPadding,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cardModifier = if (onClick != null) {
        modifier.clip(Shapes.Card).clickable(onClick = onClick)
    } else {
        modifier
    }
    Surface(
        modifier = cardModifier,
        color = containerColor,
        shape = Shapes.Card,
        border = BorderStroke(Dimens.BorderWidth, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Hairline divider inside grouped list cards, starting past the avatar (`#F0E4D3`).
 */
@Composable
fun CardRowDivider(
    startIndent: Dp = 70.dp,
    modifier: Modifier = Modifier,
) {
    HorizontalDivider(
        color = DividerLine,
        thickness = Dimens.BorderWidth,
        modifier = modifier.padding(start = startIndent),
    )
}

enum class GroupRowPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST,
}

fun groupRowPosition(index: Int, count: Int): GroupRowPosition = when {
    count <= 1 -> GroupRowPosition.SINGLE
    index == 0 -> GroupRowPosition.FIRST
    index >= count - 1 -> GroupRowPosition.LAST
    else -> GroupRowPosition.MIDDLE
}

/**
 * Lazy-list friendly item wrapper that visually merges consecutive rows into one 22dp Krema
 * card with 1dp #EADCC8 outline and #F0E4D3 dividers starting past the avatar.
 */
@Composable
fun GroupedCardRow(
    position: GroupRowPosition,
    dividerStartIndent: Dp = 70.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val r = Dimens.CornerCard
    val shape = when (position) {
        GroupRowPosition.SINGLE -> Shapes.Card
        GroupRowPosition.FIRST -> RoundedCornerShape(topStart = r, topEnd = r)
        GroupRowPosition.MIDDLE -> RectangleShape
        GroupRowPosition.LAST -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(KremaSurface)
            .drawBehind {
                val stroke = Dimens.BorderWidth.toPx()
                val half = stroke / 2f
                val rad = r.toPx()
                val w = size.width
                val h = size.height
                when (position) {
                    GroupRowPosition.SINGLE -> {
                        drawRoundRect(
                            color = CardOutline,
                            topLeft = Offset(half, half),
                            size = Size(w - stroke, h - stroke),
                            cornerRadius = CornerRadius(rad, rad),
                            style = Stroke(width = stroke),
                        )
                    }
                    GroupRowPosition.FIRST -> {
                        val path = Path().apply {
                            moveTo(half, h)
                            lineTo(half, rad)
                            quadraticTo(half, half, rad, half)
                            lineTo(w - rad, half)
                            quadraticTo(w - half, half, w - half, rad)
                            lineTo(w - half, h)
                        }
                        drawPath(path, color = CardOutline, style = Stroke(width = stroke))
                    }
                    GroupRowPosition.MIDDLE -> {
                        drawLine(CardOutline, Offset(half, 0f), Offset(half, h), strokeWidth = stroke)
                        drawLine(CardOutline, Offset(w - half, 0f), Offset(w - half, h), strokeWidth = stroke)
                    }
                    GroupRowPosition.LAST -> {
                        val path = Path().apply {
                            moveTo(half, 0f)
                            lineTo(half, h - rad)
                            quadraticTo(half, h - half, rad, h - half)
                            lineTo(w - rad, h - half)
                            quadraticTo(w - half, h - half, w - half, h - rad)
                            lineTo(w - half, 0f)
                        }
                        drawPath(path, color = CardOutline, style = Stroke(width = stroke))
                    }
                }
            },
    ) {
        if (position == GroupRowPosition.MIDDLE || position == GroupRowPosition.LAST) {
            CardRowDivider(startIndent = dividerStartIndent)
        }
        content()
    }
}

/**
 * Uppercase section header (12sp/800 #8A6A4C, 1sp tracking) per DESIGN v2.2 §K1.
 */
@Composable
fun SectionHeader(
    title: String,
    isEnglish: Boolean = false,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.Space8, vertical = Dimens.Space6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title.uppercaseLocalized(isEnglish = isEnglish),
            style = MaterialTheme.typography.labelMedium,
            color = SectionHeaderColor,
        )
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * Bottom privacy lock pill shown on person/group detail screens (`SohbetDetay.dc.html`).
 */
@Composable
fun PrivacyBottomPill(
    modifier: Modifier = Modifier,
    text: String = stringResource(Res.string.detail_privacy_footer),
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget),
        color = LatteSurfaceVariant,
        shape = Shapes.Pill,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.Space16, vertical = Dimens.Space10),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8, Alignment.CenterHorizontally),
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = WarmNoteText,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = WarmNoteText,
                maxLines = 1,
            )
        }
    }
}

/** Captures press coordinates for menu anchoring and triggers [onSecondaryClick] on right-click. */
fun Modifier.contextMenuPointerTrigger(
    enabled: Boolean = true,
    onPressPosition: (Offset) -> Unit,
    onSecondaryClick: () -> Unit,
): Modifier {
    if (!enabled) return this
    return pointerInput(enabled) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press) {
                    event.changes.firstOrNull()?.position?.let(onPressPosition)
                    if (event.buttons.isSecondaryPressed) {
                        onSecondaryClick()
                    }
                }
            }
        }
    }
}

/** Anchors a Sütlü Kahve dropdown menu to [anchorOffset] (falling back to the right edge). */
@Composable
fun AnchoredDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchorOffset: Offset?,
    containerWidthPx: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val anchorPx = anchorOffset ?: Offset(containerWidthPx.toFloat(), 0f)
    Box(
        modifier = modifier.offset {
            IntOffset(
                x = anchorPx.x.roundToInt().coerceIn(0, (containerWidthPx - 1).coerceAtLeast(0)),
                y = anchorPx.y.roundToInt().coerceAtLeast(0),
            )
        },
    ) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            containerColor = KremaSurface,
            content = content,
        )
    }
}
