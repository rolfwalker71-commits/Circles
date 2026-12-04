package ch.rolfwalker.circle.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Brand palette: pine, mint and amber, matching the illustrations. */
object Brand {
    val pine = Color(0xFF1F6F5C)
    val amber = Color(0xFFF4B942)
    val coral = Color(0xFFD9534F)
    val good = Color(0xFF2E9E6B)
}

internal val lightColors = lightColorScheme(
    primary = Brand.pine,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBE0),
    onPrimaryContainer = Color(0xFF08382C),
    secondaryContainer = Color(0xFFE0F0EA),
    onSecondaryContainer = Color(0xFF14382E),
    tertiary = Color(0xFF8A5D00),
    tertiaryContainer = Color(0xFFFFE3A8),
    onTertiaryContainer = Color(0xFF2B1D00),
    background = Color(0xFFF7FAF9),
    surface = Color(0xFFF7FAF9),
    onSurface = Color(0xFF14221E),
    surfaceVariant = Color(0xFFE2ECE8),
    onSurfaceVariant = Color(0xFF4A5B55),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEEF4F2),
    surfaceContainerHigh = Color(0xFFE8F0ED),
    surfaceContainerHighest = Color(0xFFE2ECE8),
    outline = Color(0xFF74877F),
    outlineVariant = Color(0xFFC7D6D0),
)

internal val darkColors = darkColorScheme(
    primary = Color(0xFF7FD1B9),
    onPrimary = Color(0xFF00382B),
    primaryContainer = Color(0xFF145141),
    onPrimaryContainer = Color(0xFFCDEBE0),
    secondaryContainer = Color(0xFF274239),
    onSecondaryContainer = Color(0xFFD3E8E0),
    tertiary = Brand.amber,
    tertiaryContainer = Color(0xFF5C4200),
    onTertiaryContainer = Color(0xFFFFE3A8),
    background = Color(0xFF101916),
    surface = Color(0xFF101916),
    onSurface = Color(0xFFE2ECE8),
    surfaceVariant = Color(0xFF293A33),
    onSurfaceVariant = Color(0xFFB4C5BE),
    surfaceContainerLowest = Color(0xFF0B120F),
    surfaceContainerLow = Color(0xFF17221E),
    surfaceContainer = Color(0xFF1B2823),
    surfaceContainerHigh = Color(0xFF22312B),
    surfaceContainerHighest = Color(0xFF293A33),
    outline = Color(0xFF8A9E96),
    outlineVariant = Color(0xFF3A4B45),
)

@Composable
fun CircleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(32.dp),
        ),
        content = content,
    )
}
