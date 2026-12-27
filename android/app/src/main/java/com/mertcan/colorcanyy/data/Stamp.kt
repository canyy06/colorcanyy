package com.mertcan.colorcanyy.data

import android.content.SharedPreferences
import android.graphics.Color
import androidx.core.content.edit
import com.mertcan.colorcanyy.engine.DateStamp
import com.mertcan.colorcanyy.engine.StampCorner
import com.mertcan.colorcanyy.engine.StampFont
import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONException
import org.json.JSONObject

/** How a stamp writes the date. This is what is kept, not the words: the month is in the language the app has when it is shown. */
enum class StampFormat(private val pattern: String) {
    Dots("dd.MM.yyyy"),
    Spaces("dd MM yyyy"),
    DotsAndTime("dd.MM.yyyy HH:mm"),
    Slashes("dd/MM/yyyy"),
    Month("d MMMM yyyy");

    fun isFor(font: StampFont) = font != StampFont.SEGMENT || this < Slashes

    fun write(date: LocalDateTime, language: Locale): String = DateTimeFormatter.ofPattern(pattern, language).format(date).uppercase(language)
}

/** 0xRRGGBB, the first one is where everybody starts. */
val StampColors = listOf(0xFF8A2A, 0xFFD23F, 0xFF4D3D, 0x7CFF6B, 0x6CC8FF, 0xFFFFFF)

/** A color of the user's own, as the sliders have it: grey and black would have no hue to read back. */
data class OwnColor(val hue: Double, val saturation: Double, val brightness: Double) {
    val rgb get() = Color.HSVToColor(floatArrayOf(hue.toFloat(), (saturation / 100).toFloat(), (brightness / 100).toFloat())) and 0xFFFFFF

    companion object {
        fun of(rgb: Int): OwnColor {
            val hsv = FloatArray(3).also { Color.colorToHSV(rgb, it) }
            return OwnColor(HueSpec.snap(hsv[0].toDouble()), SaturationSpec.snap(hsv[1] * 100.0), BrightnessSpec.snap(hsv[2] * 100.0))
        }
    }
}

const val STAMP_SIZE = "stamp.size"
const val STAMP_HUE = "stamp.hue"
const val STAMP_SATURATION = "stamp.saturation"
const val STAMP_BRIGHTNESS = "stamp.brightness"

fun isOfStamp(control: String) = control.startsWith("stamp.")

/** How high the digits are, in percent of the photo's short edge; the engine takes no others. */
private val SizeSpec = ControlSpec(STAMP_SIZE, min = 1.0, max = 15.0, default = 4.0, step = 0.5, decimals = 1)

// they start at the first of the colors
private val HueSpec = ControlSpec(STAMP_HUE, min = 0.0, max = 360.0, default = 27.0, step = 1.0, decimals = 0, Track("rainbow"))
private val SaturationSpec = ControlSpec(STAMP_SATURATION, min = 0.0, max = 100.0, default = 84.0, step = 1.0, decimals = 0)
private val BrightnessSpec = ControlSpec(STAMP_BRIGHTNESS, min = 0.0, max = 100.0, default = 100.0, step = 1.0, decimals = 0)

/** What a stamp looks like. The one that was chosen last is there for the next photo. */
data class StampStyle(
    val font: StampFont = StampFont.SEGMENT,
    val format: StampFormat = StampFormat.Dots,
    /** Null when it is the user's [own]. */
    val color: Int? = StampColors.first(),
    val own: OwnColor? = null,
    val size: Double = SizeSpec.default,
    val corner: StampCorner = StampCorner.BOTTOM_RIGHT,
) {
    val rgb get() = color ?: own?.rgb ?: StampColors.first()

    /** The [format], or the plain date where the font cannot write that. */
    val writable get() = format.takeIf { it.isFor(font) } ?: StampFormat.Dots

    /** With the user's own color, which begins as the one before it. */
    fun withOwnColor() = copy(color = null, own = own ?: OwnColor.of(rgb))
}

/** The date stamp of one photo. It is no edit: the photo's history does not have it, and the engine only draws what it is told. */
data class Stamp(
    val on: Boolean = false,
    val style: StampStyle = StampStyle(),
    /** What the user typed. It stays while a date is stamped instead. */
    val own: String = "",
    val isOwn: Boolean = false,
    /** What the user took for the date of a photo that has none. */
    val date: LocalDateTime? = null,
) {
    fun with(sliders: Map<String, Double>): Stamp {
        val own = style.own ?: OwnColor.of(style.rgb)
        return copy(
            style = style.copy(
                size = sliders[STAMP_SIZE] ?: style.size,
                own = if (sliders.keys == setOf(STAMP_SIZE)) style.own else OwnColor(
                    sliders[STAMP_HUE] ?: own.hue, sliders[STAMP_SATURATION] ?: own.saturation, sliders[STAMP_BRIGHTNESS] ?: own.brightness,
                ),
            ),
        )
    }
}

/** The [stamp] and what its text is made of. */
data class StampOnPhoto(val stamp: Stamp, val capturedAt: LocalDateTime?, val language: Locale) {
    /** Never made up: null when neither the photo nor the user has given one. */
    val date get() = capturedAt ?: stamp.date

