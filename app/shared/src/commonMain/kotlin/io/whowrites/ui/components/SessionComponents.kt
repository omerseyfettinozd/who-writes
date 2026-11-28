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
import io.whowrites.shared.resources.feed_tag_group
import io.whowrites.shared.resources.mode_all
import io.whowrites.shared.resources.mode_ghost
import io.whowrites.shared.resources.mode_log
import io.whowrites.shared.resources.mode_off
import io.whowrites.shared.resources.mode_short_all
import io.whowrites.shared.resources.mode_short_ghost
import io.whowrites.shared.resources.mode_short_log
import io.whowrites.shared.resources.mode_short_off
import io.whowrites.shared.resources.state_abandoned
import io.whowrites.shared.resources.state_abandoned_audio
import io.whowrites.shared.resources.state_blip
import io.whowrites.shared.resources.state_composing
import io.whowrites.shared.resources.state_sent
import io.whowrites.shared.resources.state_sent_audio
import io.whowrites.shared.resources.state_unknown
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.WwColors
import io.whowrites.ui.theme.avatarPaletteForName
import io.whowrites.util.avatarGlyphFor
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.sin

/**
 * Circular avatar using Sütlü Kahve pastel contact palettes (karamel, gül, adaçayı, erik),
 * or Çay green for groups.
 */
@Composable
fun Avatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = Dimens.AvatarRow,
    isGroup: Boolean = false,
) {
    val glyph = if (isGroup) null else avatarGlyphFor(name)
    val palette = avatarPaletteForName(name)
    val bg = if (isGroup) WwColors.GroupBg else palette.background
    val fg = if (isGroup) WwColors.GroupFg else palette.content
    val fontSize = when {
        size >= Dimens.AvatarLarge -> 22.sp
        size >= Dimens.AvatarChats -> 18.sp
        size >= Dimens.AvatarRow -> 17.sp
        size < 30.dp -> 12.sp
        else -> 16.sp
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (glyph != null) {
            Text(
                text = glyph,
                color = fg,
                fontSize = fontSize,
                fontWeight = FontWeight.ExtraBold,
            )
        } else {
            Icon(
                imageVector = if (isGroup) Icons.Rounded.Groups else Icons.Rounded.PersonOutline,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

/**
 * Animated 3-dot live typing indicator in Kahve (#6F4326) per DESIGN v2.2 §K2.
 */
@Composable
fun TypingDots(
    modifier: Modifier = Modifier,
    color: Color = KahvePrimary,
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

data class SessionStateVisual(
    val fgColor: Color,
    val bgColor: Color,
    val borderColor: Color,
    val labelRes: StringResource,
    val icon: ImageVector,
    val isLive: Boolean = false,
)

fun resolveSessionVisual(state: String, media: String): SessionStateVisual {
    val hasAudio = media == SessionMedia.AUDIO || media == SessionMedia.MIXED
    return when (state) {
        SessionState.COMPOSING, SessionState.PAUSED -> SessionStateVisual(
            fgColor = WwColors.TypingFg,
            bgColor = WwColors.TypingBg,
            borderColor = WwColors.TypingBorder,
            labelRes = Res.string.state_composing,
            icon = Icons.Rounded.Edit,
            isLive = true,
        )
        SessionState.ABANDONED -> if (hasAudio) {
            SessionStateVisual(
                fgColor = WwColors.AudioFg,
                bgColor = WwColors.AudioBg,
                borderColor = WwColors.AudioBorder,
                labelRes = Res.string.state_abandoned_audio,
                icon = Icons.Rounded.MicOff,
            )
        } else {
            SessionStateVisual(
                fgColor = WwColors.GhostFg,
                bgColor = WwColors.GhostBg,
                borderColor = WwColors.GhostBorder,
                labelRes = Res.string.state_abandoned,
                icon = Icons.AutoMirrored.Rounded.Backspace,
            )
        }
        SessionState.SENT -> if (hasAudio) {
            SessionStateVisual(
                fgColor = WwColors.SentFg,
                bgColor = WwColors.SentBg,
                borderColor = WwColors.SentBorder,
                labelRes = Res.string.state_sent_audio,
                icon = Icons.Rounded.Mic,
            )
        } else {
            SessionStateVisual(
                fgColor = WwColors.SentFg,
                bgColor = WwColors.SentBg,
                borderColor = WwColors.SentBorder,
                labelRes = Res.string.state_sent,
                icon = Icons.AutoMirrored.Rounded.Send,
            )
        }
        SessionState.BLIP -> SessionStateVisual(
            fgColor = WwColors.NeutralFg,
            bgColor = WwColors.NeutralBg,
            borderColor = WwColors.NeutralBorder,
            labelRes = Res.string.state_blip,
            icon = Icons.Rounded.TouchApp,
        )
        else -> SessionStateVisual(
            fgColor = WwColors.NeutralFg,
            bgColor = WwColors.NeutralBg,
            borderColor = WwColors.NeutralBorder,
            labelRes = Res.string.state_unknown,
            icon = Icons.AutoMirrored.Rounded.HelpOutline,
        )
    }
}

/**
 * Semantic badge showing a session's state, icon, and localized label per DESIGN v2.2 §K2.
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
        color = visual.bgColor,
        shape = Shapes.Pill,
        border = BorderStroke(Dimens.BorderWidth, visual.borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space4),
        ) {
            Icon(
                imageVector = visual.icon,
                contentDescription = null,
                tint = visual.fgColor,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = stringResource(visual.labelRes),
                color = visual.fgColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (visual.isLive && showLiveDots) {
                TypingDots(color = visual.fgColor, dotSize = Dimens.Space4)
            }
        }
    }
}

/**
 * Tea-tinted compact group tag pill (`#3E6A58` on `#DDEBE3`).
 */
@Composable
fun GroupTagPill(
    text: String = stringResource(Res.string.feed_tag_group),
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = WwColors.GroupBg,
        shape = Shapes.Badge,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Groups,
                contentDescription = null,
                tint = WwColors.GroupFg,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = text,
                color = WwColors.GroupFg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Notification rule mode pill per DESIGN v2.2 §K2 (`all`, `ghost`, `log`, `off`).
 */
@Composable
fun ModePill(
    mode: String,
    modifier: Modifier = Modifier,
    short: Boolean = false,
) {
    val (bg, border, fg, labelRes) = when (mode) {
        RuleMode.ALL -> ModePillVisual(
            bg = WwColors.ModeAllBg,
            border = WwColors.ModeAllBorder,
            fg = WwColors.ModeAllFg,
            labelRes = Res.string.mode_all,
        )
        RuleMode.GHOST -> ModePillVisual(
            bg = WwColors.ModeGhostBg,
            border = WwColors.ModeGhostBorder,
            fg = WwColors.ModeGhostFg,
            labelRes = Res.string.mode_ghost,
        )
        RuleMode.LOG -> ModePillVisual(
            bg = WwColors.ModeLogBg,
            border = WwColors.ModeLogBorder,
            fg = WwColors.ModeLogFg,
            labelRes = Res.string.mode_log,
        )
        else -> ModePillVisual(
            bg = WwColors.ModeOffBg,
            border = WwColors.ModeOffBorder,
            fg = WwColors.ModeOffFg,
            labelRes = Res.string.mode_off,
        )
    }

    Surface(
        modifier = modifier,
        color = bg,
        shape = Shapes.Pill,
        border = BorderStroke(Dimens.BorderWidth, border),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Text(
            text = stringResource(if (short) shortLabelRes(mode) else labelRes),
            color = fg,
            maxLines = 1,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = 3.dp),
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
