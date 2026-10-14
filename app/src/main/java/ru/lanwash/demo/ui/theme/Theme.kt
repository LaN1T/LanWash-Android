package ru.lanwash.demo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.ThemeMode

/** Фирменный синий LanWash. Используется для героя, пинов и иконки независимо от темы. */
val BrandBlue = Color(0xFF2364E4)

@Immutable
data class ExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val hero: Color,
    val onHero: Color,
    val dark: Boolean,
)

private val LightExtended = ExtendedColors(
    success = Color(0xFF187647), onSuccess = Color.White, successContainer = Color(0xFFE5F4EC),
    warning = Color(0xFF8A570F), onWarning = Color.White, warningContainer = Color(0xFFFBF0DF),
    hero = BrandBlue, onHero = Color.White, dark = false,
)
private val DarkExtended = ExtendedColors(
    success = Color(0xFF7DD5A7), onSuccess = Color(0xFF0C241A), successContainer = Color(0xFF16352A),
    warning = Color(0xFFF0C57F), onWarning = Color(0xFF2E1F08), warningContainer = Color(0xFF3A2C17),
    hero = BrandBlue, onHero = Color.White, dark = true,
)

val LocalExtendedColors = compositionLocalOf { LightExtended }

val MaterialTheme.extendedColors: ExtendedColors
    @Composable get() = LocalExtendedColors.current

@OptIn(ExperimentalTextApi::class)
val Manrope = FontFamily(
    Font(R.font.manrope, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.manrope, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.manrope, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.manrope, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.manrope, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
)

private val Light = lightColorScheme(
    primary = BrandBlue, onPrimary = Color.White,
    primaryContainer = Color(0xFFE6EEFD), onPrimaryContainer = Color(0xFF1B47A6),
    secondary = Color(0xFF50617A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDF0F5), onSecondaryContainer = Color(0xFF2D3A50),
    tertiary = Color(0xFF187647), onTertiary = Color.White,
    background = Color(0xFFF5F6F8), onBackground = Color(0xFF172033),
    surface = Color.White, onSurface = Color(0xFF172033),
    surfaceVariant = Color(0xFFEDF0F5), onSurfaceVariant = Color(0xFF5B6678),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAFBFC),
    surfaceContainer = Color(0xFFF0F2F6), surfaceContainerHigh = Color(0xFFE9EDF3),
    surfaceContainerHighest = Color(0xFFE2E7EF),
    inverseSurface = Color(0xFF172033), inverseOnSurface = Color(0xFFF2F4F7), inversePrimary = Color(0xFF9DBBFF),
    outline = Color(0xFFC3CBD8), outlineVariant = Color(0xFFE3E8EF),
    error = Color(0xFFBA3B3B), onError = Color.White,
    errorContainer = Color(0xFFFCEBEB), onErrorContainer = Color(0xFF8C2A2A),
    scrim = Color(0xFF0B1220),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8AAFFF), onPrimary = Color(0xFF092E78),
    primaryContainer = Color(0xFF1A3563), onPrimaryContainer = Color(0xFFC9DAFF),
    secondary = Color(0xFFAFBED4), onSecondary = Color(0xFF1B2638),
    secondaryContainer = Color(0xFF263144), onSecondaryContainer = Color(0xFFD8E1EF),
    tertiary = Color(0xFF7DD5A7), onTertiary = Color(0xFF0C241A),
    background = Color(0xFF0F1725), onBackground = Color(0xFFE8EDF5),
    surface = Color(0xFF182232), onSurface = Color(0xFFE8EDF5),
    surfaceVariant = Color(0xFF222F42), onSurfaceVariant = Color(0xFFA3B0C3),
    surfaceContainerLowest = Color(0xFF0B1220), surfaceContainerLow = Color(0xFF141D2B),
    surfaceContainer = Color(0xFF1D2838), surfaceContainerHigh = Color(0xFF253247),
    surfaceContainerHighest = Color(0xFF2E3B50),
    inverseSurface = Color(0xFFE8EDF5), inverseOnSurface = Color(0xFF182232), inversePrimary = BrandBlue,
    outline = Color(0xFF55637A), outlineVariant = Color(0xFF2B384C),
    error = Color(0xFFFFB4AB), onError = Color(0xFF5C1A15),
    errorContainer = Color(0xFF4E2626), onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color.Black,
)

private fun style(size: Int, weight: FontWeight, line: Int, spacing: Double = 0.0) =
    TextStyle(fontFamily = Manrope, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = spacing.sp)

private val Type = Typography(
    displayLarge = style(44, FontWeight.ExtraBold, 52, -0.8),
    displayMedium = style(36, FontWeight.ExtraBold, 44, -0.6),
    displaySmall = style(30, FontWeight.ExtraBold, 38, -0.4),
    headlineLarge = style(28, FontWeight.ExtraBold, 36, -0.4),
    headlineMedium = style(24, FontWeight.ExtraBold, 32, -0.2),
    headlineSmall = style(21, FontWeight.Bold, 28),
    titleLarge = style(19, FontWeight.Bold, 26),
    titleMedium = style(16, FontWeight.Bold, 23),
    titleSmall = style(14, FontWeight.Bold, 20),
    bodyLarge = style(16, FontWeight.Medium, 24),
    bodyMedium = style(14, FontWeight.Medium, 21),
    bodySmall = style(13, FontWeight.Medium, 19),
    labelLarge = style(15, FontWeight.Bold, 20),
    labelMedium = style(13, FontWeight.SemiBold, 18),
    labelSmall = style(12, FontWeight.SemiBold, 16),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun isAppInDarkTheme(mode: ThemeMode): Boolean =
    mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && isSystemInDarkTheme())

@Composable
fun LanWashTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = isAppInDarkTheme(mode)
    CompositionLocalProvider(LocalExtendedColors provides if (dark) DarkExtended else LightExtended) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, shapes = AppShapes, content = content)
    }
}
