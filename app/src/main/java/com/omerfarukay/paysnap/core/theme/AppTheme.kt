package com.omerfarukay.paysnap.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.util.Locale

enum class AppThemeMode(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): AppThemeMode = when (key?.lowercase(Locale.ROOT)) {
            "light" -> LIGHT
            "dark" -> DARK
            else -> SYSTEM
        }
    }
}

@Immutable
data class DenkExtendedColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val positiveFg: Color,
    val positiveBg: Color,
    val negativeFg: Color,
    val negativeBg: Color,
    val settledFg: Color,
    val settledBg: Color,
    val warningFg: Color,
    val warningBg: Color,
    val aiFg: Color,
    val aiBg: Color,
)

private val LightExtendedColors = DenkExtendedColors(
    isDark = false,
    bg = AppColors.LightBg,
    surface = AppColors.LightSurface,
    surfaceSubtle = AppColors.LightSurfaceSubtle,
    border = AppColors.LightBorder,
    borderSubtle = AppColors.LightBorderSubtle,
    textPrimary = AppColors.LightTextPrimary,
    textSecondary = AppColors.LightTextSecondary,
    textTertiary = AppColors.LightTextTertiary,
    positiveFg = AppColors.Positive,
    positiveBg = AppColors.PositiveLight,
    negativeFg = AppColors.Negative,
    negativeBg = AppColors.NegativeLight,
    settledFg = AppColors.Settled,
    settledBg = AppColors.SettledLight,
    warningFg = AppColors.WarningFgLight,
    warningBg = AppColors.WarningBgLight,
    aiFg = AppColors.AiFgLight,
    aiBg = AppColors.AiBgLight,
)

private val DarkExtendedColors = DenkExtendedColors(
    isDark = true,
    bg = AppColors.DarkBg,
    surface = AppColors.DarkSurface,
    surfaceSubtle = AppColors.DarkSurfaceSubtle,
    border = AppColors.DarkBorder,
    borderSubtle = AppColors.DarkBorderSubtle,
    textPrimary = AppColors.DarkTextPrimary,
    textSecondary = AppColors.DarkTextSecondary,
    textTertiary = AppColors.DarkTextTertiary,
    positiveFg = AppColors.PositiveBright,
    positiveBg = AppColors.PositiveDark,
    negativeFg = AppColors.NegativeBright,
    negativeBg = AppColors.NegativeDark,
    settledFg = AppColors.SettledDarkFg,
    settledBg = AppColors.SettledDark,
    warningFg = AppColors.WarningFgDark,
    warningBg = AppColors.WarningBgDark,
    aiFg = AppColors.AiFgDark,
    aiBg = AppColors.AiBgDark,
)

val LocalDenkColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = AppColors.Primary700,
    onPrimary = Color.White,
    primaryContainer = AppColors.Primary50,
    onPrimaryContainer = AppColors.Primary900,
    secondary = AppColors.Primary600,
    onSecondary = Color.White,
    secondaryContainer = AppColors.Primary50,
    onSecondaryContainer = AppColors.Primary700,
    background = AppColors.LightBg,
    onBackground = AppColors.LightTextPrimary,
    surface = AppColors.LightSurface,
    onSurface = AppColors.LightTextPrimary,
    surfaceVariant = AppColors.LightSurfaceSubtle,
    onSurfaceVariant = AppColors.LightTextSecondary,
    surfaceContainerLowest = AppColors.LightSurface,
    surfaceContainerLow = AppColors.LightBg,
    surfaceContainer = AppColors.LightSurfaceSubtle,
    surfaceContainerHigh = AppColors.LightSurfaceSubtle,
    surfaceContainerHighest = AppColors.LightSurfaceSubtle,
    error = AppColors.Negative,
    onError = Color.White,
    outline = AppColors.LightBorder,
    outlineVariant = AppColors.LightBorderSubtle,
    scrim = Color.Black,
)

private val DarkColorScheme = darkColorScheme(
    primary = AppColors.Primary500,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF134E4A),
    onPrimaryContainer = AppColors.Primary100,
    secondary = AppColors.Primary500,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF134E4A),
    onSecondaryContainer = AppColors.Primary500,
    background = AppColors.DarkBg,
    onBackground = AppColors.DarkTextPrimary,
    surface = AppColors.DarkSurface,
    onSurface = AppColors.DarkTextPrimary,
    surfaceVariant = AppColors.DarkSurfaceSubtle,
    onSurfaceVariant = AppColors.DarkTextSecondary,
    surfaceContainerLowest = AppColors.DarkBg,
    surfaceContainerLow = AppColors.DarkSurface,
    surfaceContainer = AppColors.DarkSurfaceSubtle,
    surfaceContainerHigh = AppColors.DarkSurfaceSubtle,
    surfaceContainerHighest = AppColors.DarkSurfaceSubtle,
    error = AppColors.NegativeBright,
    onError = Color(0xFF450A0A),
    outline = AppColors.DarkBorder,
    outlineVariant = AppColors.DarkBorderSubtle,
    scrim = Color.Black,
)

private val DenkMaterialTypography = Typography(
    displaySmall = AppTypography.Display,
    headlineMedium = AppTypography.H1,
    headlineSmall = AppTypography.H2,
    titleLarge = AppTypography.AppBarTitle,
    titleMedium = AppTypography.H3,
    bodyLarge = AppTypography.BodyLarge,
    bodyMedium = AppTypography.BodyMedium,
    bodySmall = AppTypography.BodySmall,
    labelLarge = AppTypography.Button,
    labelMedium = AppTypography.LabelMedium,
    labelSmall = AppTypography.LabelSmall,
)

private val DenkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun DenkTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val extendedColors = if (isDark) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalDenkColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DenkMaterialTypography,
            shapes = DenkShapes,
            content = content,
        )
    }
}

object DenkThemeTokens {
    val colors: DenkExtendedColors
        @Composable
        get() = LocalDenkColors.current
}
