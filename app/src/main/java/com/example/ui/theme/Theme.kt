package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SpeedCamColorScheme = darkColorScheme(
    primary = LaserRed,
    onPrimary = Color.White,
    primaryContainer = LaserRedContainer,
    onPrimaryContainer = Color(0xFFFFDADA),
    secondary = SignalGreen,
    onSecondary = Color(0xFF042611),
    tertiary = SignalAmber,
    onTertiary = Color(0xFF291800),
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = SlateOutline,
    error = LaserRedBright,
    onError = Color.White
)

@Composable
fun SpeedCamTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SpeedCamColorScheme,
        typography = Typography,
        content = content
    )
}
