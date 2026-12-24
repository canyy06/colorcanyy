package com.mertcan.colorcanyy.ui.editor

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.PhotoSize
import kotlin.math.max

/** Lengths on the photo are parts of its longer side. A [Path] on it has so many units for that, or its curves would be coarse. */
private const val UNITS = 2000

/** Where the whole photo is on the [screen], of which the cropped one lies at [place]: turned, mirrored and larger than that. */
class PhotoPlace(val place: Rect, private val crop: Crop, private val size: PhotoSize, private val screen: Size) {
    private val long = max(size.width, size.height)

    /** The longer side of the whole photo in pixels of the screen. */
    val scale = (place.width / (crop.rect.width * size.width) * long).toFloat()

    fun toScreen(point: PhotoPoint): Offset {
        val (x, y) = crop.onShown(point.x, point.y, size)
        return Offset(place.left + x.toFloat() * place.width, place.top + y.toFloat() * place.height)
    }

    /** Not only on the photo. */
    fun beside(at: Offset): PhotoPoint {
        val (x, y) = crop.onPhoto((at.x - place.left).toDouble() / place.width, (at.y - place.top).toDouble() / place.height, size)
        return PhotoPoint(x, y)
    }

    fun toPhoto(at: Offset) = beside(at).run { PhotoPoint(x.coerceIn(0.0, 1.0), y.coerceIn(0.0, 1.0)) }

    /** With its edges: the cross goes as far as there. */
    operator fun contains(at: Offset) = at in place.inflate(1f)

    /** From [at] to the line through these [points], which can be far from each other. */
    fun distance(points: List<PhotoPoint>, at: Offset): Float {
        val line = points.map(::toScreen)
        return line.zipWithNext { from, to ->
            val way = to - from
            val along = if (way == Offset.Zero) 0f else ((at - from).run { x * way.x + y * way.y } / way.getDistanceSquared()).coerceIn(0f, 1f)
            (from + way * along - at).getDistance()
        }.minOrNull() ?: (line[0] - at).getDistance()
    }

    /** In the measure of [handles], also beside the photo. */
    fun measured(at: Offset) = size.measure(beside(at))
    fun onScreen(measured: Offset) = toScreen(size.point(measured))

    /** From the units of a path on the photo. */
    private val matrix = Matrix().apply {
        val (origin, right, below) = listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0).map { (x, y) -> toScreen(PhotoPoint(x, y)) }
        val (width, height) = (size.width / long * UNITS).toFloat() to (size.height / long * UNITS).toFloat()
        setPolyToPoly(floatArrayOf(0f, 0f, width, 0f, 0f, height), 0, floatArrayOf(origin.x, origin.y, right.x, right.y, below.x, below.y), 0, 3)
    }

    private fun transformed(path: Path) = android.graphics.Path().also { path.asAndroidPath().transform(matrix, it) }

    // when the photo is close, a line across it is many times as long as the screen, and some phones do not draw such a one at all
    private fun android.graphics.Path.isTooLarge() = RectF().also { computeBounds(it, true) }.run { max(width(), height()) > 2 * screen.maxDimension }
    private val near = Rect(Offset.Zero, screen).inflate(screen.maxDimension / 8)

    /** An area; the edge of one that is much larger than the screen is a different one where that cannot be seen. */
    fun onScreen(area: Path): Path = transformed(area).apply {
        if (isTooLarge()) op(android.graphics.Path().apply { addRect(near.left, near.top, near.right, near.bottom, android.graphics.Path.Direction.CW) }, android.graphics.Path.Op.INTERSECT)
    }.asComposePath()

    /** The [line] through these [points], to be drawn with this [radius]. Without what is far from the screen, when it is long. */
    fun onScreen(line: Path, points: List<PhotoPoint>, radius: Float): Path {
        val all = transformed(line)
        if (!all.isTooLarge()) return all.asComposePath()
        val path = Path()
        var last: Offset? = null
        for ((from, to) in points.map(::toScreen).zipWithNext()) {
            val (start, end) = cut(from, to, radius) ?: continue
            if (start != last) path.moveTo(start.x, start.y)
            path.lineTo(end.x, end.y)
            last = end
        }
        return path
    }

    /** What of a line of this [radius] is on the screen or not far from it. */
    fun cut(from: Offset, to: Offset, radius: Float = 0f): Pair<Offset, Offset>? {
        val room = near.inflate(radius)
        val way = to - from
        var (start, end) = 0f to 1f
        for ((at, by, bounds) in listOf(Triple(from.x, way.x, room.left..room.right), Triple(from.y, way.y, room.top..room.bottom))) {
            if (by == 0f) {
                if (at !in bounds) return null
                continue
            }
            val (one, other) = (bounds.start - at) / by to (bounds.endInclusive - at) / by
            start = maxOf(start, minOf(one, other))
            end = minOf(end, maxOf(one, other))
        }
        return if (start > end) null else from + way * start to from + way * end
    }
}

