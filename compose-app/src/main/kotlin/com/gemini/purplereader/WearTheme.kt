package com.gemini.purplereader

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

private val PurpleWearColors = ColorScheme(
    primary = Color(0xFFDFCCFF),
    primaryDim = Color(0xFFC2A6F2),
    primaryContainer = Color(0xFF473169),
    onPrimary = Color(0xFF28124B),
    onPrimaryContainer = Color(0xFFF3E9FF),
    secondary = Color(0xFFCFC3E4),
    secondaryDim = Color(0xFFB3A6C8),
    secondaryContainer = Color(0xFF393247),
    onSecondary = Color(0xFF231D30),
    onSecondaryContainer = Color(0xFFEAE0FA),
    tertiary = Color(0xFFFFB5D0),
    tertiaryDim = Color(0xFFE397B4),
    tertiaryContainer = Color(0xFF5A2A3F),
    onTertiary = Color(0xFF3B1024),
    onTertiaryContainer = Color(0xFFFFDCE8),
    surfaceContainerLow = Color(0xFF16131B),
    surfaceContainer = Color(0xFF211C28),
    surfaceContainerHigh = Color(0xFF2D2736),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFC5BCD1),
    outline = Color(0xFF7B7287),
    outlineVariant = Color(0xFF494154),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF690005),
    onError = Color(0xFF3B0002),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun PurpleWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PurpleWearColors,
        content = content,
    )
}
