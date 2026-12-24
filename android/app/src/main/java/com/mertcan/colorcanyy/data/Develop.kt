package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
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

    /** The nearest value the engine has a step for. */
    fun snap(value: Double) = (round(value / step) * step).coerceIn(min, max) + 0.0 // -0.0 + 0.0 is 0.0

    /** "+0,35", "−12": with the decimal separator of [locale], and no sign on what rounds to zero. */
    fun format(value: Double, locale: Locale): String {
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
        text.trim().replace(',', '.').replace('٫', '.').replace('−', '-').map { if (it.isDigit()) it.digitToInt().digitToChar() else it }.joinToString("")
            .toDoubleOrNull()?.takeIf { it.isFinite() }?.let(::snap)
}

/** How the engine describes a slider's track: "plain", "hue", …, and the color band of the mixer it is for. */
data class Track(val kind: String, val band: Int = 0)

/** An adjustment and what a photo has it at. */
data class Control(val spec: ControlSpec, val value: Double)

/** Every adjustment of the engine by its id, and the [BRIGHTNESS]. */
fun EditorInterface.controls(photoId: ULong): Map<String, Control> {
    val list = JSONArray(execute(photoId, "develop.controls", "{}"))
    return (0 until list.length()).map(list::getJSONObject).associate {
        val spec = ControlSpec(
            id = it.getString("id"),
            min = it.getDouble("min"),
            max = it.getDouble("max"),
            default = it.getDouble("default"),
            step = it.getDouble("step"),
            decimals = it.getInt("decimals"),
            track = it.getJSONObject("track").let { track -> Track(track.getString("kind"), track.optInt("band")) },
        )
        spec.id to Control(spec, it.optDouble("value", spec.default))
    }.withBrightness()
}

/** From here to [endDrag], changes are one step in the photo's history. Returns the number of the drag, for [setControl]. */
fun EditorInterface.beginDrag(photoId: ULong, label: String): Long =
    JSONObject(execute(photoId, "develop.beginInteraction", JSONObject().put("label", label).toString())).getLong("interaction")

fun EditorInterface.endDrag(photoId: ULong) {
    execute(photoId, "develop.endInteraction", "{}")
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

fun EditorInterface.resetAll(photoId: ULong) {
    execute(photoId, "develop.reset", "{}")
}

/** The engine's "pick" flag is the app's favorite. */
fun EditorInterface.setFavorite(photoId: ULong, favorite: Boolean) {
    execute(photoId, "photo.flag", JSONObject().put("flag", if (favorite) "pick" else "none").toString())
}
