package ai.dika.dai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.dika.dai.data.prefs.ThemeMode

private val Accent = Color(0xFF5B6CFF)
private val AccentDeep = Color(0xFF3F4CD9)
private val Mint = Color(0xFF3DD6A3)
private val Rose = Color(0xFFFF7A8A)
private val Amber = Color(0xFFF5B547)

val LocalReducedMotion = staticCompositionLocalOf { false }

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF232743),
    onPrimaryContainer = Color(0xFFDDE1FF),
    secondary = Mint,
    onSecondary = Color(0xFF05231A),
    tertiary = Amber,
    background = Color(0xFF0B0B0D),
    onBackground = Color(0xFFF2F3F7),
    surface = Color(0xFF121216),
    onSurface = Color(0xFFF2F3F7),
    surfaceVariant = Color(0xFF1B1C22),
    onSurfaceVariant = Color(0xFF9FA2B0),
    outline = Color(0xFF2C2E37),
    error = Rose,
    onError = Color(0xFF24070B),
)

private val LightColors = lightColorScheme(
    primary = AccentDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7E9FF),
    onPrimaryContainer = Color(0xFF18206B),
    secondary = Color(0xFF0F8A66),
    onSecondary = Color.White,
    tertiary = Color(0xFF9A6100),
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF101116),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101116),
    surfaceVariant = Color(0xFFEDEEF3),
    onSurfaceVariant = Color(0xFF5B5F6E),
    outline = Color(0xFFD9DBE4),
    error = Color(0xFFC32B45),
    onError = Color.White,
)

private val DaiTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun DAITheme(
    themeMode: ThemeMode = ThemeMode.System,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val colors = if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(colorScheme = colors, typography = DaiTypography, content = content)
    }
}

val CardCorner = 22.dp
val ScreenPadding = 20.dp
