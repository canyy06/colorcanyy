package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.CurveChannel
import com.mertcan.colorcanyy.data.CurvePoint
import com.mertcan.colorcanyy.data.LEVELS
import com.mertcan.colorcanyy.data.ToneCurve
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlin.math.roundToInt

@get:StringRes
val CurveChannel.title
    get() = when (this) {
        CurveChannel.Rgb -> R.string.curve_rgb
        CurveChannel.Red -> R.string.band_red
        CurveChannel.Green -> R.string.band_green
        CurveChannel.Blue -> R.string.band_blue
    }

/** Around the curve, so that the points at its corners are whole. */
private val Margin = 12.dp

/** As far from a point a finger still takes it. */
private val Reach = 20.dp

/** As far from the square a finger takes its point away. */
private val Away = 24.dp

/** Where the curve is in a square of this [size]. */
private class Plot(size: Size, density: Density) {
    private val margin = with(density) { Margin.toPx() }
    val area = Rect(margin, margin, size.width - margin, size.height - margin)

    fun at(x: Double, y: Double) = Offset(area.left + x.toFloat() * area.width, area.bottom - y.toFloat() * area.height)
    fun at(point: CurvePoint) = at(point.x, point.y)
    fun point(at: Offset) = CurvePoint(((at.x - area.left) / area.width).toDouble(), ((area.bottom - at.y) / area.height).toDouble())
}

/** What a finger, a key or a screen reader does to the curve of a [channel], and the point it does that to. */
private class CurveHand(private val channel: CurveChannel, private val viewModel: EditorViewModel, held: MutableState<Int?>) {
    var selected by held

    /** Not the one on the screen: a finger and a held key can be faster than that. */
    val curve get() = viewModel.state.value.curves[channel] ?: ToneCurve()
    private val index get() = selected?.takeIf { it in curve.points.indices }

    private fun put(next: ToneCurve?): Boolean {
        val before = curve.points
        if (next == null || !viewModel.setCurve(channel, next)) return false
        selected = next.points.indexOfFirst { it !in before }.takeIf { it >= 0 }
        return true
    }

    fun add(point: CurvePoint) = put(curve.with(point))
    fun addOne() = put(curve.withOneMore())
    fun delete() = put(index?.let { curve.without(it) })

    fun reset(): Boolean {
        if (!viewModel.setCurve(channel, ToneCurve(), reset = true)) return false
        selected = null
        return true
    }

    /** Selects the next point or, with -1, the one before. */
    fun go(by: Int) {
        val count = curve.points.size
        selected = ((index ?: if (by > 0) -1 else count) + by + count) % count
    }

    /** By so many levels, until [end]. False where the point cannot go any further, or none is selected. */
    fun move(x: Int, y: Int): Boolean {
        val (index, from) = (index ?: return false) to curve
        val next = from.moved(index, from.points[index].let { CurvePoint(it.x + x.toDouble() / LEVELS, it.y + y.toDouble() / LEVELS) })
        if (next == from) return false
        show(next)
        return true
    }

    fun show(next: ToneCurve) = viewModel.moveCurve(channel, next)
    fun end() = viewModel.endCurve()
}

/**
 * The curve of a [channel] through its points. A tap beside them adds one; a finger moves one, and takes it away beyond the edge of
 * the square, as a double tap does. Elsewhere it scrolls the panel.
 */
@Composable
fun CurvePanel(channel: CurveChannel, curve: ToneCurve, viewModel: EditorViewModel, say: (String) -> Unit) {
    val resources = LocalResources.current
    val held = rememberSaveable { mutableStateOf<Int?>(null) }
    val hand = remember(viewModel) { CurveHand(channel, viewModel, held) }
    val point = hand.selected?.let(curve.points::getOrNull)

    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Spacing.medium, vertical = Spacing.small)) {
        val side = (maxWidth - 168.dp).coerceIn(160.dp, 184.dp)
        // beside each other they fit in the panel; the values are out of the finger's way there, and the panel can be scrolled by them
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.medium), verticalAlignment = Alignment.CenterVertically) {
            CurveSquare(channel, curve, hand, Modifier.size(side))
            Column(Modifier.weight(1f), Arrangement.spacedBy(Spacing.small)) {
                Text(
                    if (point == null) stringResource(R.string.curve_help) else stringResource(R.string.curve_values, point.x.level(), point.y.level()),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
                TextButton(
                    { if (hand.reset()) say(resources.getString(R.string.region_reset, resources.getString(R.string.section_curve))) },
                    Modifier.focusRing(),
                    enabled = curve != ToneCurve(),
                ) { Text(stringResource(R.string.curve_reset)) }
            }
        }
    }
}

private fun Double.level() = (this * LEVELS).roundToInt()