/** Through the [points], for [PhotoPlace.onScreen]. */
fun line(points: List<PhotoPoint>, size: PhotoSize): Path = Path().apply {
    points.forEachIndexed { index, point ->
        val (x, y) = size.measure(point) * UNITS.toFloat()
        if (index == 0) moveTo(x, y)
        if (index > 0 || points.size == 1) lineTo(x, y)
    }
}

/** What is within [radius] of a line through the [points], for [PhotoPlace.onScreen]. */
fun outline(points: List<PhotoPoint>, radius: Double, size: PhotoSize): Path {
    val line = android.graphics.Path()
    val inUnits = points.map { size.measure(it) * UNITS.toFloat() }
    val r = (radius * UNITS).toFloat()
    if (inUnits.distinct().size < 2) return Path().apply { addOval(Rect(inUnits.first(), r)) }
    line.moveTo(inUnits[0].x, inUnits[0].y)
    inUnits.drop(1).forEach { line.lineTo(it.x, it.y) }
    val pen = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * r
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val around = android.graphics.Path().also { pen.getFillPath(line, it) }
    // without the edges inside of it, where the line crosses itself
    return android.graphics.Path(around).apply { op(around, android.graphics.Path.Op.UNION) }.asComposePath()
}

/** Turned by [angle] degrees, clockwise. */
fun ellipse(center: PhotoPoint, rx: Double, ry: Double, angle: Double, size: PhotoSize): Path {
    val middle = size.measure(center) * UNITS.toFloat()
    val (x, y) = (rx * UNITS).toFloat() to (ry * UNITS).toFloat()
    val path = android.graphics.Path().apply { addOval(middle.x - x, middle.y - y, middle.x + x, middle.y + y, android.graphics.Path.Direction.CW) }
    path.transform(Matrix().apply { setRotate(angle.toFloat(), middle.x, middle.y) })
    return path.asComposePath()
}

/** White with a dark edge, to be seen on any photo. */
fun DrawScope.seen(path: Path, strong: Boolean = false, dashed: Boolean = false) {
    val width = (if (strong) 2.5.dp else 1.25.dp).toPx()
    val dashes = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
    drawPath(path, Color.Black.copy(alpha = 0.55f), style = Stroke(width + 2.dp.toPx()))
    drawPath(path, Color.White, style = Stroke(width, pathEffect = dashes))
}

/** What one finger does with a tool on the photo. */
interface ToolTouch {
    /** Down at [at], and it may still become anything. */
    fun down(at: Offset) {}
    fun tap(at: Offset) {}

    /** It moves, and came down at [from]. */
    fun move(from: Offset, to: Offset) {}

    /** After [move] it lifted, or it was taken away: by a second one, or by the system for a gesture of its own. */
    fun end(finished: Boolean) {}
}

/** One finger works with the tool; two move and enlarge the photo, and end what the first had begun. */
suspend fun PointerInputScope.toolGestures(zoom: () -> PhotoZoom, touch: () -> ToolTouch) = awaitEachGesture {
    val finger = awaitFirstDown()
    finger.consume()
    val tool = touch()
    var moving = false
    var ended = false
    fun end(finished: Boolean) {
        if (!ended) tool.end(finished)
        ended = true
    }
    try {
        tool.down(finger.position)
        while (true) {
            val event = awaitPointerEvent()
            if (event.changes.size > 1) {
                end(finished = false)
                val at = event.calculateCentroid(useCurrent = false)
                if (at != Offset.Unspecified) zoom().change(event.calculateZoom(), at, event.calculatePan())
            } else if (!ended) {
                val change = event.changes[0]
                moving = moving || (change.position - finger.position).getDistance() > viewConfiguration.touchSlop
                if (moving && !change.isConsumed) tool.move(finger.position, change.position)
                if (!change.pressed) {
                    val lifted = change.changedToUp()
                    if (lifted && !moving) tool.tap(finger.position)
                    end(finished = lifted)
                }
            }
            event.changes.forEach { it.consume() }
            if (event.changes.none { it.pressed }) break
        }
    } finally {
        // the photo went away under the finger, as when the phone turns
        end(finished = false)
    }
}
