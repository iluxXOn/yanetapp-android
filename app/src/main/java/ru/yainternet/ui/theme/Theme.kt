package ru.yainternet.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// «Я Интернет» palette, from the subscription page: dark green ground, lime accent.
val Bg = Color(0xFF0A120B)
val BgGlow = Color(0xFF1A3319)
val Card = Color(0xFF121C13)
val CardBorder = Color(0xFF2A3D22)
val Lime = Color(0xFFB6EF3A)
val LimeBright = Color(0xFFC8F550)
val LimeDeep = Color(0xFFA3DF2C)
val OnLime = Color(0xFF10200A)
val TextMain = Color(0xFFF1F5EE)
val TextMuted = Color(0xFFA3AD9F)
val Amber = Color(0xFFF2C94C)
val Orange = Color(0xFFFF9A62)
val Divider = Color(0x0FFFFFFF)

private val Scheme = darkColorScheme(
    primary = Lime,
    onPrimary = OnLime,
    primaryContainer = Color(0xFF2A4117),
    onPrimaryContainer = Color(0xFFD4FF7A),
    secondary = Lime,
    onSecondary = OnLime,
    background = Bg,
    onBackground = TextMain,
    surface = Bg,
    onSurface = TextMain,
    surfaceVariant = Color(0xFF1A261B),
    onSurfaceVariant = TextMuted,
    surfaceContainer = Card,
    surfaceContainerHigh = Color(0xFF16221A),
    surfaceContainerHighest = Color(0xFF1E2E1F),
    surfaceContainerLow = Color(0xFF0F1910),
    outline = Color(0xFF4F6A45),
    outlineVariant = CardBorder,
    error = Orange,
    onError = OnLime,
)

@Composable
fun YaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(32.dp),
        ),
        content = content,
    )
}

/** Dark green page background with a soft glow near the top. */
fun Modifier.brandBackground(): Modifier = background(
    Brush.radialGradient(listOf(BgGlow, Bg), radius = 1400f)
)

fun pingColor(delayMs: Int): Color = when {
    delayMs < 0 -> Orange
    delayMs < 200 -> Lime
    delayMs < 500 -> Amber
    else -> Orange
}
