package com.hyperdargo.musicdownloader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFF1ED760)
val AccentDark = Color(0xFF14A94A)
val YtRed = Color(0xFFFF4E45)
val Danger = Color(0xFFFF6B6B)
val Bg = Color(0xFF0E0E12)
val Surface1 = Color(0xFF17171D)
val Surface2 = Color(0xFF202028)
val Surface3 = Color(0xFF2A2A34)
val Muted = Color(0xFF9B9BA8)

private val Colors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF06140B),
    primaryContainer = Color(0xFF16402A),
    onPrimaryContainer = Color(0xFFB8F5CB),
    secondary = Accent,
    onSecondary = Color(0xFF06140B),
    secondaryContainer = Surface3,
    onSecondaryContainer = Color(0xFFF3F3F6),
    background = Bg,
    onBackground = Color(0xFFF3F3F6),
    surface = Bg,
    onSurface = Color(0xFFF3F3F6),
    surfaceVariant = Surface2,
    onSurfaceVariant = Muted,
    surfaceContainer = Surface1,
    surfaceContainerLow = Surface1,
    surfaceContainerHigh = Surface2,
    surfaceContainerHighest = Surface3,
    outline = Color(0xFF3A3A46),
    outlineVariant = Color(0xFF2C2C36),
    error = Danger,
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Typography(), content = content)
}
