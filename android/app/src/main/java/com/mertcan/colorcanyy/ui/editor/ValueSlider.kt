package com.mertcan.colorcanyy.ui.editor

import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Control
import com.mertcan.colorcanyy.data.ControlSpec
import com.mertcan.colorcanyy.ui.theme.Spacing
import java.util.Locale
import kotlin.math.roundToInt

/** What a slider or a color wheel can ask for. */
interface SliderActions {
    /** The values move with a finger or a held key, until [endDrag]. False when they stay: another slider is held. */
    fun drag(values: Map<String, Double>): Boolean
    fun endDrag(ids: Set<String>)
    fun set(id: String, value: Double)

    /** False when nothing happens because a slider is held. */
    fun reset(ids: Set<String>): Boolean

    /** Opens the field a number is typed into. */
    fun type(id: String)
}

private fun SliderActions.drag(id: String, value: Double) = drag(mapOf(id to value))
private fun SliderActions.endDrag(id: String) = endDrag(setOf(id))
private fun SliderActions.reset(id: String) = reset(setOf(id))

/** The one short click for reaching a [isLandmark] and for a reset. */
fun View.tick() {
    ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.SEGMENT_TICK)
}

/**
 * One adjustment: its name, its value and a track. A finger moves the value from where it is, wherever on the row it is put
 * down; a tap changes nothing, a double tap resets and a tap on the value opens the number field.
 */
@Composable
fun ValueSlider(name: String, control: Control, locale: Locale, actions: SliderActions, modifier: Modifier = Modifier, fullName: String = name) {
    val spec = control.spec
    val value by rememberUpdatedState(control.value)
    val currentActions by rememberUpdatedState(actions)
    val view = LocalView.current
    var hasFocus by remember { mutableStateOf(false) }
    /** Where a held arrow key has brought the value: its repeats can be faster than the screen. */
    var held by remember { mutableStateOf<Double?>(null) }
    fun letGo() {
        held = null
        currentActions.endDrag(spec.id)
    }
    val text = spec.format(control.value, locale)
    val reset = stringResource(R.string.reset)
    val type = stringResource(R.string.type_value)
    val accent = MaterialTheme.colorScheme.primary
    val layoutDirection by rememberUpdatedState(LocalLayoutDirection.current)

    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .onFocusChanged {
                if (hasFocus && !it.isFocused) letGo()
                hasFocus = it.isFocused
            }
            .onKeyEvent { event ->
                val steps = when (event.key) {
                    Key.DirectionRight -> 1
                    Key.DirectionLeft -> -1
                    else -> 0
                }
                when {
                    !hasFocus -> false
                    steps != 0 && event.type == KeyEventType.KeyDown -> {
                        val next = spec.snap((held ?: value) + steps * spec.step)
                        if (currentActions.drag(spec.id, next)) held = next
                        true
                    }
                    steps != 0 -> letGo().let { true }
                    event.key in listOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter) && event.type == KeyEventType.KeyUp -> currentActions.type(spec.id).let { true }
                    else -> false
                }
            }
            .focusable()
            .clearAndSetSemantics {
                contentDescription = fullName
                stateDescription = text
                progressBarRangeInfo =
                    ProgressBarRangeInfo(control.value.toFloat(), spec.min.toFloat()..spec.max.toFloat(), ((spec.max - spec.min) / spec.step).roundToInt() - 1)
                setProgress { target ->
                    val snapped = spec.snap(target.toDouble())
                    (snapped != value).also { if (it) currentActions.set(spec.id, snapped) }
                }
                customActions = listOf(
                    CustomAccessibilityAction(reset) { currentActions.reset(spec.id) },
                    CustomAccessibilityAction(type) { currentActions.type(spec.id).let { true } },
                )
            }
            .then(if (hasFocus) Modifier.border(2.dp, accent, RoundedCornerShape(8.dp)) else Modifier)
            .pointerInput(spec) {
                detectTapGestures(
                    // the number is no button of its own: a double tap on it resets too, and the keyboard has one stop per slider
                    onTap = {
                        val fromNumberEdge = if (layoutDirection == LayoutDirection.Rtl) it.x else size.width - it.x
                        if (fromNumberEdge < 96.dp.toPx() && it.y < 48.dp.toPx()) currentActions.type(spec.id)
                    },
                    onDoubleTap = {
                        if (currentActions.reset(spec.id)) view.tick()
                    },
                )
            }
            .pointerInput(spec) {
                /** Along the track, from 0 to 1: finer than the steps of the value. */
                var position = 0.0
                var shown = 0.0
                var moving = false
                try {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            position = spec.positionOf(value)
                            shown = value
                            moving = false
                        },
                        onDragEnd = { currentActions.endDrag(spec.id) },
                        onDragCancel = { currentActions.endDrag(spec.id) },
                    ) { change, moved ->
                        change.consume()
                        // until this finger is the one that moves it, a color wheel can
                        if (!moving && shown != value) {
                            position = spec.positionOf(value)
                            shown = value
                        }
                        val track = size.width - 2 * Spacing.medium.toPx()
                        position = (position + moved / track).coerceIn(0.0, 1.0)
                        val next = spec.snap(spec.valueAt(position))
                        if (next != shown) {
                            moving = currentActions.drag(spec.id, next)
                            if (moving) {
                                if (spec.isLandmark(shown, next)) view.tick()
                                shown = next
                            } else {
                                // or it would jump by all of this once the other slider is let go
                                position = spec.positionOf(shown)
                            }
                        }
                    }
                } finally {
                    // the screen went away under the finger, as when the phone turns
                    currentActions.endDrag(spec.id)
                }
            },
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.medium), horizontalArrangement = Arrangement.spacedBy(Spacing.small)) {
            val style = MaterialTheme.typography.labelLarge
            Text(name, Modifier.weight(1f).padding(top = 12.dp), style = style)
            Text(
                text,
                Modifier.heightIn(min = 40.dp).padding(top = 12.dp),
                style = style.copy(fontFeatureSettings = "tnum"),
            )
        }
        Track(spec, control.value, accent, MaterialTheme.colorScheme.outline, behind = MaterialTheme.colorScheme.surfaceContainer)
    }
}

