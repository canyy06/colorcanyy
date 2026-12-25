package com.mertcan.colorcanyy.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.mertcan.colorcanyy.data.Track

/** The mixer's bands from red to magenta, each light enough to stand out on the panel. */
val BandColors = listOf(
    Color(0xFFE5484D), Color(0xFFF0883E), Color(0xFFE3C341), Color(0xFF57AB5A),
    Color(0xFF3CBFC4), Color(0xFF5B8DEF), Color(0xFFA97BEA), Color(0xFFE060B0),
)

private val Grey = Color(0xFF7A828B)

/** The hues from 0 to 360 degrees. */
val Hues = List(7) { Color.hsv(it * 60f % 360, 1f, 1f) }

/** What moving a slider along its track does to a color; null for a plain track. Only decoration: the value is always written. */
fun Track.colors(): List<Color>? {
    fun band(offset: Int = 0) = BandColors[(band + offset + BandColors.size) % BandColors.size]
    return when (kind) {
        "hue" -> listOf(band(-1), band(), band(1))
        "sat" -> listOf(Grey, band())
        "lum" -> listOf(lerp(Color.Black, band(), 0.35f), band(), lerp(band(), Color.White, 0.6f))
        "rainbow" -> Hues
        "temp" -> listOf(BandColors[5], Grey, BandColors[2])
        "tint" -> listOf(BandColors[3], Grey, BandColors[7])
        else -> null
    }
}
