package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.round
import org.json.JSONArray
import org.json.JSONObject

/** One of the engine's adjustments, with the numbers its slider goes by. */
data class ControlSpec(
    val id: String,
    val min: Double,
    val max: Double,
    val default: Double,
    val step: Double,
    val decimals: Int,
    val track: Track = Track("plain"),
) {
    /** Goes both ways from zero. */
    val signed get() = min < 0

    /** A color temperature: so many, and so few of them in use, that the track gives those more room. */
    private val isKelvin get() = id == TEMPERATURE && !signed

    /** Where [value] is on the track, from 0 to 1. Kelvin are spread as in the engine's own app (crates/develop/src/controls.rs). */
    fun positionOf(value: Double): Double = when {
        !isKelvin -> (value - min) / (max - min)
        value <= MIDDLE_KELVIN -> 0.5 * (value - min) / (MIDDLE_KELVIN - min)
        else -> 0.5 + 0.5 * ln(1 + (value - MIDDLE_KELVIN) / 1000) / ln(1 + (max - MIDDLE_KELVIN) / 1000)
    }

    /** The other way round, between the steps too. */
    fun valueAt(position: Double): Double = when {
        !isKelvin -> min + position * (max - min)
        position <= 0.5 -> min + 2 * position * (MIDDLE_KELVIN - min)
        else -> MIDDLE_KELVIN + 1000 * (exp((2 * position - 1) * ln(1 + (max - MIDDLE_KELVIN) / 1000)) - 1)
    }

    /** The nearest value the engine has a step for. */
    fun snap(value: Double) = (round(value / step) * step).coerceIn(min, max) + 0.0 // -0.0 + 0.0 is 0.0

    /** "+0,35", "−12", "5500 K": with the decimal separator of [locale], and no sign on what rounds to zero. */
    fun format(value: Double, locale: Locale): String = number(value, locale) + if (isKelvin) "\u00A0K" else ""

    /** Without the unit, to be typed over. */
    fun number(value: Double, locale: Locale): String {
        val digits = "%.${decimals}f".format(Locale.ROOT, abs(value))
        val sign = when {
            digits.none { it in '1'..'9' } -> ""
            value < 0 -> "−"
            signed -> "+"
            else -> ""
        }
        return sign + digits.replace('.', DecimalFormatSymbols.getInstance(locale).decimalSeparator)
    }

    /** What was typed, brought into the range, also with Arabic digits; null when it is not a number. */
    fun parse(text: String): Double? =
        text.trim().removeSuffix("K").trim().replace(',', '.').replace('٫', '.').replace('−', '-').map { if (it.isDigit()) it.digitToInt().digitToChar() else it }.joinToString("")
            .toDoubleOrNull()?.takeIf { it.isFinite() }?.let(::snap)
}

/** The white balance of a photo: in kelvin for a raw one, for others warmer or colder than it is. */
const val TEMPERATURE = "wb.temp"
const val TINT = "wb.tint"

private const val MIDDLE_KELVIN = 7000.0

/** How the engine describes a slider's track: "plain", "hue", …, and the color band of the mixer it is for. */
data class Track(val kind: String, val band: Int = 0)

/** An adjustment and what a photo has it at. */
data class Control(val spec: ControlSpec, val value: Double)

/** Every adjustment of the photo by its id, and the [BRIGHTNESS]. White balance has another range where the photo is no raw file. */
fun EditorInterface.sliders(photoId: ULong): Map<String, Control> = controls(photoId).associate {
    it.id to Control(ControlSpec(it.id, it.min, it.max, it.defaultValue, it.step, it.decimals.toInt(), Track(it.trackKind, it.trackBand.toInt())), it.value)
}.withBrightness()

/** Then the engine mixes the greys from the photo's colors, and leaves out the color mixer. */
fun EditorInterface.isBlackAndWhite(photoId: ULong) = JSONObject(execute(photoId, "develop.get", "{}")).getString("treatment") == "bw"

fun EditorInterface.setBlackAndWhite(photoId: ULong, on: Boolean) {
    execute(photoId, "develop.treatment", JSONObject().put("bw", on).toString())
}

/** From here to [endDrag], changes are one step in the photo's history. Returns the number of the drag, for [setControl]. */
fun EditorInterface.beginDrag(photoId: ULong, label: String): Long =
    JSONObject(execute(photoId, "develop.beginInteraction", JSONObject().put("label", label).toString())).getLong("interaction")

fun EditorInterface.endDrag(photoId: ULong) {
    execute(photoId, "develop.endInteraction", "{}")
}

/** Runs a [command] that is one step in the history, and gives that the name [label]. */
fun <T> EditorInterface.step(photoId: ULong, label: String, command: () -> T): T {
    beginDrag(photoId, label)
    return try {
        command()
    } finally {
        endDrag(photoId)
    }
}

/** With a [drag] that something else has ended, the engine refuses this as an invalid request. */
fun EditorInterface.setControls(photoId: ULong, values: Map<String, Double>, drag: Long? = null) {
    execute(photoId, "develop.set", JSONObject().put("values", JSONObject(values)).putOpt("interaction", drag).toString())
}

fun EditorInterface.setControl(photoId: ULong, id: String, value: Double) = setControls(photoId, mapOf(id to value))

/** Copies the settings in [groups], for [pasteSettings]. The engine keeps them until the app ends. */
fun EditorInterface.copySettings(photoId: ULong, groups: List<String>) {
    execute(photoId, "develop.copy", JSONObject().put("groups", JSONArray(groups)).toString())
}

fun EditorInterface.pasteSettings(photoId: ULong) {
    execute(photoId, "develop.paste", "{}")
}

/** One step in the history of each photo that it changes. */
fun EditorInterface.pasteSettings(photoIds: List<ULong>) {
    execute(null, "develop.paste", JSONObject().put("ids", photoIds.json()).toString())
}

fun EditorInterface.resetAll(photoId: ULong) {
    execute(photoId, "develop.reset", "{}")
}

/** The engine's "pick" flag is the app's favorite. */
fun EditorInterface.setFavorite(photoId: ULong, favorite: Boolean) {
    execute(photoId, "photo.flag", flag(favorite).toString())
}

fun EditorInterface.setFavorite(photoIds: List<ULong>, favorite: Boolean) {
    execute(null, "photo.flag", flag(favorite).put("ids", photoIds.json()).toString())
}

private fun flag(favorite: Boolean) = JSONObject().put("flag", if (favorite) "pick" else "none")

internal fun List<ULong>.json() = JSONArray(map { it.toLong() })
