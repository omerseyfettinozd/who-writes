package io.whowrites.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.WwColors

/**
 * Compact Krema stat tile (18dp corners, 1dp #EADCC8 outline, Fraunces 24sp number).
 */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = EspressoText,
    subtitle: String? = null,
) {
    Surface(
        modifier = modifier,
        color = KremaSurface,
        shape = Shapes.StatCard,
        border = BorderStroke(Dimens.BorderWidth, CardOutline),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Dimens.Space14, vertical = Dimens.Space12),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = valueColor,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
                maxLines = 1,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedText,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 24-hour bar chart rendered on Canvas per DESIGN v2.2 §K2.
 * Bars use Kahve (#6F4326) with intensity alpha 0.20..1.0.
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

            drawLine(
                color = CardOutline,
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
                        val barAlpha = 0.22f + 0.78f * heightFraction
                        drawRoundRect(
                            color = WwColors.ChartBar.copy(alpha = barAlpha),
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
            listOf("0", "6", "12", "18", "23").forEach { tick ->
                Text(
                    text = tick,
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedText,
                )
            }
        }
    }
}
