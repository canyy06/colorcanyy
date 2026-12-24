package com.mertcan.colorcanyy.ui.editor

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How close the photo is: at a [scale] of 1 as large as fits. [x] and [y] are the point of it, from 0 to 1, that is in the middle. */
data class Zoom(val scale: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f) {
    companion object {
        val Saver = listSaver<Zoom, Float>({ listOf(it.scale, it.x, it.y) }, { (scale, x, y) -> Zoom(scale, x, y) })
    }
}

/** The part of a photo that is on the screen, its edges from 0 to 1, and how many pixels of the screen it covers. */
data class Part(val left: Double, val top: Double, val right: Double, val bottom: Double, val width: Int, val height: Int)

/** Where a [photo] of so many pixels is on a [screen]. */
data class ZoomArea(val screen: Size, val photo: IntSize) {
    private val fitted = screen.fitting(photo.width, photo.height).size

    /** At this scale a pixel of the photo is one of the screen: 100 %. Below 1 for a photo that is smaller than the screen. */
    val full = photo.width / fitted.width

    /** What a double tap goes to, 100 % unless that is hardly closer; and the closest there is. */
    val close = if (full >= 1.5f) full else 2f
    val closest = maxOf(8f, full)

    /** Not closer than that nor smaller than the screen, and nothing empty beside the photo that it could fill. */
    fun within(zoom: Zoom): Zoom {
        val scale = zoom.scale.coerceIn(1f, closest)
        fun middle(at: Float, length: Float, room: Float): Float {
            val half = room / 2 / (length * scale)
            return if (half >= 0.5f) 0.5f else at.coerceIn(half, 1 - half)
        }
        return Zoom(scale, middle(zoom.x, fitted.width, screen.width), middle(zoom.y, fitted.height, screen.height))
    }

    private fun exactly(zoom: Zoom): Rect = with(within(zoom)) {
        val size = fitted * scale
        Rect(Offset(screen.width / 2 - x * size.width, screen.height / 2 - y * size.height), size)
    }

    /** All of the photo as it lies on the screen, from a whole pixel on: at 100 % none of the photo's lies between two of them. */
    fun place(zoom: Zoom): Rect = exactly(zoom).let { Rect(Offset(round(it.left), round(it.top)), it.size) }

    /** The [zoom] that puts the photo at [place]. */
    private fun at(place: Rect) =
        within(Zoom(place.width / fitted.width, (screen.width / 2 - place.left) / place.width, (screen.height / 2 - place.top) / place.height))

    /** [by] times as large, while the point of the photo at [at] moves by [pan] on the screen. */
    fun changed(zoom: Zoom, at: Offset, by: Float, pan: Offset = Offset.Zero): Zoom {
        val from = exactly(zoom)
        val scale = (within(zoom).scale * by).coerceIn(1f, closest)
        val size = fitted * scale
        val to = at + pan
        return at(Rect(Offset(to.x - (at.x - from.left) / from.width * size.width, to.y - (at.y - from.top) / from.height * size.height), size))
    }

    /** On the way from one to the other, at [part] of it. */
    fun between(from: Zoom, to: Zoom, part: Float) = if (part >= 1) within(to) else at(lerp(exactly(from), exactly(to), part))

    /** What of the photo is on the screen, its edges from 0 to 1. */
    fun visible(zoom: Zoom): Rect {
        val place = place(zoom)
        fun edge(at: Float, start: Float, length: Float) = ((at - start) / length).coerceIn(0f, 1f)
        return Rect(
            edge(0f, place.left, place.width), edge(0f, place.top, place.height),
            edge(screen.width, place.left, place.width), edge(screen.height, place.top, place.height),
        )
    }

    fun part(zoom: Zoom): Part {
        val place = place(zoom)
        // in whole pixels of the photo as large as it is now, so that the picture of it fits onto the screen's
        fun edges(start: Float, length: Float, room: Float): Pair<Double, Double> {
            val pixels = length.pixels.toDouble()
            return maxOf(0f, -start) / pixels to minOf(ceil(room - start).toDouble(), pixels) / pixels
        }
        val (left, right) = edges(place.left, place.width, screen.width)
        val (top, bottom) = edges(place.top, place.height, screen.height)
        fun covered(from: Double, to: Double, length: Float) = ((to - from) * length.pixels).roundToInt().coerceAtLeast(1)
        return Part(left, top, right, bottom, covered(left, right, place.width), covered(top, bottom, place.height))
    }
}

/** A photo can be so long that its width is next to nothing on the screen. */
private val Float.pixels get() = roundToInt().coerceAtLeast(1)

/**
 * The zoom of the [photo] that is open, for the photo itself and the buttons that change it. In [zoom] a scale of 1 is 100 %, and 0 is
 * all of the photo: both stay that when the phone is turned.
 */
@Stable
class PhotoZoom(private val zoom: MutableState<Zoom>, private val screen: MutableState<IntSize>, val photo: IntSize?, private val scope: CoroutineScope) {
    private var gliding: Job? = null

    /** Null until the photo and the screen are there. */
    val area get() = photo?.let { photo -> screen.value.takeIf { it.width > 0 && it.height > 0 }?.let { ZoomArea(Size(it.width.toFloat(), it.height.toFloat()), photo) } }
    val now get() = area?.run { within(zoom.value.copy(scale = zoom.value.scale * full)) } ?: Zoom()
    val isClose get() = now.scale > 1
    private val middle get() = Offset(screen.value.width / 2f, screen.value.height / 2f)

    /** Of the photo's own size; null while that is not known. */
    val percent get() = area?.let { (now.scale / it.full * 100).roundToInt() }
    val isFull get() = area?.let { abs(now.scale / it.full - 1) < 0.005f } == true

    private fun ZoomArea.keep(next: Zoom) {
        zoom.value = next.copy(scale = if (next.scale > 1) next.scale / full else 0f)
    }

    fun fit(width: Int, height: Int) {
        screen.value = IntSize(width, height)
    }

    /** False when it stays where it is: at an edge, or as close as can be. */
    fun change(by: Float, at: Offset = middle, pan: Offset = Offset.Zero): Boolean {
        gliding?.cancel()
        val area = area ?: return false
        val before = area.place(now)
        area.keep(area.changed(now, at, by, pan))
        val after = area.place(now)
        return after.topLeft != before.topLeft || abs(after.width - before.width) > 0.5f
    }

    /** Goes there smoothly, where animations are not switched off. */
    fun glideTo(scale: Float, at: Offset = middle) {
        gliding?.cancel()
        val area = area ?: return
        val from = now
        val to = area.changed(from, at, scale / from.scale)
        gliding = scope.launch { animate(0f, 1f) { part, _ -> area.keep(area.between(from, to, part)) } }
    }

    /** Between all of the photo and 100 %, or twice as large where that is hardly closer. */
    fun toggle(at: Offset = middle) = glideTo(if (isClose) 1f else area?.close ?: 1f, at)

    fun reset() {
        gliding?.cancel()
        zoom.value = All
    }
}

private val All = Zoom(scale = 0f)

/** Starts again with all of the photo when that has another size, as after a crop. */
@Composable
fun rememberPhotoZoom(photo: IntSize?): PhotoZoom {
    val scope = rememberCoroutineScope()
    val screen = remember { mutableStateOf(IntSize.Zero) }
    val zoom = rememberSaveable(photo?.width, photo?.height, stateSaver = Zoom.Saver) { mutableStateOf(All) }
    return remember(zoom, photo) { PhotoZoom(zoom, screen, photo, scope) }
}
