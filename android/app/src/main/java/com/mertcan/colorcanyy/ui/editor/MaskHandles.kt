package com.mertcan.colorcanyy.ui.editor

import androidx.compose.ui.geometry.Offset
import com.mertcan.colorcanyy.data.LinearGradient
import com.mertcan.colorcanyy.data.MaskShape
import com.mertcan.colorcanyy.data.OtherShape
import com.mertcan.colorcanyy.data.Painted
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.PhotoSize
import com.mertcan.colorcanyy.data.RadialGradient
import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Shapes are reckoned with in parts of the photo's longer side, from its top left corner: there a circle is one.
fun PhotoSize.measure(point: PhotoPoint) = max(width, height).let { Offset((point.x * width / it).toFloat(), (point.y * height / it).toFloat()) }
fun PhotoSize.point(measured: Offset) = max(width, height).let { PhotoPoint(measured.x * it / width, measured.y * it / height) }

/** Something of a shape that a finger can hold. */
class MaskHandle(
    val at: Offset,
    /** It can be held anywhere on a line through [at] that goes this way. */
    val along: Offset? = null,
    /** The shape when this was moved by so much; null where that would be none. */
    val moved: (by: Offset) -> MaskShape?,
)

/** Shorter, one could not tell its ends apart. */
private const val SHORTEST = 0.01f
private const val LONGEST = 3f

/** Of [RadialGradient.handles]: the first four are on its edge. */
const val FEATHER_HANDLE = 4
const val TURN_HANDLE = 5

/** [turnedBy] is where it can be turned by, see [turnHandle]. */
fun MaskShape.handles(size: PhotoSize, turnedBy: Offset? = null): List<MaskHandle> = when (this) {
    is LinearGradient -> {
        val (from, to) = size.measure(start) to size.measure(end)
        val way = to - from
        val across = if (way == Offset.Zero) Offset(1f, 0f) else Offset(-way.y, way.x) / way.getDistance()
        listOf(
            MaskHandle(from, across) { copy(start = size.point(from + it)).usable(size) },
            MaskHandle((from + to) / 2f, across) { shifted(it, size) },
            MaskHandle(to, across) { copy(end = size.point(to + it)).usable(size) },
        )
    }
    is RadialGradient -> {
        val middle = size.measure(center)
        val (right, below) = Offset(1f, 0f).turned(angle.toFloat()) to Offset(0f, 1f).turned(angle.toFloat())
        fun inside(at: Offset) = (at - middle).run { Offset((x * right.x + y * right.y) / rx.toFloat(), (x * below.x + y * below.y) / ry.toFloat()) }
        val edge = listOf(right * rx.toFloat(), below * ry.toFloat(), -right * rx.toFloat(), -below * ry.toFloat()).mapIndexed { index, side ->
            MaskHandle(middle + side) { by ->
                val radius = (side + by).run { (x * side.x + y * side.y) / side.getDistance() }.coerceIn(SHORTEST, LONGEST).toDouble()
                if (index % 2 == 0) copy(rx = radius) else copy(ry = radius)
            }
        }
        // on a diagonal, away from those of the edge
        val full = middle + (right * rx.toFloat() + below * ry.toFloat()) * ((1 - feather.toFloat() / 100) * sqrt(0.5f))
        edge + listOfNotNull(
            MaskHandle(full) { copy(feather = (100 - inside(full + it).run { (x + y) * sqrt(0.5f) } * 100).roundToInt().coerceIn(0, 100).toDouble()) },
            turnedBy?.let { at ->
                MaskHandle(at) { by ->
                    val (from, to) = at - middle to at + by - middle
                    val turn = (atan2(to.y, to.x) - atan2(from.y, from.x)) * 180 / PI
                    if (to == Offset.Zero) null else copy(angle = (angle + turn).withinHalfTurn())
                }
            },
        )
    }
    is Painted, is OtherShape -> emptyList()
}

/** Beside the [side] of its edge, counted like those of its [handles]. */
fun RadialGradient.turnHandle(side: Int, distance: Float, size: PhotoSize): Offset {
    val radius = (if (side % 2 == 0) rx else ry).toFloat()
    return size.measure(center) + Offset(radius + distance, 0f).turned(angle.toFloat() + side * 90)
}

fun Double.withinHalfTurn() = IEEErem(360.0)

private fun LinearGradient.usable(size: PhotoSize) = takeIf { (size.measure(end) - size.measure(start)).getDistance() in SHORTEST..LONGEST }

/** With both ends moved around the middle. */
private fun LinearGradient.around(size: PhotoSize, move: (Offset) -> Offset): MaskShape? {
    val middle = middle(size)
    return LinearGradient(size.point(middle + move(size.measure(start) - middle)), size.point(middle + move(size.measure(end) - middle))).usable(size)
}

/** Its middle, in the measure of [handles]. */
fun MaskShape.middle(size: PhotoSize): Offset = when (this) {
    is LinearGradient -> (size.measure(start) + size.measure(end)) / 2f
    is RadialGradient -> size.measure(center)
    is Painted, is OtherShape -> Offset.Zero
}

/** How large it is, as a part of the photo's longer side. */
fun MaskShape.extent(size: PhotoSize): Double = when (this) {
    is LinearGradient -> (size.measure(end) - size.measure(start)).getDistance().toDouble()
    is RadialGradient -> rx + ry
    is Painted, is OtherShape -> 0.0
}

/** How far it is turned from what a new one is on a photo that is not. */
fun MaskShape.turn(size: PhotoSize): Double = when (this) {
    is LinearGradient -> (size.measure(end) - size.measure(start)).run { atan2(y, x) * 180 / PI - 90 }
    is RadialGradient -> angle
    is Painted, is OtherShape -> 0.0
}

/** All of it moves, as far as its middle stays on the photo. */
fun MaskShape.shifted(by: Offset, size: PhotoSize): MaskShape {
    val middle = middle(size)
    val corner = size.measure(PhotoPoint(1.0, 1.0))
    // one that is beside the photo already does not jump
    fun within(at: Float, by: Float, end: Float) = (at + by).coerceIn(min(at, 0f), max(at, end)) - at
    val shift = Offset(within(middle.x, by.x, corner.x), within(middle.y, by.y, corner.y))
    fun PhotoPoint.shifted() = size.point(size.measure(this) + shift)
    return when (this) {
        is LinearGradient -> LinearGradient(start.shifted(), end.shifted())
        is RadialGradient -> copy(center = center.shifted())
        is Painted, is OtherShape -> this
    }
}

/** [by] times as large around its middle. Null where it would be too small or too large. */
fun MaskShape.resized(by: Float, size: PhotoSize): MaskShape? = when (this) {
    is LinearGradient -> around(size) { it * by }
    is RadialGradient -> copy(rx = rx * by, ry = ry * by).takeIf { it.rx.toFloat() in SHORTEST..LONGEST && it.ry.toFloat() in SHORTEST..LONGEST }
    is Painted, is OtherShape -> null
}

/** Clockwise on a photo that is not mirrored. */
fun MaskShape.turned(degrees: Float, size: PhotoSize): MaskShape? = when (this) {
    is LinearGradient -> around(size) { it.turned(degrees) }
    is RadialGradient -> copy(angle = (angle + degrees).withinHalfTurn())
    is Painted, is OtherShape -> null
}

private fun Offset.turned(degrees: Float): Offset {
    val angle = degrees / 180 * PI.toFloat()
    return Offset(x * cos(angle) - y * sin(angle), x * sin(angle) + y * cos(angle))
}
