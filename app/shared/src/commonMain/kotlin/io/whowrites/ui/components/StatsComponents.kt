package io.whowrites.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.whowrites.ui.theme.AccentBlue
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StatValueTextStyle
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary

/**
 * Compact stat tile (BgSurfaceAlt, 12dp corners) for 2x2 contact/overview metrics.
 */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary,
    subtitle: String? = null,
) {
    Column(
        modifier = modifier
            .clip(Shapes.StatBox)
            .background(BgSurfaceAlt)
            .padding(Dimens.Space12),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
    ) {
        Text(
            text = value,
            style = StatValueTextStyle.copy(color = valueColor),
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            maxLines = 1,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
            )
        }
    }
}

/**
 * 24-hour bar chart rendered on Canvas per DESIGN §3.2.
 * Bars use [AccentCyan] and the peak bar uses [AccentBlue]; x-axis marks 0, 6, 12, 18.
 */
@Composable
fun HourHistogram(
    hours: List<Int>,
    modifier: Modifier = Modifier,
) {
    val buckets = List(24) { index -> hours.getOrElse(index) { 0 }.coerceAtLeast(0) }
    val maxCount = buckets.maxOrNull() ?: 0

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(Dimens.HistogramHeight),
        ) {
            val count = buckets.size
            val gap = 3.dp.toPx()
            val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
            val baselineY = size.height - 1.dp.toPx()
            val maxBarHeight = (baselineY - 4.dp.toPx()).coerceAtLeast(1f)
            val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

            // Subtle baseline
            drawLine(
                color = StrokeSubtle,
                start = Offset(0f, baselineY),
                end = Offset(size.width, baselineY),
                strokeWidth = 1.dp.toPx(),
            )

            if (maxCount > 0) {
                buckets.forEachIndexed { index, value ->
                    if (value > 0) {
                        val heightFraction = value.toFloat() / maxCount.toFloat()
                        val barHeight = (heightFraction * maxBarHeight).coerceAtLeast(3.dp.toPx())
                        val left = index * (barWidth + gap)
                        val top = baselineY - barHeight
                        val barColor = if (value == maxCount) AccentBlue else AccentCyan
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barHeight),
                            cornerRadius = corner,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(Dimens.Space4))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("0", "6", "12", "18").forEach { tick ->
                Text(
                    text = tick,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        }
    }
}