    /** Null when there is no date, or when the font cannot write what the user typed. */
    val text: String? get() = if (stamp.isOwn) stamp.own.takeIf { it.isWritable(stamp.style.font) } else date?.let { stamp.style.writable.write(it, language) }

    /** What the engine is to draw; null for nothing. */
    val drawn: DateStamp? get() = text?.takeIf { stamp.on }?.let { stamp.style.run { DateStamp(it, font, rgb.toUInt(), size / 100, corner) } }

    /** Its sliders, those for the color only when it is the user's own. */
    val controls: Map<String, Control> get() {
        if (!stamp.on) return emptyMap()
        val style = stamp.style
        val color = style.own?.takeIf { style.color == null }
        return listOfNotNull(
            Control(SizeSpec, style.size), color?.let { Control(HueSpec, it.hue) },
            color?.let { Control(SaturationSpec, it.saturation) }, color?.let { Control(BrightnessSpec, it.brightness) },
        ).associateBy { it.spec.id }
    }
}

/** As the engine gives it, without a time zone; null when the photo does not say. */
fun String.toCaptureDate(): LocalDateTime? = try {
    LocalDateTime.parse(this)
} catch (_: DateTimeException) {
    null
}

const val STAMP_LENGTH = 40

/** What both of the fonts with letters have, so that a text stays the same in either of them. */
private val Letters = listOf(' '..'~', '¡'..'¬', '®'..'ň', 'Ŋ'..'š', 'Ť'..'ž', '–'..'—', '‘'..'‚', '“'..'„', '†'..'•').flatten().toSet() + '…' + '€'
private val SegmentLetters = ('0'..'9').toSet() + setOf(' ', '.', ':', '-')

/** What a stamp in this font can write. */
val StampFont.letters: Set<Char> get() = if (this == StampFont.SEGMENT) SegmentLetters else Letters

/** The part of what was typed that [font] can write, no longer than a stamp can be. */
fun String.writable(font: StampFont) = Normalizer.normalize(this, Normalizer.Form.NFC).filter { it in font.letters }.take(STAMP_LENGTH)

/** All of it, and there is something to see. */
fun String.isWritable(font: StampFont) = isNotBlank() && writable(font) == this

/** Keeps the stamps in [preferences], each under the number of its photo. */
class StampStore(private val preferences: SharedPreferences) {
    /** Off, and in the style that was chosen last, for a photo that never had one. */
    fun of(photoId: ULong): Stamp = read(photoId.toString())?.stamp() ?: Stamp(style = read(LAST)?.style() ?: StampStyle())

    /** The style is for the next photo too, unless it is still what [before] had. */
    fun save(photoId: ULong, stamp: Stamp, before: Stamp) = preferences.edit {
        putString(photoId.toString(), stamp.json().toString())
        if (stamp.style != before.style) putString(LAST, stamp.style.json().toString())
    }

    /** These photos have left the library. */
    fun remove(photoIds: Collection<ULong>) = preferences.edit { photoIds.forEach { remove(it.toString()) } }

    /** Null as well for what another version of the app wrote and this one cannot read. */
    private fun read(key: String): JSONObject? = try {
        preferences.getString(key, null)?.let(::JSONObject)
    } catch (_: JSONException) {
        null
    }

    private fun Stamp.json() = JSONObject().put("on", on).put("style", style.json()).put("own", own).put("isOwn", isOwn).put("date", date?.toString())

    private fun StampStyle.json() = JSONObject().put("font", font.name).put("format", format.name).put("color", color).put("size", size).put("corner", corner.name)
        .put("hue", own?.hue).put("saturation", own?.saturation).put("brightness", own?.brightness)

    private fun JSONObject.stamp() = Stamp(
        optBoolean("on"), optJSONObject("style")?.style() ?: StampStyle(), optString("own"), optBoolean("isOwn"), optString("date").toCaptureDate(),
    )

    private fun JSONObject.style(): StampStyle {
        val defaults = StampStyle()
        val own = if (has("hue")) OwnColor(number(HueSpec, "hue"), number(SaturationSpec, "saturation"), number(BrightnessSpec, "brightness")) else null
        return StampStyle(
            choice("font") ?: defaults.font, choice("format") ?: defaults.format,
            if (has("color")) optInt("color", StampColors.first()) and 0xFFFFFF else defaults.color.takeIf { own == null }, own,
            number(SizeSpec, "size"), choice("corner") ?: defaults.corner,
        )
    }

    private fun JSONObject.number(spec: ControlSpec, key: String) = optDouble(key, spec.default).takeIf { it.isFinite() }?.let(spec::snap) ?: spec.default

    /** By name: another version of the app can have the options in another order, or fewer of them. */
    private inline fun <reified T : Enum<T>> JSONObject.choice(key: String): T? = optString(key).let { name -> enumValues<T>().firstOrNull { it.name == name } }

    private companion object {
        /** No photo has this number. */
        const val LAST = "last"
    }
}
