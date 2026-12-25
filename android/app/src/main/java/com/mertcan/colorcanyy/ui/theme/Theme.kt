package com.mertcan.colorcanyy.ui.theme

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.settings.ThemeChoice

/** The accents of docs/arayuz-tasarimi.md section 8.2. On the light theme's one the text is white. */
enum class Accent(@StringRes val label: Int, private val dark: Long, private val onDark: Long, private val light: Long) {
    Amber(R.string.accent_amber, 0xFFF2B441, 0xFF1F1500, 0xFF8F5E00),
    Teal(R.string.accent_teal, 0xFF3CC8B4, 0xFF00201C, 0xFF00796B),
    Coral(R.string.accent_coral, 0xFFFF8A70, 0xFF2B0B03, 0xFFB4401F),
    Lavender(R.string.accent_lavender, 0xFFB59CFF, 0xFF1D1040, 0xFF6B4FD0),
    Sky(R.string.accent_sky, 0xFF6CB6FF, 0xFF00213F, 0xFF1B64B3),
    Leaf(R.string.accent_leaf, 0xFF8CCB6E, 0xFF0F2205, 0xFF357020);

    fun color(dark: Boolean) = Color(if (dark) this.dark else light)
    fun onColor(dark: Boolean) = if (dark) Color(onDark) else Color.White
}

private val Smoke = darkColorScheme(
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
    // snackbars look like the other theme
    inverseSurface = Color(0xFFF5F6F8),
    inverseOnSurface = Color(0xFF1A1C20),
)

private val Paper = lightColorScheme(
    secondary = Color(0xFF4B525A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9DDE2),
    onSecondaryContainer = Color(0xFF1A1C20),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF1A1C20),
    surface = Color.White,
    onSurface = Color(0xFF1A1C20),
    surfaceVariant = Color(0xFFECEEF1),
    onSurfaceVariant = Color(0xFF4B525A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFECEEF1),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFECEEF1),
    outline = Color(0xFF7B838C),
    outlineVariant = Color(0xFFD9DDE2),
    error = Color(0xFFB3261E),
    inverseSurface = Color(0xFF2B3036),
    inverseOnSurface = Color(0xFFE8EAED),
)

/** Dark smoke or its light counterpart, docs/arayuz-tasarimi.md section 8.1; the contrast of each pair is listed there. */
fun colorScheme(dark: Boolean, accent: Accent): ColorScheme =
    withAccent(dark, accent.color(dark), accent.onColor(dark), accent.color(!dark))

/** Material fills selected and floating controls with the container colors; here they are the accent or a grey. */
private fun withAccent(dark: Boolean, accent: Color, onAccent: Color, onSnackbar: Color) = (if (dark) Smoke else Paper).copy(
    primary = accent,
    onPrimary = onAccent,
    primaryContainer = accent,
    onPrimaryContainer = onAccent,
    inversePrimary = onSnackbar,
)

/** The colors of the user's wallpaper need Android 12. */
val hasDynamicColor = Build.VERSION.SDK_INT >= 31

object Spacing {
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
}

/** Whether the app is dark by the user's setting. The editor always is. */
@Composable
fun isDark(): Boolean = when (LocalSettings.current.theme) {
    ThemeChoice.System -> isSystemInDarkTheme()
    ThemeChoice.Light -> false
    ThemeChoice.Dark -> true
}

@Composable
fun ColorCanyyTheme(dark: Boolean = isDark(), content: @Composable () -> Unit) {
    val settings = LocalSettings.current
    val scheme = if (hasDynamicColor && settings.dynamicColor) {
        // only the accent: the greys stay ours, so that they do not tint the photos' surroundings
        val context = LocalContext.current
        val wallpaper = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        withAccent(dark, wallpaper.primary, wallpaper.onPrimary, wallpaper.inversePrimary)
    } else {
        colorScheme(dark, settings.accent)
    }
    MaterialTheme(scheme, content = content)
}
