package com.omer.bildirimkaydedici.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.omer.bildirimkaydedici.R

// Sütlü Kahve color palette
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

// Semantic status colors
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

data class AvatarPalette(val background: Color, val content: Color)

val ContactAvatarPalettes = listOf(
    AvatarPalette(background = Color(0xFFEBCFA8), content = Color(0xFF6B3F1A)), // karamel
    AvatarPalette(background = Color(0xFFF2D2C6), content = Color(0xFF7A3423)), // gül
    AvatarPalette(background = Color(0xFFD9E4CF), content = Color(0xFF3D5A2E)), // adaçayı
    AvatarPalette(background = Color(0xFFE5D5E3), content = Color(0xFF5E3563))  // erik
)

fun avatarPaletteForId(seed: Long): AvatarPalette {
    val idx = ((seed % ContactAvatarPalettes.size).toInt() + ContactAvatarPalettes.size) % ContactAvatarPalettes.size
    return ContactAvatarPalettes[idx]
}

val FrauncesFontFamily = FontFamily(
    Font(R.font.fraunces_semibold, FontWeight.SemiBold),
    Font(R.font.fraunces_bold, FontWeight.Bold)
)

val NunitoFontFamily = FontFamily(
    Font(R.font.nunito_regular, FontWeight.Normal),
    Font(R.font.nunito_medium, FontWeight.Medium),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_extrabold, FontWeight.ExtraBold)
)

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
    onError = OnPrimaryCream
)

private val SutluKahveTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FrauncesFontFamily,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = EspressoText
    ),
    headlineSmall = TextStyle(
        fontFamily = FrauncesFontFamily,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText
    ),
    titleLarge = TextStyle(
        fontFamily = FrauncesFontFamily,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText
    ),
    titleMedium = TextStyle(
        fontFamily = NunitoFontFamily,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText
    ),
    bodyLarge = TextStyle(
        fontFamily = NunitoFontFamily,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
        color = SecondaryText
    ),
    bodyMedium = TextStyle(
        fontFamily = NunitoFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = SecondaryText
    ),
    bodySmall = TextStyle(
        fontFamily = NunitoFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        color = MutedText
    ),
    labelLarge = TextStyle(
        fontFamily = NunitoFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = EspressoText
    ),
    labelMedium = TextStyle(
        fontFamily = NunitoFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp,
        color = SectionHeaderColor
    ),
    labelSmall = TextStyle(
        fontFamily = NunitoFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = MutedText
    )
)

@Composable
fun NotificationRecorderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SutluKahveColorScheme,
        typography = SutluKahveTypography,
        content = content
    )
}
