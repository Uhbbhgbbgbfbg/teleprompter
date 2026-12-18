package com.teleprompter.pro.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val OledScheme = darkColorScheme(
    primary = Color(0xFF4DD0E1),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF00363D),
    onPrimaryContainer = Color(0xFFB2EBF2),
    secondary = Color(0xFFFFB74D),
    onSecondary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0B0B0B),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFC8C8C8),
    surfaceContainer = Color(0xFF111111),
    surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF202020),
    error = Color(0xFFFF5252)
)

@Composable
fun TpTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OledScheme, content = content)
}
