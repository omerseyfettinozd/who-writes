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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_clear_search
import io.whowrites.shared.resources.search_placeholder
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.BgInput
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import org.jetbrains.compose.resources.stringResource

/**
 * Single-line search input with 12dp corners, BgInput fill, and cyan focus ring.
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
    val borderColor = if (focused) AccentCyan.copy(alpha = 0.6f) else StrokeSubtle

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .clip(Shapes.Field)
            .background(BgInput)
            .border(Dimens.BorderWidth, borderColor, Shapes.Field)
            .padding(horizontal = Dimens.Space12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = if (focused) AccentCyan else TextMuted,
            modifier = Modifier.size(Dimens.IconInline),
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                cursorBrush = SolidColor(AccentCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            IconButton(
                onClick = { onValueChange("") },
                modifier = Modifier.size(Dimens.Space24),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.action_clear_search),
                    tint = TextMuted,
                    modifier = Modifier.size(Dimens.IconInline),
                )
            }
        }
    }
}

/**
 * Selectable filter chip styled per Dark Studio §1.4.
 */
@Composable
fun WwFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val bgColor = if (selected) AccentCyan.copy(alpha = 0.20f) else BgSurface
    val borderColor = if (selected) AccentCyan.copy(alpha = 0.60f) else StrokeSubtle
    val textColor = if (selected) AccentCyan else TextPrimary

    Surface(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(Shapes.Chip)
            .clickable(enabled = enabled, onClick = onClick),
        color = bgColor,
        shape = Shapes.Chip,
        border = BorderStroke(Dimens.BorderWidth, borderColor),
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Dimens.Space12, vertical = Dimens.Space8),
        )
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
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            WwFilterChip(
                label = labelOf(item),
                selected = item == selected,
                onClick = { onSelect(item) },
            )
        }
    }
}

/**
 * Equal-width segmented control for picking one option from a short list (2–4 items).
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
            .background(BgInput)
            .border(Dimens.BorderWidth, StrokeSubtle, Shapes.Chip)
            .padding(Dimens.Space4),
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(Shapes.Pill)
                    .background(if (isSelected) AccentCyan.copy(alpha = 0.20f) else BgInput)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                Dimens.BorderWidth,
                                AccentCyan.copy(alpha = 0.60f),
                                Shapes.Pill,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = Dimens.Space4, vertical = Dimens.Space8),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(option),
                    color = if (isSelected) AccentCyan else TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Compact time button ("00:00") that always stays on a single line; used for quiet-hours range.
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
            .alpha(if (enabled) 1f else 0.4f)
            .heightIn(min = Dimens.MinTouchTarget)
            .clip(Shapes.Button)
            .background(BgSurface)
            .border(Dimens.BorderWidth, StrokeSubtle, Shapes.Button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Dimens.Space12),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = AccentCyan,
            modifier = Modifier.size(Dimens.IconInline),
        )
        Text(
            text = time,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(start = Dimens.Space8),
        )
    }
}
