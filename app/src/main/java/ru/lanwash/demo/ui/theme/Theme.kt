package ru.lanwash.demo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.sp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.ThemeMode

private val Brand = Color(0xFF2364E4)

data class ExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val warning: Color,
    val onWarning: Color,
)

val LocalExtendedColors = compositionLocalOf {
    ExtendedColors(success = Color(0xFF187647), onSuccess = Color.White, warning = Color(0xFF9B630E), onWarning = Color.White)
}

val MaterialTheme.extendedColors: ExtendedColors
    @Composable get() = LocalExtendedColors.current

private val LightExtended = ExtendedColors(
    success = Color(0xFF187647), onSuccess = Color.White,
    warning = Color(0xFF9B630E), onWarning = Color.White,
)
private val DarkExtended = ExtendedColors(
    success = Color(0xFF7DD5A7), onSuccess = Color(0xFF0C241A),
    warning = Color(0xFFF0C57F), onWarning = Color(0xFF2E1F08),
)
@OptIn(ExperimentalTextApi::class)
private val Manrope = FontFamily(
    Font(R.font.manrope, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.manrope, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.manrope, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.manrope, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.manrope, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
)
private val Light = lightColorScheme(
    primary = Brand, onPrimary = Color.White, primaryContainer = Color(0xFFEAF0FC),
    onPrimaryContainer = Color(0xFF1C4BAB), secondary = Color(0xFF50617A),
    secondaryContainer = Color(0xFFEEF1F5), onSecondaryContainer = Color(0xFF334155),
    background = Color(0xFFF5F6F8), onBackground = Color(0xFF172033),
    surface = Color.White, onSurface = Color(0xFF172033),
    surfaceVariant = Color(0xFFEEF1F5), onSurfaceVariant = Color(0xFF6C7789),
    surfaceContainer = Color(0xFFF2F4F7), surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFEDF0F5),
    outline = Color(0xFFC7CFDB), outlineVariant = Color(0xFFE1E6ED),
    error = Color(0xFFBA3B3B), errorContainer = Color(0xFFFCECEC),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8AAFFF), onPrimary = Color(0xFF092E78),
    primaryContainer = Color(0xFF18335D), onPrimaryContainer = Color(0xFFBDD2FF),
    secondary = Color(0xFFAFBED4), secondaryContainer = Color(0xFF263144),
    onSecondaryContainer = Color(0xFFD8E1EF),
    background = Color(0xFF0F1725), onBackground = Color(0xFFE8EDF5),
    surface = Color(0xFF182232), onSurface = Color(0xFFE8EDF5),
    surfaceVariant = Color(0xFF222F42), onSurfaceVariant = Color(0xFF9CAABD),
    surfaceContainer = Color(0xFF1C2738), surfaceContainerLow = Color(0xFF182232),
    surfaceContainerHigh = Color(0xFF263347),
    outline = Color(0xFF536176), outlineVariant = Color(0xFF2E3B4F),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF512A2A),
)
private fun style(size: Int, weight: FontWeight, line: Int = size + 7) =
    TextStyle(fontFamily = Manrope, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp)
private val Type = Typography(
    displayLarge = style(40, FontWeight.ExtraBold, 48),
    displayMedium = style(34, FontWeight.Bold, 42), displaySmall = style(30, FontWeight.Bold, 38),
    headlineLarge = style(28, FontWeight.Bold, 36), headlineMedium = style(25, FontWeight.Bold, 33),
    headlineSmall = style(23, FontWeight.Bold, 31),
    titleLarge = style(21, FontWeight.Bold, 28), titleMedium = style(16, FontWeight.Bold, 23),
    titleSmall = style(14, FontWeight.SemiBold, 21),
    bodyLarge = style(16, FontWeight.Normal, 24), bodyMedium = style(14, FontWeight.Medium, 21),
    bodySmall = style(12, FontWeight.Normal, 18),
    labelLarge = style(14, FontWeight.Bold, 20), labelMedium = style(12, FontWeight.SemiBold, 18),
    labelSmall = style(10, FontWeight.SemiBold, 15),
)
@Composable
fun LanWashTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    CompositionLocalProvider(LocalExtendedColors provides if (dark) DarkExtended else LightExtended) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
    }
}
