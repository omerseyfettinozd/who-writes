package io.whowrites.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.fraunces_bold
import io.whowrites.shared.resources.fraunces_semibold
import io.whowrites.shared.resources.nunito_bold
import io.whowrites.shared.resources.nunito_extrabold
import io.whowrites.shared.resources.nunito_medium
import io.whowrites.shared.resources.nunito_regular
import io.whowrites.shared.resources.nunito_semibold
import org.jetbrains.compose.resources.Font
import kotlin.math.abs

// Sütlü Kahve color palette (NR-Theme.kt)
val SutBackground = Color(0xFFF7F1E8)
val KremaSurface = Color(0xFFFFFBF5)
val LatteSurfaceVariant = Color(0xFFEFE4D4)
val SecondaryButtonBg = Color(0xFFF1E6D6)

val KahvePrimary = Color(0xFF6F4326)
val OnPrimaryCream = Color(0xFFFFF6EC)
val KurabiyeContainer = Color(0xFFE9D3B4)
val OnPrimaryContainerBrown = Color(0xFF4A2C17)

val EspressoText = Color(0xFF2B1D14)
val SecondaryText = Color(0xFF4A3A2E)
val MutedText = Color(0xFF6E5A4A)
val SectionHeaderColor = Color(0xFF8A6A4C)
val SubtleHintText = Color(0xFF7E6857)
val WarmNoteText = Color(0xFF5C4838)

val CardOutline = Color(0xFFEADCC8)
val DividerLine = Color(0xFFF0E4D3)
val ChipBorder = Color(0xFFD9C6AC)
val BubbleWhite = Color(0xFFFFFFFF)

// Semantic status colors (NR-Theme.kt)
val TarcinText = Color(0xFFA8401A)
val TarcinDark = Color(0xFF8E3414)
val TarcinContainer = Color(0xFFF8DED0)
val TarcinBorder = Color(0xFFC46A45)
val TarcinBodyText = Color(0xFF4A2014)

val CayMedia = Color(0xFF3E6A58)
val CayContainer = Color(0xFFDDEBE3)
val CayOnContainer = Color(0xFF2E5245)

val HealthyGreen = Color(0xFF3F7D4E)
val HealthyContainer = Color(0xFFDDEBDA)
val HealthyCellBg = Color(0xFFEEF4EC)
val HealthyOnContainer = Color(0xFF2F5E3A)

val ErrorRed = Color(0xFFA3261C)
val ErrorBorder = Color(0xFFC7867E)

val SwitchOffTrack = Color(0xFFE6D6C0)
val SwitchOffBorder = Color(0xFFA88E72)
val SwitchOffThumb = Color(0xFF8A6A4C)

/** Who Writes semantic colors mapped from DESIGN v2.2 §K2. */
object WwColors {
    val GhostFg = TarcinText
    val GhostFgDark = TarcinDark
    val GhostBg = TarcinContainer
    val GhostBorder = TarcinBorder
    val GhostBody = TarcinBodyText

    val SentFg = HealthyOnContainer
    val SentBg = HealthyContainer
    val SentBorder = HealthyGreen.copy(alpha = 0.5f)
    val SentDot = HealthyGreen

    val TypingFg = KahvePrimary
    val TypingBg = KurabiyeContainer
    val TypingBorder = KahvePrimary

    val AudioFg = Color(0xFF5E3563)
    val AudioBg = Color(0xFFE5D5E3)
    val AudioBorder = Color(0xFF5E3563).copy(alpha = 0.4f)

    val NeutralFg = MutedText
    val NeutralBg = LatteSurfaceVariant
    val NeutralBorder = ChipBorder

    val GroupFg = CayMedia
    val GroupBg = CayContainer
    val GroupOnBg = CayOnContainer

    val ListeningFg = HealthyOnContainer
    val ListeningBg = HealthyContainer
    val ListeningDot = HealthyGreen

    val ConnectingFg = KahvePrimary
    val ConnectingBg = KurabiyeContainer

    val ErrorFg = ErrorRed
    val ErrorBg = TarcinContainer
    val ErrorStroke = ErrorBorder

    val ModeAllFg = KahvePrimary
    val ModeAllBg = KurabiyeContainer
    val ModeAllBorder = KahvePrimary.copy(alpha = 0.35f)

    val ModeGhostFg = TarcinText
    val ModeGhostBg = TarcinContainer
    val ModeGhostBorder = TarcinBorder

