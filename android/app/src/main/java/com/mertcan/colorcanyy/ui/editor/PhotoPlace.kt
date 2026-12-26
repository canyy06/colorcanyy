package com.mertcan.colorcanyy.ui.editor

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PathMeasure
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
import com.mertcan.colorcanyy.data.PhotoFrame
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.PhotoSize
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Lengths on the photo are parts of its longer side. A [Path] on it has so many units for that, or its curves would be coarse. */
private const val UNITS = 2000

/** On a photo that a lens has bent a line is made of pieces of this length, and of shorter ones when it is closer. */
private const val PIECE = 0.02f

/** Where the whole photo is on the [screen], of which the shown one lies at [place]: turned, mirrored and larger than that. */
class PhotoPlace(val place: Rect, private val frame: PhotoFrame, private val screen: Size) {
    private val size = frame.size
    private val long = max(size.width, size.height)

    /** The longer side of the whole photo in pixels of the screen. */
    val scale = (place.width / (frame.crop.rect.width * size.width) * long).toFloat()

    /** As long as it can be without its corners being seen. */
    private val piece = PIECE * sqrt(min(1f, screen.maxDimension / scale))

    /** Null where the photo has no place for it, see [PhotoFrame.onShown]. */
    fun toScreen(point: PhotoPoint): Offset? =
        frame.onShown(point)?.run { Offset(place.left + x.toFloat() * place.width, place.top + y.toFloat() * place.height) }

    /** Not only on the photo. */
    fun beside(at: Offset): PhotoPoint = shown(at).let { (x, y) -> frame.onPhoto(x, y) }

    /** For a brush, see [PhotoFrame.inReach]. */
    fun inReach(at: Offset): PhotoPoint = shown(at).let { (x, y) -> frame.inReach(x, y) }

    private fun shown(at: Offset) = (at.x - place.left).toDouble() / place.width to (at.y - place.top).toDouble() / place.height

    fun toPhoto(at: Offset) = beside(at).run { PhotoPoint(x.coerceIn(0.0, 1.0), y.coerceIn(0.0, 1.0)) }

    /** With its edges: the cross goes as far as there. */
    operator fun contains(at: Offset) = at in place.inflate(1f)

    /** From [at] to the line through these [points], which can be far from each other. */
    fun distance(points: List<PhotoPoint>, at: Offset): Float {
        val line = through(points)
        return line.zipWithNext { from, to ->
            if (from == null || to == null) return@zipWithNext Float.MAX_VALUE
            val way = to - from
            val along = if (way == Offset.Zero) 0f else ((at - from).run { x * way.x + y * way.y } / way.getDistanceSquared()).coerceIn(0f, 1f)
            (from + way * along - at).getDistance()
        }.minOrNull() ?: line[0]?.let { (it - at).getDistance() } ?: Float.MAX_VALUE
    }

    /** In the measure of [handles], also beside the photo. */
    fun measured(at: Offset) = size.measure(beside(at))
    fun onScreen(measured: Offset) = toScreen(size.point(measured))

    /** What a line through the [points] goes through on the screen; null where that has no place for it. */
    private fun through(points: List<PhotoPoint>): List<Offset?> {
        if (!frame.isBent) return points.map(::toScreen)
        return points.zipWithNext().flatMap { (from, to) ->
            val (start, way) = size.measure(from).let { it to size.measure(to) - it }
            val pieces = ceil(way.getDistance() / piece).toInt().coerceAtLeast(1)
            (0 until pieces).map { onScreen(start + way * (it.toFloat() / pieces)) }
        } + toScreen(points.last())
    }

