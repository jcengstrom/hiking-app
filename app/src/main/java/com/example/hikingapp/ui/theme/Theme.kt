package com.example.hikingapp.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private fun trailColors(dark: Boolean): ColorScheme {
    val background = if (dark) Color.Black else Color.White
    val foreground = if (dark) Color.White else Color.Black
    return lightColorScheme(
        primary = Orange, onPrimary = Color.Black, primaryContainer = Orange, onPrimaryContainer = Color.Black,
        inversePrimary = Orange,
        secondary = foreground, onSecondary = background, secondaryContainer = Orange, onSecondaryContainer = Color.Black,
        tertiary = foreground, onTertiary = background, tertiaryContainer = background, onTertiaryContainer = foreground,
        background = background, onBackground = foreground, surface = background, onSurface = foreground,
        surfaceVariant = background, onSurfaceVariant = foreground, surfaceTint = Color.Transparent,
        inverseSurface = foreground, inverseOnSurface = background,
        error = foreground, onError = background, errorContainer = foreground, onErrorContainer = background,
        outline = foreground, outlineVariant = foreground, scrim = Color.Black,
        surfaceBright = background, surfaceDim = background,
        surfaceContainer = background, surfaceContainerLowest = background, surfaceContainerLow = background,
        surfaceContainerHigh = background, surfaceContainerHighest = background,
        primaryFixed = Orange, primaryFixedDim = Orange, onPrimaryFixed = Color.Black, onPrimaryFixedVariant = Color.Black,
        secondaryFixed = Orange, secondaryFixedDim = Orange, onSecondaryFixed = Color.Black, onSecondaryFixedVariant = Color.Black,
        tertiaryFixed = Color.White, tertiaryFixedDim = Color.White, onTertiaryFixed = Color.Black, onTertiaryFixedVariant = Color.Black
    )
}

private val LightColors = trailColors(false)
private val DarkColors = trailColors(true)

@Composable
fun HikingAppTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp)
        ),
    ) {
        CompositionLocalProvider(LocalTonalElevationEnabled provides false, content = content)
    }
}
