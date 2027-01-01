package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class EfisGlassColors(
    val isDark: Boolean,
    val canvasStart: Color,
    val canvasEnd: Color,
    val glassFill: Color,
    val glassFillElevated: Color,
    val glassFillFloating: Color,
    val glassFillWarm: Color,
    val glassBorderTop: Color,
    val glassBorderMid: Color,
    val glassBorderBottom: Color,
    val bronzeBorder: Color,
    val innerSheen: Color,
    val ambientGlow: Color,
    val secondaryGlow: Color,
    val espressoGlow: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textSubtle: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val cyan: Color,
    val cyanSoft: Color,
    val bronze: Color,
    val bronzeSoft: Color,
    val live: Color,
    val liveSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color
)

private val DarkGlassColors = EfisGlassColors(
    isDark = true,
    canvasStart = PitchBlack,
    canvasEnd = CharcoalBase,
    glassFill = GlassDarkSurface,
    glassFillElevated = GlassDarkElevated,
    glassFillFloating = GlassDarkFloating,
    glassFillWarm = DarkBrownSurface,
    glassBorderTop = GlassDarkBorderTop,
    glassBorderMid = GlassDarkBorderMid,
    glassBorderBottom = GlassDarkBorderBottom,
    bronzeBorder = DarkBrownRim,
    innerSheen = GlassDarkInnerSheen,
    ambientGlow = Color(0x14FFFFFF),
    secondaryGlow = Color(0x0800E5FF),
    espressoGlow = EspressoGlow,
    divider = Color(0x1AFFFFFF),
    textPrimary = TextSoftWhite,
    textSecondary = TextCoolGrey,
    textSubtle = TextSubtleSlate,
    accent = ElectricCyan,
    accentSoft = ElectricCyanSoft,
    onAccent = PitchBlack,
    cyan = DeepAqua,
    cyanSoft = DeepAquaSoft,
    bronze = WarmBronze,
    bronzeSoft = WarmBronzeSoft,
    live = LiveEmerald,
    liveSoft = LiveEmeraldSoft,
    warning = WarnAmber,
    warningSoft = WarnAmberSoft,
    danger = DangerRed,
    dangerSoft = DangerRedSoft
)

private val LightGlassColors = EfisGlassColors(
    isDark = false,
    canvasStart = PlatinumCanvas,
    canvasEnd = Color(0xFFE3EAE8),
    glassFill = GlassLightSurface,
    glassFillElevated = GlassLightElevated,
    glassFillFloating = GlassLightFloating,
    glassFillWarm = Color(0xE8F6EFE9),
    glassBorderTop = GlassLightBorderTop,
    glassBorderMid = Color(0x66FFFFFF),
    glassBorderBottom = Color(0x1A061014),
    bronzeBorder = Color(0x288A5633),
    innerSheen = GlassLightInnerSheen,
    ambientGlow = Color(0x38FFFFFF),
    secondaryGlow = Color(0x0800839A),
    espressoGlow = Color(0x0E8A5633),
    divider = Color(0x1A061014),
    textPrimary = TextInk,
    textSecondary = TextMutedLight,
    textSubtle = TextSubtleLight,
    accent = DeepCyanLight,
    accentSoft = Color(0x1800839A),
    onAccent = Color.White,
    cyan = DeepAquaLight,
    cyanSoft = Color(0x14006D80),
    bronze = BronzeLight,
    bronzeSoft = BronzeSoftLight,
    live = Color(0xFF0E8A55),
    liveSoft = Color(0x1A0E8A55),
    warning = Color(0xFFB77400),
    warningSoft = Color(0x1AB77400),
    danger = Color(0xFFC23B3B),
    dangerSoft = Color(0x1AC23B3B)
)

val LocalEfisGlass = staticCompositionLocalOf { DarkGlassColors }
val LocalEfisReducedEffects = staticCompositionLocalOf { false }

private val DarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = PitchBlack,
    primaryContainer = ElectricCyanSoft,
    onPrimaryContainer = ElectricCyanBright,
    secondary = WarmBronze,
    onSecondary = PitchBlack,
    tertiary = LiveEmerald,
    onTertiary = PitchBlack,
    background = PitchBlack,
    onBackground = TextSoftWhite,
    surface = CharcoalBase,
    onSurface = TextSoftWhite,
    surfaceVariant = EspressoDeep,
    onSurfaceVariant = TextCoolGrey,
    outline = Color(0x2EFFFFFF),
    error = DangerRed,
    onError = TextSoftWhite
)

private val LightColorScheme = lightColorScheme(
    primary = DeepCyanLight,
    onPrimary = Color.White,
    primaryContainer = Color(0x2000839A),
    onPrimaryContainer = DeepCyanLight,
    secondary = BronzeLight,
    onSecondary = Color.White,
    tertiary = Color(0xFF0E8A55),
    onTertiary = Color.White,
    background = PlatinumCanvas,
    onBackground = TextInk,
    surface = PlatinumSurface,
    onSurface = TextInk,
    surfaceVariant = Color(0xFFEDE4DC),
    onSurfaceVariant = TextMutedLight,
    outline = Color(0x2A006B7D),
    error = Color(0xFFC23B3B),
    onError = Color.White
)

private val EfisShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun EfisTheme(
    darkTheme: Boolean = true,
    reducedEffects: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColorScheme else LightColorScheme
    val glass = if (darkTheme) DarkGlassColors else LightGlassColors

    CompositionLocalProvider(
        LocalEfisGlass provides glass,
        LocalEfisReducedEffects provides reducedEffects
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = Typography,
            shapes = EfisShapes,
            content = content
        )
    }
}
