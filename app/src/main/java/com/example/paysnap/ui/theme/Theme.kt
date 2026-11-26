package com.example.paysnap.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class PaySnapSemanticColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val aiAccent: Color,
    val onAiAccent: Color,
    val aiContainer: Color,
    val onAiContainer: Color
)

private val LightPaySnapColors = PaySnapSemanticColors(
    success = Emerald700,
    successContainer = Emerald50,
    onSuccessContainer = Emerald700,
    warning = Amber700,
    warningContainer = Amber50,
    onWarningContainer = Amber700,
    aiAccent = Violet700,
    onAiAccent = Color.White,
    aiContainer = Violet50,
    onAiContainer = Violet700
)

private val DarkPaySnapColors = PaySnapSemanticColors(
    success = Emerald400,
    successContainer = Emerald950,
    onSuccessContainer = Emerald300,
    warning = Amber400,
    warningContainer = Amber950,
    onWarningContainer = Amber300,
    aiAccent = Violet400,
    onAiAccent = Slate900,
    aiContainer = Violet950,
    onAiContainer = Violet200
)

val LocalPaySnapColors = staticCompositionLocalOf { LightPaySnapColors }

val MaterialTheme.paySnapColors: PaySnapSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalPaySnapColors.current

private val LightColorScheme = lightColorScheme(
    primary = Indigo600,
    onPrimary = Color.White,
    primaryContainer = Indigo50,
    onPrimaryContainer = Indigo700,
    secondary = Slate700,
    onSecondary = Color.White,
    secondaryContainer = Slate100,
    onSecondaryContainer = Slate900,
    tertiary = Violet700,
    onTertiary = Color.White,
    tertiaryContainer = Violet50,
    onTertiaryContainer = Violet700,
    background = Slate50,
    onBackground = Slate900,
    surface = Color.White,
    onSurface = Slate900,
    surfaceVariant = Slate100,
    onSurfaceVariant = Slate600,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Slate50,
    surfaceContainer = Slate100,
    surfaceContainerHigh = Slate200,
    surfaceContainerHighest = Slate200,
    outline = Slate400,
    outlineVariant = Slate200,
    error = Rose700,
    errorContainer = Rose50,
    onError = Color.White,
    onErrorContainer = Rose700
)

private val DarkColorScheme = darkColorScheme(
    primary = Indigo400,
    onPrimary = Slate900,
    primaryContainer = Indigo700,
    onPrimaryContainer = Indigo50,
    secondary = Slate400,
    onSecondary = Slate900,
    secondaryContainer = Slate800,
    onSecondaryContainer = Slate100,
    tertiary = Violet400,
    onTertiary = Slate900,
    tertiaryContainer = Violet950,
    onTertiaryContainer = Violet200,
    background = Slate900,
    onBackground = Slate50,
    surface = Slate800,
    onSurface = Slate50,
    surfaceVariant = Slate700,
    onSurfaceVariant = Slate300,
    surfaceContainerLowest = Slate900,
    surfaceContainerLow = Slate800,
    surfaceContainer = Slate800,
    surfaceContainerHigh = Slate700,
    surfaceContainerHighest = Slate700,
    outline = Slate500,
    outlineVariant = Slate700,
    error = Rose400,
    errorContainer = Rose950,
    onError = Slate900,
    onErrorContainer = Rose200
)

@Composable
fun PaySnapTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Kendi özel fintech paletimizi korumak için varsayılan false
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkPaySnapColors else LightPaySnapColors

    CompositionLocalProvider(LocalPaySnapColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
