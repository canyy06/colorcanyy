package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.BrushStroke
import com.mertcan.colorcanyy.data.Masks
import com.mertcan.colorcanyy.data.Painted
import com.mertcan.colorcanyy.data.PhotoPoint
import java.util.IdentityHashMap
import kotlin.math.roundToLong

/** What was painted for a mask. One finger paints on it or erases; for a keyboard and a screen reader there is a cross that does. */
@Composable
fun BrushCanvas(masks: Masks, painted: Painted, sizing: Boolean, zoom: PhotoZoom, viewModel: EditorViewModel, modifier: Modifier = Modifier) {
    val area = zoom.area
    val place = remember(area, zoom.now, masks.frame) { area?.let { PhotoPlace(it.place(zoom.now), masks.frame, it.screen) } }
    fun now() = viewModel.state.value.masks
    val currentPlace by rememberUpdatedState(place)
    val currentZoom by rememberUpdatedState(zoom)
    val cross = rememberCross(zoom, place)
    val isCrossSeen = cross.isSeen()

    /** The shape before the next stroke, and that stroke from [at] on. */
    fun begin(at: Offset): Pair<Painted, BrushStroke>? {
        val place = currentPlace ?: return null
        val shape = now().shape as? Painted ?: return null
        if (!now().placed || at !in place) return null
        return shape to now().stroke(place.point(at))
    }

    fun Painted.plus(stroke: BrushStroke) = viewModel.moveShape(Painted(strokes + stroke))

    fun dab(at: Offset) {
        val (before, stroke) = begin(at) ?: return
        before.plus(stroke)
        viewModel.endShape()
    }

    // a stroke is made of many points and stays the same: only the one that a finger is on has to be made again
    val lines = remember(masks.frame) { IdentityHashMap<BrushStroke, Path>() }
    val paths = remember(painted, masks.frame) {
        val known = IdentityHashMap(lines)
        lines.clear()
        painted.strokes.map { stroke -> stroke to (known[stroke] ?: line(stroke.points, masks.frame)).also { lines[stroke] = it } }
    }
    val erases = masks.erases
    val isTipSeen = isTipSeen(sizing, masks.brush.size, masks.brush.feather)
    Canvas(
        modifier
            .clipToBounds()
            .systemGestureExclusion()
            .worksAt(cross, zoom, stringResource(R.string.mask_brush_help), stringResource(if (erases) R.string.mask_erase_here else R.string.mask_paint_here), ::dab, pluralStringResource(R.plurals.mask_strokes, painted.strokes.size, painted.strokes.size))
            .pointerInput(Unit) {
                toolGestures({ currentZoom }, {
                    object : ToolTouch {
                        // where the photo was when the finger came down; not named like the canvas's own place, which Kotlin would take here
                        // instead: that is the one from when the tool was opened
                        private val placeThen = currentPlace
                        private var begun: Pair<Painted, BrushStroke>? = null
                        private var last = Offset.Unspecified
                        private val target = now().target
                        private var painting = false

                        private fun paint(before: Painted, stroke: BrushStroke) {
                            // the finger can still be down when there is another shape
                            if (!painting && now().target != target) return
                            painting = before.plus(stroke) || painting
                        }

                        override fun down(at: Offset) {
                            begun = begin(at)
                            last = at
                        }

                        override fun tap(at: Offset) {
                            val (before, stroke) = begun ?: return
                            paint(before, stroke)
                        }

                        override fun move(from: Offset, to: Offset) {
                            val (before, stroke) = begun ?: return
                            val placeThen = placeThen ?: return
                            // closer together they would only make everything slower
                            val least = maxOf(stroke.size.toFloat() * placeThen.scale / 4, viewConfiguration.touchSlop / 4)
                            if (stroke.points.size > 1 && (to - last).getDistance() < least) return
                            last = to
                            val longer = stroke.copy(points = stroke.points + placeThen.point(to))
                            begun = before to longer
                            paint(before, longer)
                        }

                        override fun end(finished: Boolean) {
                            val (before, _) = begun ?: return
                            // a second finger came: it was to move the photo
                            if (!finished && painting) viewModel.moveShape(before)
                            viewModel.endShape()
                        }
                    }
                })
            },
    ) {
        if (place == null || !masks.placed) return@Canvas
        clipRect(place.place.left, place.place.top, place.place.right, place.place.bottom) {
            outline(
                paths.mapNotNull { (stroke, path) ->
                    val radius = stroke.size.toFloat() * place.scale
                    if (stroke.points.size == 1) place.toScreen(stroke.points[0])?.let { Line(null, it, radius, stroke.erase) }
                    else Line(place.onScreen(path, stroke.points, radius), Offset.Zero, radius, stroke.erase)
                },
            )
        }
        if (isTipSeen) tip(place.place, masks.brush.size.toFloat() * place.scale, masks.brush.feather, dashed = erases)
        if (isCrossSeen) {
            cross.onScreen()?.let {
                val radius = masks.brush.size.toFloat() * place.scale
                seen(Path().apply { addOval(Rect(it, radius)) }, dashed = erases)
                cross(it)
            }
        }
    }
}

