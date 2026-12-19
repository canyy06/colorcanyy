package com.mertcan.colorcanyy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Dark smoke. The greys carry no tint of their own, so they do not change how a photo's colours look. */
private val Smoke = darkColorScheme(
    primary = Color(0xFFE9A663),
    onPrimary = Color(0xFF2E1800),
    primaryContainer = Color(0xFF5A3A17),
    onPrimaryContainer = Color(0xFFFFDDBB),
    secondary = Color(0xFFC9C6C2),
    onSecondary = Color(0xFF2B2B2B),
    secondaryContainer = Color(0xFF444444),
    onSecondaryContainer = Color(0xFFEDEDED),
    tertiary = Color(0xFF8FC7BC),
    onTertiary = Color(0xFF06332C),
    background = Color(0xFF161616),
    onBackground = Color(0xFFE8E8E8),
    surface = Color(0xFF161616),
    onSurface = Color(0xFFE8E8E8),
    surfaceVariant = Color(0xFF333333),
    onSurfaceVariant = Color(0xFFB4B4B4),
    surfaceTint = Color(0xFFE8E8E8),
    surfaceContainerLowest = Color(0xFF101010),
    surfaceContainerLow = Color(0xFF1C1C1C),
    surfaceContainer = Color(0xFF212121),
    surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF343434),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF444444),
)

private val Type = Typography().run { copy(titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold)) }

object Spacing {
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
}

@Composable
fun ColorCanyyTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Smoke, typography = Type, content = content)
