package com.mertcan.colorcanyy.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.FAVORITES_GROUP
import com.mertcan.colorcanyy.data.IMPORTED_GROUP
import com.mertcan.colorcanyy.data.USER_GROUP
import com.mertcan.colorcanyy.engine.PresetInfo

/** The app's own words for a preset of the engine; the name the user gave to any other. */
val PresetInfo.title: String
    @Composable get() = if (builtIn) presetTitle(name) else name

/** Of a step in the history, which keeps only the engine's [name]. */
@Composable
fun presetTitle(name: String) = PresetNames[name]?.let { stringResource(it) } ?: name

@get:Composable
val String.groupTitle: String
    get() = PresetGroups[this]?.let { stringResource(it) } ?: this

val PresetGroups = mapOf(
    FAVORITES_GROUP to R.string.filter_favorites,
    USER_GROUP to R.string.presets_mine,
    "B&W" to R.string.black_and_white,
    "Color" to R.string.tool_color,
    "Digital" to R.string.presets_digital,
    "Film" to R.string.presets_film,
    "Food" to R.string.presets_food,
    "Landscape" to R.string.presets_landscape,
    "Portrait" to R.string.presets_portrait,
    "Seasons" to R.string.presets_seasons,
    "Style" to R.string.presets_style,
    "Urban" to R.string.presets_urban,
    "Vintage" to R.string.presets_vintage,
    IMPORTED_GROUP to R.string.presets_imported,
)

/** By the engine's names, which are what the history has. */
val PresetNames = mapOf(
    "Warm Glow" to R.string.preset_warm_glow,
    "Cool Morning" to R.string.preset_cool_morning,
    "Teal & Orange" to R.string.preset_teal_orange,
    "Vivid Pop" to R.string.preset_vivid_pop,
    "Soft Pastel" to R.string.preset_soft_pastel,
    "Faded Matte" to R.string.preset_faded_matte,
    "Warm Film" to R.string.preset_warm_film,
    "Muted Film" to R.string.preset_muted_film,
    "High Contrast B&W" to R.string.preset_bw_high_contrast,
    "Soft B&W" to R.string.preset_bw_soft,
    "Selenium Tone" to R.string.preset_bw_selenium,
    "Crisp Landscape" to R.string.preset_crisp_landscape,
    "Golden Hour" to R.string.preset_golden_hour,
    "Blue Hour Boost" to R.string.preset_blue_hour,
    "Soft Skin" to R.string.preset_soft_skin,
    "Bright & Airy" to R.string.preset_bright_airy,
    "Moody" to R.string.preset_moody,
    "Cinematic" to R.string.preset_cinematic,
    "Moody Portrait" to R.string.preset_moody_portrait,
    "Golden Glow" to R.string.preset_golden_glow,
    "Clean Studio" to R.string.preset_clean_studio,
    "Crisp Vista" to R.string.preset_crisp_vista,
    "Deep Sky" to R.string.preset_deep_sky,
    "Lush Greens" to R.string.preset_lush_greens,
    "Desert Warmth" to R.string.preset_desert_warmth,
    "Misty Morning" to R.string.preset_misty_morning,
    "Gritty Street" to R.string.preset_gritty_street,
    "Neon Night" to R.string.preset_neon_night,
    "Concrete Cool" to R.string.preset_concrete_cool,
    "Faded Urban" to R.string.preset_faded_urban,
    "Fresh & Bright" to R.string.preset_fresh_bright,
    "Warm Table" to R.string.preset_warm_table,
    "Dark & Moody" to R.string.preset_dark_moody_food,
    "Autumn Gold" to R.string.preset_autumn_gold,
    "Winter Blue" to R.string.preset_winter_blue,
    "Spring Fresh" to R.string.preset_spring_fresh,
    "Summer Haze" to R.string.preset_summer_haze,
    "Instant ’70s" to R.string.preset_instant_70s,
    "Cross Process" to R.string.preset_cross_process,
    "Bleach Bypass" to R.string.preset_bleach_bypass,
    "Sepia Tone" to R.string.preset_bw_sepia,
    "Party Flash" to R.string.preset_party_flash,
    "Night Flash" to R.string.preset_night_flash,
    "Pocket Digital" to R.string.preset_pocket_digital,
    "Cold Sensor" to R.string.preset_cold_sensor,
    "Low Light" to R.string.preset_low_light,
)
