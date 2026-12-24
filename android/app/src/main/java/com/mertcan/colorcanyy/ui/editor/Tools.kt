package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.mertcan.colorcanyy.R

/** A slider for the engine's adjustment [id]. */
data class SliderEntry(val id: String, @StringRes val name: Int)

/** Sliders under one heading, which tells apart those of the same name. */
class SliderGroup(@StringRes val title: Int?, vararg val sliders: SliderEntry)

/** What the panel shows at a time. */
enum class Section(@StringRes val label: Int, vararg val groups: SliderGroup) {
    Light(
        R.string.tool_light,
        SliderGroup(
            null,
            SliderEntry("light.exposure", R.string.control_exposure),
            SliderEntry("light.contrast", R.string.control_contrast),
            SliderEntry("light.highlights", R.string.control_highlights),
            SliderEntry("light.shadows", R.string.control_shadows),
            SliderEntry("light.whites", R.string.control_whites),
            SliderEntry("light.blacks", R.string.control_blacks),
        ),
    ),
    Color(
        R.string.tool_color,
        SliderGroup(
            null,
            SliderEntry("color.vibrance", R.string.control_vibrance),
            SliderEntry("color.saturation", R.string.control_saturation),
        ),
    ),
    Effects(
        R.string.section_basic,
        SliderGroup(
            null,
            SliderEntry("effects.texture", R.string.control_texture),
            SliderEntry("effects.clarity", R.string.control_clarity),
            SliderEntry("effects.dehaze", R.string.control_dehaze),
        ),
    ),
    Vignette(
        R.string.section_vignette,
        SliderGroup(
            null,
            SliderEntry("vignette.amount", R.string.control_amount),
            SliderEntry("vignette.midpoint", R.string.control_midpoint),
            SliderEntry("vignette.roundness", R.string.control_roundness),
            SliderEntry("vignette.feather", R.string.control_feather),
        ),
    ),
    Grain(
        R.string.section_grain,
        SliderGroup(
            null,
            SliderEntry("grain.amount", R.string.control_amount),
            SliderEntry("grain.size", R.string.control_size),
            SliderEntry("grain.roughness", R.string.control_roughness),
        ),
    ),
    Sharpening(
        R.string.section_sharpening,
        SliderGroup(
            null,
            SliderEntry("detail.sharpenAmount", R.string.control_amount),
            SliderEntry("detail.sharpenRadius", R.string.control_radius),
            SliderEntry("detail.sharpenDetail", R.string.control_detail),
            SliderEntry("detail.sharpenMasking", R.string.control_masking),
        ),
    ),
    Noise(
        R.string.section_noise,
        SliderGroup(
            R.string.group_luminance_noise,
            SliderEntry("detail.nrLuminance", R.string.control_amount),
            SliderEntry("detail.nrDetail", R.string.control_detail),
            SliderEntry("detail.nrContrast", R.string.control_contrast),
        ),
        SliderGroup(
            R.string.group_color_noise,
            SliderEntry("detail.nrColor", R.string.control_amount),
            SliderEntry("detail.nrColorDetail", R.string.control_detail),
            SliderEntry("detail.nrColorSmoothness", R.string.control_smoothness),
        ),
    ),
}

/** The tabs under the photo. Only the ones that work are here. */
enum class Tool(@StringRes val label: Int, @DrawableRes val icon: Int, vararg val sections: Section) {
    Light(R.string.tool_light, R.drawable.ic_light_mode, Section.Light),
    Color(R.string.tool_color, R.drawable.ic_palette, Section.Color),
    Effects(R.string.tool_effects, R.drawable.ic_grain, Section.Effects, Section.Vignette, Section.Grain),
    Detail(R.string.tool_detail, R.drawable.ic_details, Section.Sharpening, Section.Noise),
}

val Section.tool get() = Tool.entries.first { this in it.sections }

/** The sections in the order they were last used: the last one is open, and a tab opens at its own latest. */
fun List<Section>.open(section: Section) = this - section + section

fun List<Section>.latestOf(tool: Tool) = lastOrNull { it in tool.sections } ?: tool.sections.first()
