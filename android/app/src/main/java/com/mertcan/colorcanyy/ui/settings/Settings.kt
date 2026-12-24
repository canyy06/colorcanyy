package com.mertcan.colorcanyy.ui.settings

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.ui.export.ExportChoice
import com.mertcan.colorcanyy.ui.export.SizeOption
import com.mertcan.colorcanyy.ui.theme.Accent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeChoice(@StringRes val label: Int, @StyleRes val launch: Int) {
    System(R.string.theme_system, R.style.Theme_ColorCanyy_System),
    Light(R.string.theme_light, R.style.Theme_ColorCanyy_Light),
    Dark(R.string.theme_dark, R.style.Theme_ColorCanyy),
}

/** How much of the editor the tools take: of the screen's height, or this width when the tools are beside the photo. */
enum class PanelSize(@StringRes val label: Int, val heightShare: Float, val width: Dp) {
    Compact(R.string.panel_compact, 0.28f, 300.dp),
    Standard(R.string.panel_standard, 0.35f, 360.dp),
    Large(R.string.panel_large, 0.45f, 420.dp),
}

/** What the user set on the settings screen. The defaults are those of docs/arayuz-tasarimi.md section 6. */
data class Settings(
    val theme: ThemeChoice = ThemeChoice.Dark,
    val accent: Accent = Accent.Amber,
    val dynamicColor: Boolean = false,
    val panel: PanelSize = PanelSize.Standard,
    val haptics: Boolean = true,
    /** What the export sheet starts from. */
    val export: ExportChoice = ExportChoice(),
)

val LocalSettings = compositionLocalOf { Settings() }

/** Keeps the settings in [preferences]. What is missing or cannot be read there is at its default. */
class SettingsStore(private val preferences: SharedPreferences) {
    private val _state = MutableStateFlow(read())
    val state = _state.asStateFlow()

    /** From the main thread only. */
    fun update(change: (Settings) -> Settings) {
        val settings = change(_state.value)
        if (settings == _state.value) return
        _state.value = settings
        preferences.edit {
            putString(THEME, settings.theme.name)
            putString(ACCENT, settings.accent.name)
            putBoolean(DYNAMIC_COLOR, settings.dynamicColor)
            putString(PANEL, settings.panel.name)
            putBoolean(HAPTICS, settings.haptics)
            putString(FORMAT, settings.export.format.name)
            putString(SIZE, settings.export.size?.name)
            putInt(QUALITY, settings.export.quality)
            putBoolean(REMOVE_LOCATION, settings.export.removeLocation)
            putBoolean(REMOVE_CAMERA, settings.export.removeCamera)
        }
    }

    private fun read(): Settings {
        val defaults = Settings()
        return Settings(
            theme = choice(THEME) ?: defaults.theme,
            accent = choice(ACCENT) ?: defaults.accent,
            dynamicColor = preferences.getBoolean(DYNAMIC_COLOR, defaults.dynamicColor),
            panel = choice(PANEL) ?: defaults.panel,
            haptics = preferences.getBoolean(HAPTICS, defaults.haptics),
            export = ExportChoice(
                format = choice<ExportFormat>(FORMAT) ?: defaults.export.format,
                size = choice<SizeOption>(SIZE),
                quality = preferences.getInt(QUALITY, defaults.export.quality).coerceIn(1, 100),
                removeLocation = preferences.getBoolean(REMOVE_LOCATION, defaults.export.removeLocation),
                removeCamera = preferences.getBoolean(REMOVE_CAMERA, defaults.export.removeCamera),
            ),
        )
    }

    /** By name: another version of the app can have the options in another order, or fewer of them. */
    private inline fun <reified T : Enum<T>> choice(key: String): T? =
        preferences.getString(key, null)?.let { name -> enumValues<T>().firstOrNull { it.name == name } }

    private companion object {
        const val THEME = "theme"
        const val ACCENT = "accent"
        const val DYNAMIC_COLOR = "dynamicColor"
        const val PANEL = "panel"
        const val HAPTICS = "haptics"
        const val FORMAT = "export.format"
        const val SIZE = "export.size"
        const val QUALITY = "export.quality"
        const val REMOVE_LOCATION = "export.removeLocation"
        const val REMOVE_CAMERA = "export.removeCamera"
    }
}
