package com.example.hikingapp.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Forest, onPrimary = Color.White, primaryContainer = PaleGreen, onPrimaryContainer = Ink,
    secondary = Forest, onSecondary = Color.White, secondaryContainer = PaleGreen, onSecondaryContainer = Ink,
    tertiary = Forest, background = Paper, onBackground = Ink, surface = Color.White, onSurface = Ink,
    surfaceVariant = Color(0xFFEDF1EB), onSurfaceVariant = Color(0xFF4A554E),
    outline = Color(0xFF6D7B70), outlineVariant = Color(0xFFD6DED4),
    surfaceContainer = Color(0xFFEDF2EB), surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFE7EDE4), surfaceContainerHighest = Color(0xFFDFE7DC)
)

private val DarkColors = darkColorScheme(
    primary = Leaf, onPrimary = Color(0xFF093821), primaryContainer = Color(0xFF244D33), onPrimaryContainer = Color.White,
    secondary = Leaf, secondaryContainer = Color(0xFF244D33), onSecondaryContainer = Color.White,
    background = Color(0xFF101713), onBackground = Color.White, surface = Color(0xFF18211B), onSurface = Color.White,
    surfaceVariant = Color(0xFF29372D), onSurfaceVariant = Color(0xFFCDD8CE),
    outline = Color(0xFF9DAF9F), outlineVariant = Color(0xFF3A4A3E),
    surfaceContainer = Color(0xFF1D2921), surfaceContainerLow = Color(0xFF18211B),
    surfaceContainerHigh = Color(0xFF26332A), surfaceContainerHighest = Color(0xFF304035)
)

@Composable
fun HikingAppTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp)
        ),
        content = content
    )
}
