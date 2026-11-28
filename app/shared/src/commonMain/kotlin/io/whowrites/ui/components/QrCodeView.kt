package io.whowrites.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.whowrites.qr.QrEncoder
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import kotlin.math.ceil

/**
 * Pure Compose QR code renderer (260dp white card, 4-module quiet zone, crossfade on refresh,
 * pulsing skeleton while waiting for a QR payload).
 */
@Composable
fun QrCodeView(
    code: String?,
    generation: Int,
    modifier: Modifier = Modifier,
    size: Dp = 260.dp,
) {
    Surface(
        modifier = modifier.size(size),
        color = if (code != null) Color.White else BgSurfaceAlt,
        shape = Shapes.Card,
    ) {
        Crossfade(
            targetState = code to generation,
            animationSpec = tween(durationMillis = 240),
            label = "qrCrossfade",
        ) { (payload, _) ->
            if (payload.isNullOrEmpty()) {
                QrSkeleton(modifier = Modifier.fillMaxSize())
            } else {
                val matrix = remember(payload) { QrEncoder.encode(payload) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White)
                        .padding(Dimens.Space12),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val quietZone = 4
                        val totalModules = matrix.size + quietZone * 2
                        val cellSize = minOf(this.size.width, this.size.height) / totalModules.toFloat()
                        val drawSize = cellSize * totalModules
                        val offsetX = (this.size.width - drawSize) / 2f
                        val offsetY = (this.size.height - drawSize) / 2f
                        // Slight overlap avoids hairline anti-aliasing seams on fractional densities.
                        val pixelCell = ceil(cellSize + 0.25f)

                        for (y in 0 until matrix.size) {
                            for (x in 0 until matrix.size) {
                                if (matrix[x, y]) {
                                    drawRect(
                                        color = Color.Black,
                                        topLeft = Offset(
                                            x = offsetX + (x + quietZone) * cellSize,
                                            y = offsetY + (y + quietZone) * cellSize,
                                        ),
                                        size = Size(pixelCell, pixelCell),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QrSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "qrSkeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "qrSkeletonAlpha",
    )
    Box(
        modifier = modifier
            .background(BgSurfaceAlt)
            .padding(Dimens.Space24),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val blockColor = Color.White.copy(alpha = alpha * 0.25f)
            val corner = size.minDimension * 0.26f
            val inner = corner * 0.55f
            val pad = (corner - inner) / 2f
            // 3 finder placeholders
            listOf(
                Offset(0f, 0f),
                Offset(size.width - corner, 0f),
                Offset(0f, size.height - corner),
            ).forEach { topLeft ->
                drawRect(color = blockColor, topLeft = topLeft, size = Size(corner, corner))
                drawRect(
                    color = BgSurfaceAlt,
                    topLeft = Offset(topLeft.x + pad, topLeft.y + pad),
                    size = Size(inner, inner),
                )
            }
            // Center grid hint
            val gridStart = corner + 12.dp.toPx()
            val gridSize = (size.minDimension - corner - 16.dp.toPx()).coerceAtLeast(16f)
            drawRect(
                color = blockColor,
                topLeft = Offset(gridStart, gridStart),
                size = Size(gridSize * 0.6f, gridSize * 0.6f),
            )
        }
    }
}
