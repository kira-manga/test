package com.ukkera.pos.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ukkera.pos.designsystem.resources.Res
import com.ukkera.pos.designsystem.resources.noto_sans_arabic_bold
import com.ukkera.pos.designsystem.resources.noto_sans_arabic_medium
import com.ukkera.pos.designsystem.resources.noto_sans_arabic_regular
import com.ukkera.pos.designsystem.resources.noto_sans_arabic_semibold
import org.jetbrains.compose.resources.Font

// Every Material 3 role is explicitly bound to Ukkera architectural warm-neutral + Royal Cobalt tokens.
private val PosColorScheme = lightColorScheme(
    primary = UkkeraLightTokens.brand.action,
    onPrimary = UkkeraLightTokens.brand.actionOn,
    primaryContainer = UkkeraLightTokens.brand.container,
    onPrimaryContainer = UkkeraLightTokens.brand.onContainer,
    secondary = UkkeraLightTokens.status.success.main,
    onSecondary = UkkeraLightTokens.text.onBrand,
    secondaryContainer = UkkeraLightTokens.status.success.surface,
    onSecondaryContainer = UkkeraLightTokens.status.success.text,
    tertiary = UkkeraLightTokens.brand.primaryDark,
    onTertiary = UkkeraLightTokens.text.onBrand,
    tertiaryContainer = UkkeraLightTokens.status.info.surface,
    onTertiaryContainer = UkkeraLightTokens.status.info.text,
    background = UkkeraLightTokens.surface.page,
    onBackground = UkkeraLightTokens.text.primary,
    surface = UkkeraLightTokens.surface.card,
    onSurface = UkkeraLightTokens.text.primary,
    surfaceVariant = UkkeraLightTokens.surface.sunken,
    onSurfaceVariant = UkkeraLightTokens.text.secondary,
    surfaceTint = Color.Transparent,
    inverseSurface = UkkeraLightTokens.brand.ink,
    inverseOnSurface = UkkeraLightTokens.text.inverse,
    inversePrimary = UkkeraLightTokens.brand.primary,
    outline = UkkeraLightTokens.border.input,
    outlineVariant = UkkeraLightTokens.border.default,
    error = UkkeraLightTokens.status.danger.action,
    onError = UkkeraLightTokens.status.danger.on,
    errorContainer = UkkeraLightTokens.status.danger.surface,
    onErrorContainer = UkkeraLightTokens.status.danger.text,
    scrim = UkkeraLightTokens.surface.scrim,
    surfaceBright = UkkeraLightTokens.surface.card,
    surfaceDim = UkkeraLightTokens.border.default,
    surfaceContainerLowest = UkkeraLightTokens.surface.card,
    surfaceContainerLow = UkkeraLightTokens.surface.page,
    surfaceContainer = UkkeraLightTokens.surface.sunken,
    surfaceContainerHigh = UkkeraLightTokens.surface.hover,
    surfaceContainerHighest = UkkeraLightTokens.brand.container,
)

