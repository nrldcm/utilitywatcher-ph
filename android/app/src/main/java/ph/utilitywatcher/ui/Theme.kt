package ph.utilitywatcher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Deep teal + warm orange on white, very soft grey-green panels. */
object Brand {
    val Teal = Color(0xFF0E6E7C)
    val TealDark = Color(0xFF0A5966)
    val Orange = Color(0xFFF9742E)
    /** Orange dark enough for small text (4.5:1) on white and on the pale orange chip. */
    val OrangeInk = Color(0xFFA33E08)
    val Ink = Color(0xFF14262B)
}

private val Light = lightColorScheme(
    primary = Brand.Teal, onPrimary = Color.White,
    primaryContainer = Color(0xFFDFF0F2), onPrimaryContainer = Color(0xFF0A4F5A),
    secondary = Brand.Orange, onSecondary = Brand.Ink,
    secondaryContainer = Color(0xFFFEEADD), onSecondaryContainer = Brand.OrangeInk,
    tertiary = Color(0xFF1B7F4D), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDF3E6), onTertiaryContainer = Color(0xFF13613A),
    error = Color(0xFFC0342B), errorContainer = Color(0xFFFCE4E2), onErrorContainer = Color(0xFF8A1F18),
    background = Color.White, onBackground = Brand.Ink,
    surface = Color.White, onSurface = Brand.Ink,
    surfaceVariant = Color(0xFFF2F7F7), onSurfaceVariant = Color(0xFF5A6C71),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7FAFA), surfaceContainer = Color(0xFFF2F7F7),
    surfaceContainerHigh = Color(0xFFF2F7F7), surfaceContainerHighest = Color(0xFFE4EDEE),
    outline = Color(0xFF8A9A9E), outlineVariant = Color(0xFFE1EAEB),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF5CC3D1), onPrimary = Color(0xFF00313A),
    primaryContainer = Color(0xFF12434C), onPrimaryContainer = Color(0xFFBFEAF0),
    secondary = Color(0xFFFF8A4C), onSecondary = Brand.Ink,
    secondaryContainer = Color(0xFF4A2A18), onSecondaryContainer = Color(0xFFFFC7A8),
    tertiary = Color(0xFF6FD39C), onTertiary = Color(0xFF00391F),
    tertiaryContainer = Color(0xFF17402B), onTertiaryContainer = Color(0xFFBDF0D2),
    error = Color(0xFFFF8A80), errorContainer = Color(0xFF55201C), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0C1719), onBackground = Color(0xFFE6EFF0),
    surface = Color(0xFF0C1719), onSurface = Color(0xFFE6EFF0),
    surfaceVariant = Color(0xFF162427), onSurfaceVariant = Color(0xFFA0B2B6),
    surfaceContainerLowest = Color(0xFF081113), surfaceContainerLow = Color(0xFF122023), surfaceContainer = Color(0xFF162427),
    surfaceContainerHigh = Color(0xFF1B2B2F), surfaceContainerHighest = Color(0xFF25383C),
    outline = Color(0xFF6E8287), outlineVariant = Color(0xFF25383C),
)

private val Base = Typography()
private val Type = Base.copy(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp),
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.Bold),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.Bold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.Bold),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.SemiBold),
)

private val Corners = Shapes(
    extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun WatcherTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, shapes = Corners, content = content)