/** Reaching or passing the default, and arriving at an end. */
fun ControlSpec.isLandmark(from: Double, to: Double) =
    to == min || to == max || (from != default && (from - default) * (to - default) <= 0)

@Composable
private fun Track(spec: ControlSpec, value: Double, filled: Color, empty: Color, behind: Color) {
    val colors = remember(spec.track) { spec.track.colors() }
    // Up to the edges of the screen, where Android would take a finger on the handle for its back gesture. No higher than this:
    // an app gets no more than 200 dp of an edge.
    Canvas(Modifier.fillMaxWidth().height(24.dp).systemGestureExclusion().padding(horizontal = Spacing.medium)) {
        fun at(value: Double) = Offset(spec.positionOf(value).toFloat() * size.width, size.height / 2)
        if (colors == null) {
            drawLine(empty, at(spec.min), at(spec.max), 4.dp.toPx(), StrokeCap.Round)
            drawLine(filled, at(if (spec.signed) 0.0 else spec.min), at(value), 4.dp.toPx(), StrokeCap.Round)
        } else {
            // the edge is seen where a color is as dark as the panel
            drawLine(empty, at(spec.min), at(spec.max), 8.dp.toPx(), StrokeCap.Round)
            drawLine(Brush.horizontalGradient(colors), at(spec.min), at(spec.max), 6.dp.toPx(), StrokeCap.Round)
            drawCircle(behind, 12.dp.toPx(), at(value)) // keeps the handle apart from a color like its own
        }
        drawCircle(filled, 10.dp.toPx(), at(value))
    }
}