private val PosDarkColorScheme = darkColorScheme(
    primary = UkkeraDarkTokens.brand.action,
    onPrimary = UkkeraDarkTokens.brand.actionOn,
    primaryContainer = UkkeraDarkTokens.brand.container,
    onPrimaryContainer = UkkeraDarkTokens.brand.onContainer,
    secondary = UkkeraDarkTokens.status.success.main,
    onSecondary = UkkeraDarkTokens.text.onBrand,
    secondaryContainer = UkkeraDarkTokens.status.success.surface,
    onSecondaryContainer = UkkeraDarkTokens.status.success.text,
    tertiary = UkkeraDarkTokens.brand.primaryDeep,
    onTertiary = UkkeraDarkTokens.text.inverse,
    tertiaryContainer = UkkeraDarkTokens.status.info.surface,
    onTertiaryContainer = UkkeraDarkTokens.status.info.text,
    background = UkkeraDarkTokens.surface.page,
    onBackground = UkkeraDarkTokens.text.primary,
    surface = UkkeraDarkTokens.surface.card,
    onSurface = UkkeraDarkTokens.text.primary,
    surfaceVariant = UkkeraDarkTokens.surface.sunken,
    onSurfaceVariant = UkkeraDarkTokens.text.secondary,
    surfaceTint = Color.Transparent,
    inverseSurface = UkkeraDarkTokens.brand.ink,
    inverseOnSurface = UkkeraDarkTokens.text.inverse,
    inversePrimary = UkkeraDarkTokens.brand.primary,
    outline = UkkeraDarkTokens.border.input,
    outlineVariant = UkkeraDarkTokens.border.default,
    error = UkkeraDarkTokens.status.danger.action,
    onError = UkkeraDarkTokens.status.danger.on,
    errorContainer = UkkeraDarkTokens.status.danger.surface,
    onErrorContainer = UkkeraDarkTokens.status.danger.text,
    scrim = UkkeraDarkTokens.surface.scrim,
    surfaceBright = UkkeraDarkTokens.surface.raised,
    surfaceDim = UkkeraDarkTokens.surface.page,
    surfaceContainerLowest = UkkeraDarkTokens.surface.page,
    surfaceContainerLow = UkkeraDarkTokens.surface.card,
    surfaceContainer = UkkeraDarkTokens.surface.sunken,
    surfaceContainerHigh = UkkeraDarkTokens.surface.hover,
    surfaceContainerHighest = UkkeraDarkTokens.brand.container,
)

private val PosEnglishTypography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.5.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.25.sp),
)

// Generous line heights prevent Arabic diacritic/descender clipping across Linux, Windows, macOS, Android, and iOS.
internal fun posArabicTypography(fontFamily: FontFamily?): Typography {
    val base = Typography(
        displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold),
        headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
        headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold),
        titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 25.sp, fontWeight = FontWeight.Normal),
        bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
        labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
        labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    )
    if (fontFamily == null) return base
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily),
    )
}

internal val PosArabicTypography: Typography = posArabicTypography(fontFamily = null)

@Composable
public fun rememberPosArabicFontFamily(): FontFamily {
    val regular = Font(Res.font.noto_sans_arabic_regular, weight = FontWeight.Normal)
    val medium = Font(Res.font.noto_sans_arabic_medium, weight = FontWeight.Medium)
    val semiBold = Font(Res.font.noto_sans_arabic_semibold, weight = FontWeight.SemiBold)
    val bold = Font(Res.font.noto_sans_arabic_bold, weight = FontWeight.Bold)
    return remember(regular, medium, semiBold, bold) {
        FontFamily(regular, medium, semiBold, bold)
    }
}

private val PosShapes = Shapes(
    extraSmall = RoundedCornerShape(UkkeraLightTokens.radius.sm),
    small = RoundedCornerShape(UkkeraLightTokens.radius.lg),
    medium = RoundedCornerShape(UkkeraLightTokens.radius.xl),
    large = RoundedCornerShape(UkkeraLightTokens.radius.xxl),
    extraLarge = RoundedCornerShape(20.dp),
)

public val LocalPosArabicFontFamily: ProvidableCompositionLocal<FontFamily?> = staticCompositionLocalOf { null }

@Composable
public fun PosTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val arabicFontFamily = rememberPosArabicFontFamily()
    val typography = if (LocalAppLanguage.current == AppLanguage.ARABIC) {
        remember(arabicFontFamily) { posArabicTypography(arabicFontFamily) }
    } else {
        PosEnglishTypography
    }
    val tokens = if (darkTheme) UkkeraDarkTokens else UkkeraLightTokens
    val colorScheme = if (darkTheme) PosDarkColorScheme else PosColorScheme
    CompositionLocalProvider(
        LocalUkkeraTokens provides tokens,
        LocalPosArabicFontFamily provides arabicFontFamily,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = PosShapes,
            content = content,
        )
    }
}
