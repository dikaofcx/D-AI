package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.security.ThemeMode

private val DaiDarkColorScheme = darkColorScheme(
    primary = DaiCyan,
    onPrimary = Color(0xFF041826),
    primaryContainer = Color(0xFF0C314D),
    onPrimaryContainer = Color(0xFFC8EEFF),
    secondary = DaiIndigo,
    onSecondary = Color(0xFF0F1033),
    secondaryContainer = Color(0xFF232758),
    onSecondaryContainer = Color(0xFFE0E2FF),
    tertiary = DaiEmerald,
    onTertiary = Color(0xFF02291C),
    background = ObsidianBg,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF1B273B),
    error = DaiCoralRed,
    onError = Color(0xFF2B0707),
    errorContainer = Color(0xFF47151A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val DaiLightColorScheme = lightColorScheme(
    primary = DaiCyanDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F2FE),
    onPrimaryContainer = Color(0xFF042D47),
    secondary = DaiIndigoDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3E5FF),
    onSecondaryContainer = Color(0xFF191C5E),
    tertiary = DaiEmeraldDark,
    onTertiary = Color.White,
    background = AlabasterBg,
    onBackground = AlabasterTextPrimary,
    surface = AlabasterSurface,
    onSurface = AlabasterTextPrimary,
    surfaceVariant = AlabasterSurfaceElevated,
    onSurfaceVariant = AlabasterTextMuted,
    surfaceContainerLow = AlabasterSurface,
    surfaceContainer = AlabasterSurfaceElevated,
    surfaceContainerHigh = AlabasterSurfaceHighest,
    outline = AlabasterOutline,
    outlineVariant = Color(0xFFE2EAF4),
    error = DaiCrimson,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val DaiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun DaiTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (isDark) DaiDarkColorScheme else DaiLightColorScheme,
        typography = DaiTypography,
        shapes = DaiShapes,
        content = content
    )
}
