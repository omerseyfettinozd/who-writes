package io.whowrites.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.whowrites.model.RuleMode
import io.whowrites.model.SessionMedia
import io.whowrites.model.SessionState
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.mode_short_all
import io.whowrites.shared.resources.mode_short_ghost
import io.whowrites.shared.resources.mode_short_log
import io.whowrites.shared.resources.mode_short_off
import io.whowrites.shared.resources.mode_all
import io.whowrites.shared.resources.mode_ghost
import io.whowrites.shared.resources.mode_log
import io.whowrites.shared.resources.mode_off
import io.whowrites.shared.resources.state_abandoned
import io.whowrites.shared.resources.state_abandoned_audio
import io.whowrites.shared.resources.state_blip
import io.whowrites.shared.resources.state_composing
import io.whowrites.shared.resources.state_sent
import io.whowrites.shared.resources.state_sent_audio
import io.whowrites.shared.resources.state_unknown
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentPurple
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.AvatarPalette
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.avatarGlyphFor
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Circular avatar. Letter is the first letter/digit of [name] (or the emoji itself), a
 * `PersonOutline` icon when none exists (DESIGN v2.1 §B). Groups use an amber `Groups` badge.
 */
@Composable
fun Avatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = Dimens.AvatarSmall,
    isGroup: Boolean = false,
) {
    val glyph = if (isGroup) null else avatarGlyphFor(name)
    val tint = if (isGroup) AccentAmber else avatarColorFor(name)
    val fontSize = if (size >= Dimens.AvatarLarge) 22.sp else if (size < 30.dp) 12.sp else 15.sp

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (isGroup) AccentAmber.copy(alpha = 0.18f) else BgSurfaceAlt),
        contentAlignment = Alignment.Center,
    ) {
        if (glyph != null) {
            Text(
                text = glyph,
                color = tint,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
            )
        } else {
            Icon(
                imageVector = if (isGroup) Icons.Rounded.Groups else Icons.Rounded.PersonOutline,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

internal fun avatarColorFor(name: String): Color {
    val key = name.trim().trimStart('~', ' ').lowercase()
    val index = abs(key.hashCode()) % AvatarPalette.size
    return AvatarPalette[index]
}

/**
 * Animated 3-dot live typing indicator (6dp dots, 0.3..1.0 opacity, 900ms cycle, 150ms stagger).
 */
@Composable
fun TypingDots(
    modifier: Modifier = Modifier,
    color: Color = AccentCyan,
    dotSize: Dp = Dimens.TypingDotSize,
) {
    val transition = rememberInfiniteTransition(label = "typingDots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "typingPhase",
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            // 150ms stagger out of 900ms cycle = 1/6 phase offset per dot
            val shifted = (phase - index * (150f / 900f) + 1f) % 1f
            val wave = (sin(shifted * 2.0 * PI).toFloat() + 1f) * 0.5f
            val dotAlpha = 0.3f + 0.7f * wave
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

private data class SessionStateVisual(
    val color: Color,
    val labelRes: StringResource,
    val icon: ImageVector,
    val isLive: Boolean = false,
)

private fun resolveSessionVisual(state: String, media: String): SessionStateVisual {
    val isAudio = media == SessionMedia.AUDIO
    return when (state) {
        SessionState.COMPOSING, SessionState.PAUSED -> SessionStateVisual(
            color = AccentCyan,
            labelRes = Res.string.state_composing,
            icon = Icons.Rounded.Edit,
            isLive = true,
        )
        SessionState.ABANDONED -> if (isAudio) {
            SessionStateVisual(
                color = AccentPurple,
                labelRes = Res.string.state_abandoned_audio,
                icon = Icons.Rounded.MicOff,
            )
        } else {
            SessionStateVisual(
                color = AccentRed,
                labelRes = Res.string.state_abandoned,
                icon = Icons.AutoMirrored.Rounded.Backspace,
            )
        }
        SessionState.SENT -> if (isAudio) {
            SessionStateVisual(
                color = AccentGreen,
                labelRes = Res.string.state_sent_audio,
                icon = Icons.Rounded.Mic,
            )
        } else {
            SessionStateVisual(
                color = AccentGreen,
                labelRes = Res.string.state_sent,
                icon = Icons.AutoMirrored.Rounded.Send,
            )
        }
        SessionState.BLIP -> SessionStateVisual(
            color = TextMuted,
            labelRes = Res.string.state_blip,
            icon = Icons.Rounded.TouchApp,
        )
        else -> SessionStateVisual(
            color = TextMuted,
            labelRes = Res.string.state_unknown,
            icon = Icons.AutoMirrored.Rounded.HelpOutline,
        )
    }
}

/**
 * Semantic badge showing a session's state, icon, and localized label per DESIGN §1.2.
 */
@Composable
fun SessionStateBadge(
    state: String,
    media: String = SessionMedia.TEXT,
    modifier: Modifier = Modifier,
    showLiveDots: Boolean = true,
) {
    val visual = resolveSessionVisual(state, media)
    Surface(
        modifier = modifier,
        color = visual.color.copy(alpha = 0.14f),
        shape = Shapes.Pill,
        border = BorderStroke(Dimens.BorderWidth, visual.color.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = Dimens.Space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
        ) {
            Icon(
                imageVector = visual.icon,
                contentDescription = null,
                tint = visual.color,
                modifier = Modifier.size(Dimens.IconVip),
            )
            Text(
                text = stringResource(visual.labelRes),
                color = visual.color,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (visual.isLive && showLiveDots) {
                TypingDots(color = visual.color, dotSize = Dimens.Space4)
            }
        }
    }
}

/**
 * Notification rule mode pill per DESIGN §3.2 (`all`, `ghost`, `log`, `off`).
 */
@Composable
fun ModePill(
    mode: String,
    modifier: Modifier = Modifier,
    short: Boolean = false,
) {
    val (bg, border, fg, labelRes) = when (mode) {
        RuleMode.ALL -> ModePillVisual(
            bg = AccentCyan.copy(alpha = 0.14f),
            border = AccentCyan.copy(alpha = 0.45f),
            fg = AccentCyan,
            labelRes = Res.string.mode_all,
        )
        RuleMode.GHOST -> ModePillVisual(
            bg = AccentRed.copy(alpha = 0.14f),
            border = AccentRed.copy(alpha = 0.45f),
            fg = AccentRed,
            labelRes = Res.string.mode_ghost,
        )
        RuleMode.LOG -> ModePillVisual(
            bg = TextMuted.copy(alpha = 0.14f),
            border = TextMuted.copy(alpha = 0.45f),
            fg = TextMuted,
            labelRes = Res.string.mode_log,
        )
        else -> ModePillVisual(
            bg = StrokeSubtle,
            border = StrokeSubtle,
            fg = TextPrimary,
            labelRes = Res.string.mode_off,
        )
    }

    Surface(
        modifier = modifier,
        color = bg,
        shape = Shapes.Pill,
        border = BorderStroke(Dimens.BorderWidth, border),
    ) {
        Text(
            text = stringResource(if (short) shortLabelRes(mode) else labelRes),
            color = fg,
            maxLines = 1,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = Dimens.Space4),
        )
    }
}

private data class ModePillVisual(
    val bg: Color,
    val border: Color,
    val fg: Color,
    val labelRes: StringResource,
)

private fun shortLabelRes(mode: String): StringResource = when (mode) {
    RuleMode.ALL -> Res.string.mode_short_all
    RuleMode.GHOST -> Res.string.mode_short_ghost
    RuleMode.LOG -> Res.string.mode_short_log
    else -> Res.string.mode_short_off
}