    val ModeLogFg = MutedText
    val ModeLogBg = LatteSurfaceVariant
    val ModeLogBorder = ChipBorder

    val ModeOffFg = SwitchOffBorder
    val ModeOffBg = LatteSurfaceVariant
    val ModeOffBorder = SwitchOffBorder

    val ChartBar = KahvePrimary
    val LeaderBar = TarcinText.copy(alpha = 0.7f)
    val Scrim = EspressoText.copy(alpha = 0.45f)
}

data class AvatarPalette(val background: Color, val content: Color)

val ContactAvatarPalettes = listOf(
    AvatarPalette(background = Color(0xFFEBCFA8), content = Color(0xFF6B3F1A)), // karamel
    AvatarPalette(background = Color(0xFFF2D2C6), content = Color(0xFF7A3423)), // gül
    AvatarPalette(background = Color(0xFFD9E4CF), content = Color(0xFF3D5A2E)), // adaçayı
    AvatarPalette(background = Color(0xFFE5D5E3), content = Color(0xFF5E3563)), // erik
)

fun avatarPaletteForId(seed: Long): AvatarPalette {
    val idx = ((seed % ContactAvatarPalettes.size).toInt() + ContactAvatarPalettes.size) % ContactAvatarPalettes.size
    return ContactAvatarPalettes[idx]
}

fun avatarPaletteForName(name: String): AvatarPalette {
    val key = name.trim().trimStart('~', ' ').lowercase()
    return avatarPaletteForId(abs(key.hashCode()).toLong())
}

object Dimens {
    val Space4 = 4.dp
    val Space6 = 6.dp
    val Space8 = 8.dp
    val Space10 = 10.dp
    val Space12 = 12.dp
    val Space14 = 14.dp
    val Space16 = 16.dp
    val Space20 = 20.dp
    val Space24 = 24.dp
    val Space32 = 32.dp

    val ScreenPaddingMobile = 12.dp
    val ScreenHeaderPaddingMobile = 20.dp
    val ScreenPaddingDesktop = 24.dp
    val CardPadding = 16.dp
    val RowHorizontalPadding = 14.dp
    val RowVerticalPadding = 12.dp
    val CardSpacing = 10.dp
    val BorderWidth = 1.dp
    val DangerBorderWidth = 1.5.dp

    val CornerCard = 22.dp
    val CornerStatCard = 18.dp
    val CornerBubble = 18.dp
    val CornerBubbleTail = 4.dp
    val CornerField = 24.dp
    val CornerChip = 18.dp
    val CornerButton = 26.dp
    val CornerSquareAction = 18.dp
    val CornerBadge = 9.dp
    val CornerCountPill = 11.dp
    val CornerPill = 18.dp
    val CornerIconBox = 12.dp
    val CornerHealthCell = 12.dp
    val CornerSheetTop = 28.dp

    val IconVip = 14.dp
    val IconInline = 18.dp
    val IconSearch = 20.dp
    val IconNav = 22.dp
    val IconEmpty = 30.dp
    val AvatarSmall = 40.dp
    val AvatarRow = 44.dp
    val AvatarChats = 48.dp
    val AvatarLarge = 64.dp
    val EmptyIconContainer = 64.dp

    val StatusDotSize = 8.dp
    val ChipDotSize = 7.dp
    val TypingDotSize = 6.dp
    val MinTouchTarget = 44.dp
    val MinListRowHeight = 64.dp
    val BottomBarHeight = 80.dp
    val NavIndicatorWidth = 56.dp
    val NavIndicatorHeight = 32.dp
    val NavRailWidth = 84.dp
    val DetailTopBarHeight = 68.dp
    val DualPaneListWidth = 420.dp
    val OnboardingMaxWidth = 480.dp
    val HistogramHeight = 96.dp
}

object Shapes {
    val Card = RoundedCornerShape(Dimens.CornerCard)
    val StatCard = RoundedCornerShape(Dimens.CornerStatCard)
    val StatBox = RoundedCornerShape(Dimens.CornerStatCard)
    val Field = CircleShape
    val Chip = CircleShape
    val Button = CircleShape
    val SquareAction = RoundedCornerShape(Dimens.CornerSquareAction)
    val Badge = RoundedCornerShape(Dimens.CornerBadge)
    val CountPill = CircleShape
    val Pill = CircleShape
    val IconBox = RoundedCornerShape(Dimens.CornerIconBox)
    val HealthCell = RoundedCornerShape(Dimens.CornerHealthCell)
    val SheetTop = RoundedCornerShape(topStart = Dimens.CornerSheetTop, topEnd = Dimens.CornerSheetTop)
    val TimelineBox = RoundedCornerShape(20.dp)
    val BubbleSingle = RoundedCornerShape(
        topStart = Dimens.CornerBubbleTail,
        topEnd = Dimens.CornerBubble,
        bottomEnd = Dimens.CornerBubble,
        bottomStart = Dimens.CornerBubble,
    )
    val BubbleStacked = RoundedCornerShape(
        topStart = Dimens.CornerBubbleTail,
        topEnd = Dimens.CornerBubble,
        bottomEnd = Dimens.CornerBubble,
        bottomStart = Dimens.CornerBubbleTail,
    )
}

