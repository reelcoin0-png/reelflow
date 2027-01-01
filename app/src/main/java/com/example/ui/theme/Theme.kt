package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

@Immutable
data class GlassTokens(
    val isDark: Boolean,
    val cardFill: Color,
    val cardElevatedFill: Color,
    val cardBorder: Color,
    val cardBorderStrong: Color,
    val subtleText: Color,
    val connected: Color,
    val connectedBg: Color,
    val warning: Color,
    val warningBg: Color,
    val error: Color,
    val errorBg: Color
)

private val DarkGlassTokens = GlassTokens(
    isDark = true,
    cardFill = ObsidianGlassFill,
    cardElevatedFill = ObsidianGlassElevated,
    cardBorder = ObsidianGlassBorder,
    cardBorderStrong = ObsidianGlassBorderStrong,
    subtleText = ObsidianInkTertiary,
    connected = StatusConnectedDark,
    connectedBg = StatusConnectedContainerDark,
    warning = StatusWarningDark,
    warningBg = StatusWarningContainerDark,
    error = StatusErrorDark,
    errorBg = StatusErrorContainerDark
)

private val LightGlassTokens = GlassTokens(
    isDark = false,
    cardFill = PearlGlassFill,
    cardElevatedFill = PearlGlassElevated,
    cardBorder = PearlGlassBorder,
    cardBorderStrong = PearlGlassBorderStrong,
    subtleText = PearlInkTertiary,
    connected = StatusConnected,
    connectedBg = StatusConnectedContainerLight,
    warning = StatusWarning,
    warningBg = StatusWarningContainerLight,
    error = StatusError,
    errorBg = StatusErrorContainerLight
)

val LocalGlassTokens = staticCompositionLocalOf { LightGlassTokens }

private val DarkColorScheme = darkColorScheme(
    primary = ObsidianInkPrimary,
    onPrimary = ObsidianBg,
    primaryContainer = ObsidianSurfaceVariant,
    onPrimaryContainer = ObsidianInkPrimary,
    secondary = ObsidianInkSecondary,
    onSecondary = ObsidianBg,
    secondaryContainer = Color(0xFF27272A),
    onSecondaryContainer = ObsidianInkPrimary,
    tertiary = Color(0xFFD4D4D8),
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = ObsidianInkPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianInkPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianInkSecondary,
    outline = Color(0xFF3F3F46),
    outlineVariant = Color(0xFF27272A),
    error = StatusErrorDark,
    onError = Color.White,
    errorContainer = StatusErrorContainerDark,
    onErrorContainer = StatusErrorDark
)

private val LightColorScheme = lightColorScheme(
    primary = PearlInkPrimary,
    onPrimary = PearlSurface,
    primaryContainer = PearlSurfaceVariant,
    onPrimaryContainer = PearlInkPrimary,
    secondary = PearlInkSecondary,
    onSecondary = PearlSurface,
    secondaryContainer = Color(0xFFE4E4E7),
    onSecondaryContainer = PearlInkPrimary,
    tertiary = Color(0xFF3F3F46),
    onTertiary = PearlSurface,
    background = PearlBg,
    onBackground = PearlInkPrimary,
    surface = PearlSurface,
    onSurface = PearlInkPrimary,
    surfaceVariant = PearlSurfaceVariant,
    onSurfaceVariant = PearlInkSecondary,
    outline = Color(0xFFD4D4D8),
    outlineVariant = Color(0xFFE4E4E7),
    error = StatusError,
    onError = Color.White,
    errorContainer = StatusErrorContainerLight,
    onErrorContainer = StatusError
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun ReelsFlowTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val glassTokens = if (darkTheme) DarkGlassTokens else LightGlassTokens

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalGlassTokens provides glassTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
