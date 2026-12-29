package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.BRIGHTNESS
import com.mertcan.colorcanyy.data.BRUSH_FEATHER
import com.mertcan.colorcanyy.data.BRUSH_FLOW
import com.mertcan.colorcanyy.data.BRUSH_SIZE
import com.mertcan.colorcanyy.data.CROP_ANGLE
import com.mertcan.colorcanyy.data.CurveChannel
import com.mertcan.colorcanyy.data.EYE_DARKEN
import com.mertcan.colorcanyy.data.EYE_PUPIL
import com.mertcan.colorcanyy.data.MASK_FEATHER
import com.mertcan.colorcanyy.data.PRESET_AMOUNT
import com.mertcan.colorcanyy.data.SPOT_FEATHER
import com.mertcan.colorcanyy.data.SPOT_OPACITY
import com.mertcan.colorcanyy.data.SPOT_SIZE
import com.mertcan.colorcanyy.data.STAMP_BRIGHTNESS
import com.mertcan.colorcanyy.data.STAMP_HUE
import com.mertcan.colorcanyy.data.STAMP_SATURATION
import com.mertcan.colorcanyy.data.STAMP_SIZE
import com.mertcan.colorcanyy.data.TEMPERATURE
import com.mertcan.colorcanyy.data.TINT

/** A slider for the engine's adjustment [id], for the [BRIGHTNESS], or for what is selected on the photo. */
data class SliderEntry(val id: String, @StringRes val name: Int)

/** Sliders under one heading, which tells apart those of the same name. */
class SliderGroup(@StringRes val title: Int?, vararg val sliders: SliderEntry)

private fun band(@StringRes name: Int, id: String) = SliderGroup(
    name,
    SliderEntry("mixer.$id.hue", R.string.control_hue),
    SliderEntry("mixer.$id.sat", R.string.control_saturation),
    SliderEntry("mixer.$id.lum", R.string.control_luminance),
)

/** The hue and the saturation first: the color wheel takes them from here. */
private fun region(@StringRes name: Int, id: String) = SliderGroup(
    name,
    SliderEntry("grading.$id.hue", R.string.control_hue),
    SliderEntry("grading.$id.sat", R.string.control_saturation),
    SliderEntry("grading.$id.lum", R.string.control_luminance),
)

/**
 * What the panel shows at a time: one of the [choices], which all have a title, and below it all of the [groups]. In a black and
 * white photo the [greys] take the place of the choices.
 */
