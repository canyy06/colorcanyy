package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Control
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The point stays this far inside the wheel. */
private val Edge = 10.dp

/**
 * A hue and a saturation as one point: the angle is the hue, the distance from the middle the saturation. As on a slider, a
 * finger moves the point from where it is and a tap changes nothing; a double tap resets [all] of the region. The sliders below
 * it do the same for a keyboard and a screen reader.
 */
@Composable
fun ColorWheel(name: String, hue: Control, saturation: Control, all: Set<String>, locale: Locale, actions: SliderActions, modifier: Modifier = Modifier) {
    val (hueSpec, satSpec) = hue.spec to saturation.spec
    val point by rememberUpdatedState(hue.value to saturation.value)
    val currentActions by rememberUpdatedState(actions)
    val currentAll by rememberUpdatedState(all)
    val view = LocalView.current
    val edge = MaterialTheme.colorScheme.outline
    val ids = remember(hueSpec, satSpec) { setOf(hueSpec.id, satSpec.id) }
    val reset = stringResource(R.string.reset)
    val state = stringResource(
        R.string.wheel_state, hueSpec.format(hue.value, locale), satSpec.format(saturation.value, locale),
    )

    /** From the middle, in parts of the radius. */
    fun offset(point: Pair<Double, Double>): Offset {
        val angle = point.first / 180 * PI
        val distance = point.second / satSpec.max
        return Offset((cos(angle) * distance).toFloat(), (-sin(angle) * distance).toFloat())
    }

    Canvas(
        modifier
            .size(160.dp)
            .clearAndSetSemantics {
                contentDescription = name
                stateDescription = state
                customActions = listOf(CustomAccessibilityAction(reset) { currentActions.reset(currentAll) })
            }
            .pointerInput(ids) {
                detectTapGestures(onDoubleTap = { if (currentActions.reset(currentAll)) view.tick() })
            }
            .pointerInput(ids) {
                var position = Offset.Zero
                var shown = point
                var moving = false
                try {
                    detectDragGestures(
                        onDragStart = {
                            shown = point
                            position = offset(shown)
                            moving = false
                        },
                        onDragEnd = { currentActions.endDrag(ids) },
                        onDragCancel = { currentActions.endDrag(ids) },
                    ) { change, moved ->
                        change.consume()
                        // until this finger is the one that moves it, the sliders can
                        if (!moving && shown != point) {
                            shown = point
                            position = offset(shown)
                        }
                        position += moved / (size.width / 2f - Edge.toPx())
                        position /= position.getDistance().coerceAtLeast(1f)
                        val sat = satSpec.snap(position.getDistance() * satSpec.max)
                        val degrees = hueSpec.snap((atan2(-position.y, position.x) / PI * 180 + 360) % 360)
                        // the middle has no angle: the hue stays what it was
                        val next = (if (sat == 0.0) shown.first else degrees % 360) to sat
                        if (next != shown) {
                            moving = currentActions.drag(mapOf(hueSpec.id to next.first, satSpec.id to next.second))
                            if (moving) {
                                if (satSpec.isLandmark(shown.second, sat) && sat != shown.second) view.tick()
                                shown = next
                            } else {
                                position = offset(shown)
                            }
                        }
                    }
                } finally {
                    currentActions.endDrag(ids)
                }
            },
    ) {
        // the angle grows against the clock, the gradient with it
        drawCircle(Brush.sweepGradient(Hues.asReversed()))
        drawCircle(Brush.radialGradient(listOf(Color.Gray, Color.Gray.copy(alpha = 0f))))
        drawCircle(edge, size.minDimension / 2 - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
        drawCircle(Color.White, 2.dp.toPx())
        val puck = center + offset(hue.value to saturation.value) * (size.minDimension / 2 - Edge.toPx())
        drawCircle(Color.White, 9.dp.toPx(), puck)
        drawCircle(Color.hsv((hue.value % 360).toFloat(), (saturation.value / satSpec.max).toFloat(), 1f), 6.dp.toPx(), puck)
        drawCircle(Color.Black, 9.dp.toPx(), puck, style = Stroke(1.dp.toPx()))
    }
}
