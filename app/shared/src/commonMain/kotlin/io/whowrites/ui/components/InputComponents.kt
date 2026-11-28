package io.whowrites.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_clear_search
import io.whowrites.shared.resources.search_placeholder
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.ChipBorder
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.OnPrimaryContainerBrown
import io.whowrites.ui.theme.OnPrimaryCream
import io.whowrites.ui.theme.SecondaryText
import io.whowrites.ui.theme.Shapes
import org.jetbrains.compose.resources.stringResource

/**
 * 48dp full-round Latte search input per DESIGN v2.2 §K3 (`Main.dc.html`).
 */
@Composable
fun WwSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(Res.string.search_placeholder),
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(Shapes.Field)
            .background(LatteSurfaceVariant)
            .then(
                if (focused) {
                    Modifier.border(Dimens.BorderWidth, KahvePrimary.copy(alpha = 0.55f), Shapes.Field)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = Dimens.Space16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = if (focused) KahvePrimary else MutedText,
            modifier = Modifier.size(Dimens.IconSearch),
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = EspressoText),
                cursorBrush = SolidColor(KahvePrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            IconButton(
                onClick = { onValueChange("") },
                modifier = Modifier.size(Dimens.MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.action_clear_search),
                    tint = MutedText,
                    modifier = Modifier.size(Dimens.IconInline),
                )
            }
        }
    }
}

/**
 * Full-round selectable filter chip (`Main.dc.html` / `Sohbetler.dc.html` / `TasarimSistemi.dc.html`)
 * with a minimum 44dp vertical touch target.
 */
@Composable
fun WwFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingDotColor: Color? = null,
) {
    val bgColor = if (selected) KahvePrimary else Color.Transparent
    val textColor = if (selected) OnPrimaryCream else SecondaryText
    val border = if (selected) null else BorderStroke(Dimens.BorderWidth, ChipBorder)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = Dimens.MinTouchTarget)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(Shapes.Chip)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = bgColor,
            shape = Shapes.Chip,
            border = border,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.height(36.dp),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (selected) Dimens.Space16 else Dimens.Space14,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
            ) {
                if (leadingDotColor != null && !selected) {
                    Box(
                        modifier = Modifier
                            .size(Dimens.ChipDotSize)
                            .clip(CircleShape)
                            .background(leadingDotColor),
                    )
                }
                Text(
                    text = label,
                    color = textColor,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Horizontally scrollable row of [WwFilterChip] items.
 */
@Composable
fun <T> FilterChipRow(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    dotColorOf: ((T) -> Color?)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val scrollState = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (scrollState.canScrollForward) {
                    val fadePx = 24.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = size.width - fadePx,
                            endX = size.width,
                        ),
                        topLeft = Offset(size.width - fadePx, 0f),
                        size = Size(fadePx, size.height),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
            .horizontalScroll(scrollState)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            WwFilterChip(
                label = labelOf(item),
                selected = item == selected,
                leadingDotColor = dotColorOf?.invoke(item),
                onClick = { onSelect(item) },
            )
        }
    }
}

/**
 * Equal-width Latte segmented selector (`Ayarlar.dc.html` / `Uygulamalar.dc.html`):
 * Latte outer pill (#EFE4D4), selected Krema pill (#FFFBF5) with #4A2C17 ExtraBold label.
 */
@Composable
fun <T> SegmentedSelector(
    options: List<T>,
    selected: T?,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(Shapes.Chip)
            .background(LatteSurfaceVariant)
            .padding(Dimens.Space4),
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp)
                    .clip(Shapes.Chip)
                    .background(if (isSelected) KremaSurface else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier.border(Dimens.BorderWidth, CardOutline, Shapes.Chip)
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = Dimens.Space6, vertical = Dimens.Space8),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(option),
                    color = if (isSelected) OnPrimaryContainerBrown else SecondaryText,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Full-round time button ("00:00") that stays on a single line; used for quiet-hours range.
 */
@Composable
fun TimeChipButton(
    time: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = Dimens.MinTouchTarget)
            .clip(Shapes.Button)
            .background(KremaSurface)
            .border(Dimens.BorderWidth, ChipBorder, Shapes.Button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Dimens.Space14),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = KahvePrimary,
            modifier = Modifier.size(Dimens.IconInline),
        )
        Text(
            text = time,
            color = EspressoText,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(start = Dimens.Space8),
        )
    }
}