@Composable
private fun CurveSquare(
    channel: CurveChannel,
    curve: ToneCurve,
    hand: CurveHand,
    modifier: Modifier,
) {
    val view = LocalView.current
    var focused by remember { mutableStateOf(false) }
    val name = stringResource(R.string.curve_name, stringResource(channel.title))
    val selected = hand.selected?.takeIf { it in curve.points.indices }
    val state = if (selected == null) {
        stringResource(R.string.curve_points, curve.points.size)
    } else {
        val point = curve.points[selected]
        stringResource(R.string.curve_point_state, selected + 1, curve.points.size, point.x.level(), point.y.level())
    }
    val actions = buildList<Pair<Int, () -> Boolean>> {
        add(R.string.curve_point_next to { hand.go(1).let { true } })
        add(R.string.curve_point_previous to { hand.go(-1).let { true } })
        add(R.string.curve_point_add to hand::addOne)
        if (selected != null) {
            fun far(x: Int, y: Int) = hand.move(5 * x, 5 * y).also { hand.end() }
            add(R.string.crop_move_up to { far(0, 1) })
            add(R.string.crop_move_down to { far(0, -1) })
            add(R.string.crop_move_left to { far(-1, 0) })
            add(R.string.crop_move_right to { far(1, 0) })
            if (!curve.isEnd(selected)) add(R.string.curve_point_delete to hand::delete)
        }
    }.map { (label, action) -> CustomAccessibilityAction(stringResource(label), action) }

    val scheme = MaterialTheme.colorScheme
    val line = when (channel) {
        CurveChannel.Rgb -> scheme.onSurface
        CurveChannel.Red -> BandColors[0]
        CurveChannel.Green -> BandColors[3]
        CurveChannel.Blue -> BandColors[5]
    }

    Canvas(
        modifier
            .systemGestureExclusion()
            .focusRing()
            .onFocusChanged {
                if (focused && !it.isFocused) hand.end()
                focused = it.isFocused
            }
            .onKeyEvent { event ->
                val arrow = when (event.key) {
                    Key.DirectionLeft -> -1 to 0
                    Key.DirectionRight -> 1 to 0
                    Key.DirectionUp -> 0 to 1
                    Key.DirectionDown -> 0 to -1
                    else -> null
                }
                if (arrow != null) {
                    // where it cannot go any further, an arrow goes on to the next button
                    if (event.type == KeyEventType.KeyDown) return@onKeyEvent hand.move(arrow.first, arrow.second)
                    hand.end()
                    return@onKeyEvent true
                }
                val action: () -> Unit = when (event.key) {
                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> { -> hand.go(1) }
                    Key.Plus, Key.Equals, Key.NumPadAdd -> { -> hand.addOne() }
                    Key.Delete, Key.Backspace -> { -> hand.delete() }
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyUp) action()
                true
            }
            .focusable()
            .semantics {
                contentDescription = name
                stateDescription = state
                customActions = actions
            }
            .pointerInput(Unit) {
                /** The point of the last tap, and when that was: a new one is not taken away by the second tap of two. */
                var tapped: Pair<CurvePoint, Long>? = null
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val plot = Plot(size.toSize(), this)
                    val from = hand.curve
                    fun distance(index: Int) = (plot.at(from.points[index]) - down.position).getDistance()
                    val index = from.points.indices.minBy(::distance)
                    if (distance(index) > Reach.toPx()) {
                        tapped = null
                        // null when the panel scrolls instead
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        up.consume()
                        hand.add(plot.point(down.position))
                        return@awaitEachGesture
                    }
                    down.consume()
                    hand.selected = index
                    val point = from.points[index]
                    /** Where the finger was once this was no tap any more. */
                    var start: Offset? = null
                    var shown = from
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val at = change.position
                            if (start == null && (at - down.position).getDistance() > viewConfiguration.touchSlop) start = at
                            val moved = start?.let { at - it }
                            if (moved != null) {
                                val away = size.toSize().toRect().inflate(Away.toPx())
                                val next = from.without(index)?.takeIf { at !in away } ?: from.moved(index, plot.point(plot.at(point) + moved))
                                if (next != shown && hand.show(next)) {
                                    if (next.points.size != shown.points.size) view.tick()
                                    hand.selected = index.takeIf { next.points.size == from.points.size }
                                    shown = next
                                }
                                tapped = null
                            } else if (change.changedToUp()) {
                                val twice = tapped?.let { (last, time) -> last == point && down.uptimeMillis - time < viewConfiguration.doubleTapTimeoutMillis } == true
                                tapped = (point to change.uptimeMillis).takeUnless { twice }
                                if (twice && hand.delete()) view.tick()
                            }
                            change.consume()
                            if (!change.pressed) break
                        }
                    } finally {
                        // also when the square went away under the finger, as when the phone turns
                        hand.end()
                    }
                }
            },
    ) {
        val plot = Plot(size, this)
        for (quarter in 0..4) {
            val at = quarter / 4.0
            drawLine(scheme.outlineVariant, plot.at(at, 0.0), plot.at(at, 1.0), 1.dp.toPx())
            drawLine(scheme.outlineVariant, plot.at(0.0, at), plot.at(1.0, at), 1.dp.toPx())
        }
        drawLine(scheme.outline, plot.at(0.0, 0.0), plot.at(1.0, 1.0), 1.dp.toPx())
        val path = Path()
        val steps = plot.area.width.roundToInt().coerceAtLeast(1)
        for (step in 0..steps) {
            val x = step.toDouble() / steps
            val at = plot.at(x, curve.valueAt(x).coerceIn(0.0, 1.0))
            if (step == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
        }
        drawPath(path, line, style = Stroke(2.dp.toPx()))
        curve.points.forEachIndexed { index, point ->
            val at = plot.at(point.x, point.y.coerceIn(0.0, 1.0))
            drawCircle(if (index == selected) scheme.primary else scheme.surfaceContainer, 6.dp.toPx(), at)
            drawCircle(line, 6.dp.toPx(), at, style = Stroke(2.dp.toPx()))
        }
    }
}
