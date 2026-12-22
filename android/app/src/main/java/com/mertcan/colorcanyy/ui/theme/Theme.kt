package com.mertcan.colorcanyy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Dark smoke with the Amber accent: docs/arayuz-tasarimi.md sections 8.1 and 8.2, where the contrast of each pair is listed. */
private val Smoke = darkColorScheme(
    primary = Color(0xFFF2B441),
    onPrimary = Color(0xFF1F1500),
    // Material fills selected and floating controls with the container colours; here they are the accent or a grey
    primaryContainer = Color(0xFFF2B441),
    onPrimaryContainer = Color(0xFF1F1500),
    secondary = Color(0xFFA9B0B8),
    onSecondary = Color(0xFF16181B),
    secondaryContainer = Color(0xFF3A4047),
    onSecondaryContainer = Color(0xFFE8EAED),
    background = Color(0xFF16181B),
    onBackground = Color(0xFFE8EAED),
    surface = Color(0xFF1D2024),
    onSurface = Color(0xFFE8EAED),
    surfaceVariant = Color(0xFF2B3036),
    onSurfaceVariant = Color(0xFFA9B0B8),
    surfaceContainerLowest = Color(0xFF0F1012),
    surfaceContainerLow = Color(0xFF1D2024),
    surfaceContainer = Color(0xFF23272C),
    surfaceContainerHigh = Color(0xFF2B3036),
    surfaceContainerHighest = Color(0xFF3A4047),
    outline = Color(0xFF7A828B),
    outlineVariant = Color(0xFF3A4047),
    error = Color(0xFFFF8F85),
    // snackbars: the light theme's text and accent on a light grey
    inverseSurface = Color(0xFFE8EAED),
    inverseOnSurface = Color(0xFF1A1C20),
    inversePrimary = Color(0xFF855700),
)

object Spacing {
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
}

@Composable
fun ColorCanyyTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Smoke, content = content)
