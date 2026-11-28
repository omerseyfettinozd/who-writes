package io.whowrites.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val BgMain = Color(0xFF0B0F17)
val BgSurface = Color(0xFF131926)
val BgSurfaceAlt = Color(0xFF1B2438)
val BgInput = Color(0xFF0F1522)
val StrokeSubtle = Color(0xFF2A3750)
val TextPrimary = Color(0xFFEEF3FA)
val TextMuted = Color(0xFF8897B0)
val AccentCyan = Color(0xFF2DD4BF)
val AccentBlue = Color(0xFF0EA5E9)
val AccentGreen = Color(0xFF4ADE80)
val AccentRed = Color(0xFFF87171)
val AccentAmber = Color(0xFFFBBF24)
val AccentPurple = Color(0xFFA78BFA)

val AvatarPalette: List<Color> = listOf(
    AccentCyan,
    AccentBlue,
    AccentGreen,
    AccentAmber,
    AccentPurple,
)

object Dimens {
    val Space4 = 4.dp
    val Space6 = 6.dp
    val Space8 = 8.dp
    val Space10 = 10.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space20 = 20.dp
    val Space24 = 24.dp
    val Space32 = 32.dp

    val ScreenPaddingMobile = 16.dp
    val ScreenPaddingDesktop = 24.dp
    val CardPadding = 16.dp
    val CardSpacing = 10.dp
    val BorderWidth = 1.dp

    val CornerCard = 14.dp
    val CornerField = 12.dp
    val CornerChip = 10.dp
    val CornerButton = 9.dp
    val CornerBadge = 9.dp
    val CornerPill = 8.dp
    val CornerStatBox = 12.dp

    val IconVip = 14.dp
    val IconInline = 18.dp
    val IconNav = 22.dp
    val IconEmpty = 30.dp
    val AvatarSmall = 40.dp
    val AvatarLarge = 64.dp
    val EmptyIconContainer = 64.dp

    val StatusDotSize = 6.dp
    val TypingDotSize = 6.dp
    val MinTouchTarget = 48.dp
    val NavRailWidth = 80.dp
    val DualPaneListWidth = 420.dp
    val OnboardingMaxWidth = 480.dp
    val HistogramHeight = 96.dp
}

object Shapes {
    val Card = RoundedCornerShape(Dimens.CornerCard)
    val Field = RoundedCornerShape(Dimens.CornerField)
    val Chip = RoundedCornerShape(Dimens.CornerChip)
    val Button = RoundedCornerShape(Dimens.CornerButton)
    val Badge = RoundedCornerShape(Dimens.CornerBadge)
    val Pill = RoundedCornerShape(Dimens.CornerPill)
    val StatBox = RoundedCornerShape(Dimens.CornerStatBox)
}

val StatValueTextStyle = TextStyle(
    fontSize = 22.sp,
    fontWeight = FontWeight.Bold,
    color = TextPrimary,
)

val PairCodeTextStyle = TextStyle(
    fontSize = 30.sp,
    fontWeight = FontWeight.Bold,
    fontFamily = FontFamily.Monospace,
    letterSpacing = 4.sp,
    color = TextPrimary,
)

private val StudioDarkColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = Color.White,
    secondary = AccentCyan,
    onSecondary = BgMain,
    tertiary = AccentAmber,
    background = BgMain,
    onBackground = TextPrimary,
    surface = BgSurface,
    onSurface = TextPrimary,
    surfaceVariant = BgSurfaceAlt,
    onSurfaceVariant = TextMuted,
    outline = StrokeSubtle,
    error = AccentRed,
    onError = Color.White,
)

private val StudioTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        color = TextPrimary,
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        color = TextPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = TextPrimary,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
        color = TextMuted,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = TextMuted,
    ),
)

@Composable
fun WhoWritesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = StudioTypography,
        content = content,
    )
}