enum class Section(@StringRes val label: Int, vararg val groups: SliderGroup, val choices: List<SliderGroup> = emptyList(), val greys: SliderGroup? = null) {
    Presets(R.string.tool_presets, SliderGroup(null, SliderEntry(PRESET_AMOUNT, R.string.control_amount))),
    Crop(R.string.tool_crop, SliderGroup(null, SliderEntry(CROP_ANGLE, R.string.control_straighten))),
    Light(
        R.string.section_adjust,
        SliderGroup(
            null,
            SliderEntry("light.exposure", R.string.control_exposure),
            SliderEntry(BRIGHTNESS, R.string.control_brightness),
            SliderEntry("light.contrast", R.string.control_contrast),
            SliderEntry("light.highlights", R.string.control_highlights),
            SliderEntry("light.shadows", R.string.control_shadows),
            SliderEntry("light.whites", R.string.control_whites),
            SliderEntry("light.blacks", R.string.control_blacks),
        ),
    ),
    Curve(
        R.string.section_curve,
        // the others have points instead of sliders, see CurvePanel
        choices = listOf(
            SliderGroup(
                R.string.curve_parametric,
                SliderEntry("curve.highlights", R.string.control_highlights),
                SliderEntry("curve.lights", R.string.control_lights),
                SliderEntry("curve.darks", R.string.control_darks),
                SliderEntry("curve.shadows", R.string.control_shadows),
            ),
        ) + CurveChannel.entries.map { SliderGroup(it.title) },
    ),
    Color(
        R.string.section_basic,
        SliderGroup(
            null,
            SliderEntry(TEMPERATURE, R.string.control_temperature),
            SliderEntry(TINT, R.string.control_tint),
            SliderEntry("color.vibrance", R.string.control_vibrance),
            SliderEntry("color.saturation", R.string.control_saturation),
        ),
    ),
    Mixer(
        R.string.section_mixer,
        choices = listOf(
            band(R.string.band_red, "red"),
            band(R.string.band_orange, "orange"),
            band(R.string.band_yellow, "yellow"),
            band(R.string.band_green, "green"),
            band(R.string.band_aqua, "aqua"),
            band(R.string.band_blue, "blue"),
            band(R.string.band_purple, "purple"),
            band(R.string.band_magenta, "magenta"),
        ),
        greys = SliderGroup(
            R.string.group_greys,
            SliderEntry("bw.red", R.string.band_red),
            SliderEntry("bw.orange", R.string.band_orange),
            SliderEntry("bw.yellow", R.string.band_yellow),
            SliderEntry("bw.green", R.string.band_green),
            SliderEntry("bw.aqua", R.string.band_aqua),
            SliderEntry("bw.blue", R.string.band_blue),
            SliderEntry("bw.purple", R.string.band_purple),
            SliderEntry("bw.magenta", R.string.band_magenta),
        ),
    ),
    Grading(
        R.string.section_grading,
        SliderGroup(
            R.string.group_all_regions,
            SliderEntry("grading.blending", R.string.control_blending),
            SliderEntry("grading.balance", R.string.control_balance),
        ),
        choices = listOf(
            region(R.string.control_shadows, "shadows"),
            region(R.string.region_midtones, "midtones"),
            region(R.string.control_highlights, "highlights"),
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
    Retouch(
        R.string.tool_retouch,
        SliderGroup(
            null,
            SliderEntry(SPOT_SIZE, R.string.control_size),
            SliderEntry(SPOT_FEATHER, R.string.control_feather),
            SliderEntry(SPOT_OPACITY, R.string.control_opacity),
            SliderEntry(EYE_PUPIL, R.string.control_pupil),
            SliderEntry(EYE_DARKEN, R.string.control_darken),
        ),
    ),
    MaskShape(
        R.string.section_shape,
        SliderGroup(
            null,
            SliderEntry(BRUSH_SIZE, R.string.control_size),
            SliderEntry(BRUSH_FEATHER, R.string.control_feather),
            SliderEntry(BRUSH_FLOW, R.string.control_flow),
            SliderEntry(MASK_FEATHER, R.string.control_feather),
        ),
    ),
    MaskAdjust(
        R.string.section_adjust,
        SliderGroup(
            R.string.tool_light,
            SliderEntry("mask.exposure", R.string.control_exposure),
            SliderEntry("mask.contrast", R.string.control_contrast),
            SliderEntry("mask.highlights", R.string.control_highlights),
            SliderEntry("mask.shadows", R.string.control_shadows),
            SliderEntry("mask.whites", R.string.control_whites),
            SliderEntry("mask.blacks", R.string.control_blacks),
        ),
        SliderGroup(
            R.string.tool_color,
            SliderEntry("mask.temp", R.string.control_temperature),
            SliderEntry("mask.tint", R.string.control_tint),
            SliderEntry("mask.saturation", R.string.control_saturation),
        ),
        SliderGroup(
            R.string.tool_effects,
            SliderEntry("mask.texture", R.string.control_texture),
            SliderEntry("mask.clarity", R.string.control_clarity),
            SliderEntry("mask.dehaze", R.string.control_dehaze),
        ),
        SliderGroup(
            R.string.tool_detail,
            SliderEntry("mask.sharpness", R.string.section_sharpening),
            SliderEntry("mask.noise", R.string.section_noise),
        ),
    ),
    Stamp(
        R.string.tool_stamp,
        SliderGroup(
            null,
            SliderEntry(STAMP_HUE, R.string.control_hue),
            SliderEntry(STAMP_SATURATION, R.string.control_saturation),
            SliderEntry(STAMP_BRIGHTNESS, R.string.control_brightness),
            SliderEntry(STAMP_SIZE, R.string.control_size),
        ),
    );

    val allGroups get() = choices + listOfNotNull(greys) + groups
}

/** The tabs under the photo. Only the ones that work are here. */
enum class Tool(@StringRes val label: Int, @DrawableRes val icon: Int, vararg val sections: Section) {
    Presets(R.string.tool_presets, R.drawable.ic_photo_filter, Section.Presets),
    Crop(R.string.tool_crop, R.drawable.ic_crop, Section.Crop),
    Light(R.string.tool_light, R.drawable.ic_light_mode, Section.Light, Section.Curve),
    Color(R.string.tool_color, R.drawable.ic_palette, Section.Color, Section.Mixer, Section.Grading),
    Effects(R.string.tool_effects, R.drawable.ic_grain, Section.Effects, Section.Vignette, Section.Grain),
    Detail(R.string.tool_detail, R.drawable.ic_details, Section.Sharpening, Section.Noise),
    Mask(R.string.tool_masks, R.drawable.ic_ink_highlighter, Section.MaskShape, Section.MaskAdjust),
    Retouch(R.string.tool_retouch, R.drawable.ic_healing, Section.Retouch),
    Stamp(R.string.tool_stamp, R.drawable.ic_approval, Section.Stamp),
}

val Section.tool get() = Tool.entries.first { this in it.sections }

/** The sections in the order they were last used: the last one is open, and a tab opens at its own latest. */
fun List<Section>.open(section: Section) = this - section + section

fun List<Section>.latestOf(tool: Tool) = lastOrNull { it in tool.sections } ?: tool.sections.first()
