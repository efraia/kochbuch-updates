package de.bison.kochbuch.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.bison.kochbuch.data.ThemeMode

val Terracotta = Color(0xFFB4532A)

private val LightColors = lightColorScheme(
    primary = Terracotta, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3D6), onPrimaryContainer = Color(0xFF3A1300),
    secondary = Color(0xFF5E6B3A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6EDCB), onSecondaryContainer = Color(0xFF1B2200),
    tertiary = Color(0xFF2F6B5A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCFEDE2), onTertiaryContainer = Color(0xFF002118),
    background = Color(0xFFFAF7F4), onBackground = Color(0xFF1F1B18),
    surface = Color(0xFFFAF7F4), onSurface = Color(0xFF1F1B18),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F1EC),
    surfaceContainer = Color(0xFFF1EBE5), surfaceContainerHigh = Color(0xFFEBE4DE),
    surfaceContainerHighest = Color(0xFFE4DCD5),
    onSurfaceVariant = Color(0xFF5C514B), outline = Color(0xFF8C7F78), outlineVariant = Color(0xFFE2D8D1),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB693), onPrimary = Color(0xFF561F00),
    primaryContainer = Color(0xFF7A3311), onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = Color(0xFFC6D2A0), onSecondary = Color(0xFF2F3810),
    secondaryContainer = Color(0xFF3B4520), onSecondaryContainer = Color(0xFFE2EBBF),
    tertiary = Color(0xFF9FD3C1), onTertiary = Color(0xFF00382C),
    tertiaryContainer = Color(0xFF1C4A3D), onTertiaryContainer = Color(0xFFCFEDE2),
    background = Color(0xFF151210), onBackground = Color(0xFFEDE3DD),
    surface = Color(0xFF151210), onSurface = Color(0xFFEDE3DD),
    surfaceContainerLowest = Color(0xFF100D0B), surfaceContainerLow = Color(0xFF1D1916),
    surfaceContainer = Color(0xFF221D1A), surfaceContainerHigh = Color(0xFF2C2622),
    surfaceContainerHighest = Color(0xFF37302C),
    onSurfaceVariant = Color(0xFFD3C5BD), outline = Color(0xFF9C8E86), outlineVariant = Color(0xFF3B3430),
)

/** Tatsächlich aktiver Modus (System oder in den Einstellungen fest gewählt). */
val LocalDarkTheme = staticCompositionLocalOf { false }

/** Karten heben sich im hellen Design weiß vom warmen Hintergrund ab. */
val cardColor @Composable get() =
    if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerLowest

/** Farben für Statusanzeigen, die in beiden Themes lesbar sind. */
object StatusColors {
    val ok @Composable get() = if (LocalDarkTheme.current) Color(0xFF8BD6A0) else Color(0xFF1E7A3C)
    val warn @Composable get() = if (LocalDarkTheme.current) Color(0xFFFFC66B) else Color(0xFF9A5B00)
    val bad @Composable get() = MaterialTheme.colorScheme.error
}

private fun typography(font: FontFamily?): Typography {
    val base = Typography()
    fun TextStyle.f(weight: FontWeight? = null, size: Int? = null, spacing: Double? = null) = copy(
        fontFamily = font ?: fontFamily,
        fontWeight = weight ?: fontWeight,
        fontSize = size?.sp ?: fontSize,
        letterSpacing = spacing?.em ?: letterSpacing,
    )
    return Typography(
        displayLarge = base.displayLarge.f(FontWeight.Bold, spacing = -0.02),
        displayMedium = base.displayMedium.f(FontWeight.Bold, spacing = -0.02),
        displaySmall = base.displaySmall.f(FontWeight.Bold, 38, -0.02),
        headlineLarge = base.headlineLarge.f(FontWeight.Bold, spacing = -0.015),
        headlineMedium = base.headlineMedium.f(FontWeight.Bold, 28, -0.015),
        headlineSmall = base.headlineSmall.f(FontWeight.SemiBold, spacing = -0.01),
        titleLarge = base.titleLarge.f(FontWeight.SemiBold, spacing = -0.01),
        titleMedium = base.titleMedium.f(FontWeight.SemiBold),
        titleSmall = base.titleSmall.f(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.f(spacing = 0.0),
        bodyMedium = base.bodyMedium.f(spacing = 0.0),
        bodySmall = base.bodySmall.f(spacing = 0.0),
        labelLarge = base.labelLarge.f(FontWeight.SemiBold),
        labelMedium = base.labelMedium.f(FontWeight.Medium),
        labelSmall = base.labelSmall.f(FontWeight.Medium),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

/**
 * Material-3-Theme: Hell/Dunkel nach [mode], auf Android 12+ wahlweise Material-You-Farben
 * aus dem Hintergrundbild ([dynamic]); Terrakotta bleibt als Rückfall (Desktop, ältere Geräte).
 */
@Composable
fun KochbuchTheme(
    font: FontFamily?,
    mode: ThemeMode = ThemeMode.SYSTEM,
    dynamic: ((Boolean) -> ColorScheme?)? = null,
    onDarkChanged: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.HELL -> false
        ThemeMode.DUNKEL -> true
    }
    SideEffect { onDarkChanged(dark) }
    val scheme = dynamic?.invoke(dark) ?: if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = scheme, typography = typography(font), shapes = AppShapes, content = content)
    }
}