/** Finer than a pixel of any photo, and short to write: the engine gets all strokes each time. */
private fun PhotoPlace.point(at: Offset) = inReach(at).run { PhotoPoint((x * 1e5).roundToLong() / 1e5, (y * 1e5).roundToLong() / 1e5) }

/** The middle of a stroke on the screen; the [path] is null for a dab, which is only at one place. */
private class Line(val path: Path?, val dab: Offset, val radius: Float, val erases: Boolean)

/** The edge of what the [lines] cover together, each on top of those before it. */
private fun DrawScope.outline(lines: List<Line>) {
    if (lines.isEmpty()) return
    val (width, dark) = 1.5.dp.toPx() to 1.dp.toPx()
    edge(lines, Color.Black.copy(alpha = 0.55f), outside = dark, inside = width + dark)
    edge(lines, Color.White, outside = 0f, inside = width)
}

/** The longest side of a shape, in pixels, that every phone draws. */
private const val LARGEST_SHAPE = 4096f

/** Android 9 leaves out what is larger than that, as the thickest brush is on a photo that is close: it is drawn smaller, and enlarged. */
private fun DrawScope.stroke(path: Path, radius: Float, blend: BlendMode) {
    val times = ((path.getBounds().maxDimension + 2 * radius) / LARGEST_SHAPE).coerceAtLeast(1f)
    val smaller = if (times == 1f) path else Path().apply { addPath(path); transform(Matrix().apply { scale(1 / times, 1 / times) }) }
    scale(times, pivot = Offset.Zero) {
        drawPath(smaller, Color.Black, style = Stroke(2 * radius / times, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = blend)
    }
}

/** What the lines cover when they are thicker by [outside], without what they cover when they are thinner by [inside]. */
private fun DrawScope.edge(lines: List<Line>, color: Color, outside: Float, inside: Float) {
    val all = Rect(0f, 0f, size.width, size.height)
    fun cover(more: Float) = lines.forEach { line ->
        val radius = line.radius + if (line.erases) -more else more
        val blend = if (line.erases) BlendMode.Clear else BlendMode.SrcOver
        when {
            radius <= 0 -> Unit
            // a line without a length is not drawn everywhere
            line.path == null -> drawCircle(Color.Black, radius, line.dab, blendMode = blend)
            else -> stroke(line.path, radius, blend)
        }
    }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(all, Paint().apply { alpha = color.alpha })
        cover(outside)
        canvas.saveLayer(all, Paint().apply { blendMode = BlendMode.DstOut })
        cover(-inside)
        canvas.restore()
        // only the edge is left, black: now in its color
        drawRect(color.copy(alpha = 1f), blendMode = BlendMode.SrcIn)
        canvas.restore()
    }
}