val PairCodeTextStyle = TextStyle(
    fontSize = 30.sp,
    fontWeight = FontWeight.Bold,
    fontFamily = FontFamily.Monospace,
    letterSpacing = 4.sp,
    color = EspressoText,
)

@Composable
fun rememberFrauncesFontFamily(): FontFamily {
    val semiBold = Font(Res.font.fraunces_semibold, FontWeight.SemiBold)
    val bold = Font(Res.font.fraunces_bold, FontWeight.Bold)
    return remember(semiBold, bold) { FontFamily(semiBold, bold) }
}

@Composable
fun rememberNunitoFontFamily(): FontFamily {
    val regular = Font(Res.font.nunito_regular, FontWeight.Normal)
    val medium = Font(Res.font.nunito_medium, FontWeight.Medium)
    val semiBold = Font(Res.font.nunito_semibold, FontWeight.SemiBold)
    val bold = Font(Res.font.nunito_bold, FontWeight.Bold)
    val extraBold = Font(Res.font.nunito_extrabold, FontWeight.ExtraBold)
    return remember(regular, medium, semiBold, bold, extraBold) {
        FontFamily(regular, medium, semiBold, bold, extraBold)
    }
}

private val SutluKahveColorScheme = lightColorScheme(
    primary = KahvePrimary,
    onPrimary = OnPrimaryCream,
    primaryContainer = KurabiyeContainer,
    onPrimaryContainer = OnPrimaryContainerBrown,
    secondary = CayMedia,
    onSecondary = OnPrimaryCream,
    secondaryContainer = CayContainer,
    onSecondaryContainer = CayOnContainer,
    tertiary = TarcinText,
    onTertiary = OnPrimaryCream,
    tertiaryContainer = TarcinContainer,
    onTertiaryContainer = TarcinDark,
    background = SutBackground,
    onBackground = EspressoText,
    surface = KremaSurface,
    onSurface = EspressoText,
    surfaceVariant = LatteSurfaceVariant,
    onSurfaceVariant = MutedText,
    surfaceContainerHigh = SecondaryButtonBg,
    outline = ChipBorder,
    outlineVariant = CardOutline,
    error = ErrorRed,
    onError = OnPrimaryCream,
)

private fun buildSutluKahveTypography(
    frauncesFontFamily: FontFamily,
    nunitoFontFamily: FontFamily,
): Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = frauncesFontFamily,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = EspressoText,
    ),
    headlineSmall = TextStyle(
        fontFamily = frauncesFontFamily,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText,
    ),
    titleLarge = TextStyle(
        fontFamily = frauncesFontFamily,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText,
    ),
    titleMedium = TextStyle(
        fontFamily = nunitoFontFamily,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText,
    ),
    bodyLarge = TextStyle(
        fontFamily = nunitoFontFamily,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
        color = SecondaryText,
    ),
    bodyMedium = TextStyle(
        fontFamily = nunitoFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = SecondaryText,
    ),
    bodySmall = TextStyle(
        fontFamily = nunitoFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        color = MutedText,
    ),
    labelLarge = TextStyle(
        fontFamily = nunitoFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText,
    ),
    labelMedium = TextStyle(
        fontFamily = nunitoFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp,
        color = SectionHeaderColor,
    ),
    labelSmall = TextStyle(
        fontFamily = nunitoFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = MutedText,
    ),
)

@Composable
fun WhoWritesTheme(content: @Composable () -> Unit) {
    val fraunces = rememberFrauncesFontFamily()
    val nunito = rememberNunitoFontFamily()
    val typography = remember(fraunces, nunito) {
        buildSutluKahveTypography(fraunces, nunito)
    }
    MaterialTheme(
        colorScheme = SutluKahveColorScheme,
        typography = typography,
        content = content,
    )
}
