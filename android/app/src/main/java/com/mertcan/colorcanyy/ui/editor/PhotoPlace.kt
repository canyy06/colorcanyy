package com.mertcan.colorcanyy.ui.editor

import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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

/** Where the whole photo is on the screen, of which the cropped one lies at [place]: turned, mirrored and larger than that. */
class PhotoPlace(val place: Rect, private val crop: Crop, private val size: PhotoSize) {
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

    /** In the measure of [handles], also beside the photo. */
    fun measured(at: Offset) = size.measure(beside(at))
    fun onScreen(measured: Offset) = toScreen(size.point(measured))

    /** From the units of a path on the photo. */
    private val matrix = Matrix().apply {
        val (origin, right, below) = listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0).map { (x, y) -> toScreen(PhotoPoint(x, y)) }
        val (width, height) = (size.width / long * UNITS).toFloat() to (size.height / long * UNITS).toFloat()
        setPolyToPoly(floatArrayOf(0f, 0f, width, 0f, 0f, height), 0, floatArrayOf(origin.x, origin.y, right.x, right.y, below.x, below.y), 0, 3)
    }

    fun onScreen(path: Path): Path = android.graphics.Path().also { path.asAndroidPath().transform(matrix, it) }.asComposePath()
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
