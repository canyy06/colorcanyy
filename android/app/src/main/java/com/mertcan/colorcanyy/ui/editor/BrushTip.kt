package com.mertcan.colorcanyy.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mertcan.colorcanyy.data.BRUSH_FEATHER
import com.mertcan.colorcanyy.data.BRUSH_SIZE
import com.mertcan.colorcanyy.data.SPOT_FEATHER
import com.mertcan.colorcanyy.data.SPOT_SIZE
import kotlinx.coroutines.delay

/** How long a brush still shows after its size was typed, or the finger has left the slider. */
private const val LINGER = 1000L

/** Changes how large or how soft a brush is. */
fun isOfTip(control: String) = control in setOf(BRUSH_SIZE, BRUSH_FEATHER, SPOT_SIZE, SPOT_FEATHER)

/** Whether to show how large a brush is: while its slider is [held], and a moment longer when it was changed. */
@Composable
fun isTipSeen(held: Boolean, size: Double, feather: Double): Boolean {
    var isSeen by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(size to feather) }
    LaunchedEffect(held, size, feather) {
        if (held || last != size to feather) isSeen = true
        last = size to feather
        if (!held) {
            delay(LINGER)
            isSeen = false
        }
    }
    return isSeen
}

/** What a tap would cover, in the middle of what is seen of the photo at [place]. It fades from where the brush gets soft. */
fun DrawScope.tip(place: Rect, radius: Float, feather: Double, dashed: Boolean = false) {
    val center = place.intersect(Rect(Offset.Zero, size)).center
    val hard = (1 - feather / 100).toFloat().coerceIn(0f, 0.99f)
    val light = Color.White.copy(alpha = 0.45f)
    drawCircle(Brush.radialGradient(0f to light, hard to light, 1f to Color.Transparent, center = center, radius = radius), radius, center)
    seen(Path().apply { addOval(Rect(center, radius)) }, strong = true, dashed = dashed)
}