    /** From the units of a path on the photo; null when no matrix can do that. */
    private val matrix = if (frame.isBent) {
        null
    } else {
        val corners = listOf(PhotoPoint(0.0, 0.0), PhotoPoint(1.0, 0.0), PhotoPoint(0.0, 1.0)).mapNotNull(::toScreen).flatMap { listOf(it.x, it.y) }
        val (width, height) = (size.width / long * UNITS).toFloat() to (size.height / long * UNITS).toFloat()
        Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, width, 0f, 0f, height), 0, corners.toFloatArray(), 0, 3) }
    }

    /** The same for the [line] of a brush, which on a bent photo is made of places on the shown one. */
    private val lineMatrix = matrix ?: Matrix().apply {
        setScale(place.width / UNITS.toFloat(), place.height / UNITS.toFloat())
        postTranslate(place.left, place.top)
    }

    private fun transformed(path: Path) = android.graphics.Path().also { if (matrix == null) bent(path, it) else path.asAndroidPath().transform(matrix, it) }

    /** Each point of the [path] goes to its own place. */
    private fun bent(path: Path, to: android.graphics.Path) {
        val contour = PathMeasure(path.asAndroidPath(), false)
        val at = FloatArray(2)
        do {
            val pieces = ceil(contour.length / (piece * UNITS)).toInt().coerceIn(48, 2000)
            var drawing = false
            for (piece in 0..pieces) {
                val point = if (contour.getPosTan(contour.length * piece / pieces, at, null)) onScreen(Offset(at[0], at[1]) / UNITS.toFloat()) else null
                when {
                    point == null -> {}
                    drawing -> to.lineTo(point.x, point.y)
                    else -> to.moveTo(point.x, point.y)
                }
                drawing = point != null
            }
        } while (contour.nextContour())
    }

    // when the photo is close, a line across it is many times as long as the screen, and some phones do not draw such a one at all
    private fun android.graphics.Path.isTooLarge() = RectF().also { computeBounds(it, true) }.run { max(width(), height()) > 2 * screen.maxDimension }
    private val near = Rect(Offset.Zero, screen).inflate(screen.maxDimension / 8)

    /** An area; the edge of one that is much larger than the screen is a different one where that cannot be seen. */
    fun onScreen(area: Path): Path = transformed(area).apply {
        if (isTooLarge()) op(android.graphics.Path().apply { addRect(near.left, near.top, near.right, near.bottom, android.graphics.Path.Direction.CW) }, android.graphics.Path.Op.INTERSECT)
    }.asComposePath()

    /** The [line] through these [points] of a brush, to be drawn with this [radius]. Without what is far from the screen, when it is long. */
    fun onScreen(line: Path, points: List<PhotoPoint>, radius: Float): Path =
        android.graphics.Path().also { line.asAndroidPath().transform(lineMatrix, it) }.takeUnless { it.isTooLarge() }?.asComposePath()
            ?: near(points.mapNotNull(::toScreen), radius)

    /** The line through these [points] of the photo, as far as it is on the screen or not far from it. */
    fun onScreen(points: List<PhotoPoint>): Path = near(through(points))

    private fun near(line: List<Offset?>, radius: Float = 0f): Path {
        val path = Path()
        var last: Offset? = null
        for ((from, to) in line.zipWithNext()) {
            if (from == null || to == null) continue
            val (start, end) = cut(from, to, radius) ?: continue
            if (start != last) path.moveTo(start.x, start.y)
            path.lineTo(end.x, end.y)
            last = end
        }
        return path
    }

    private fun cut(from: Offset, to: Offset, radius: Float): Pair<Offset, Offset>? {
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

/**
 * The way of a brush through the [points], for [PhotoPlace.onScreen]. From one to the next the engine paints straight on the shown
 * photo, also on a bent one, where it leaves out those that have no place.
 */
fun line(points: List<PhotoPoint>, frame: PhotoFrame): Path = Path().apply {
    val places = if (frame.isBent) points.mapNotNull { frame.onShown(it)?.run { Offset(x.toFloat(), y.toFloat()) } } else points.map(frame.size::measure)
    places.forEachIndexed { index, place ->
        val (x, y) = place * UNITS.toFloat()
        if (index == 0) moveTo(x, y)
        if (index > 0 || places.size == 1) lineTo(x, y)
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
