package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlin.math.roundToInt

/** How much closer one press of a key or one action of a screen reader goes, and how far it moves. */
private const val CLOSER = 1.5f
private const val AWAY = 0.2f

/**
 * The photo where [zoom] puts it. Two fingers change that, one moves a photo that is close, two taps go to 100 % and back; a
 * keyboard and a screen reader have the same. The [preview] is there all the time, and the [detail] is drawn over its part.
 */
@Composable
fun PhotoView(
    preview: Bitmap,
    detail: Detail?,
    name: String?,
    zoom: PhotoZoom,
    /** A finger rests on the photo, or does not any more. */
    onHold: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(zoom)
    val hold by rememberUpdatedState(onHold)
    val image = remember(preview) { preview.asImageBitmap() }
    val sharp = remember(detail) { detail?.image?.asImageBitmap() }
    val state = zoom.percent?.let { stringResource(R.string.zoom_state, it) }
    val isFullNext = zoom.area?.let { it.close == it.full } == true
    val toggle = stringResource(if (zoom.isClose) R.string.zoom_fit else if (isFullNext) R.string.zoom_full else R.string.zoom_in)
    fun move(x: Int, y: Int) = zoom.area?.screen.let { it != null && zoom.change(1f, pan = Offset(-x * AWAY * it.width, -y * AWAY * it.height)) }
    val actions = buildList<Pair<Int, () -> Boolean>> {
        add(R.string.zoom_in to { zoom.change(CLOSER) })
        if (zoom.isClose) {
            add(R.string.zoom_out to { zoom.change(1 / CLOSER) })
            add(R.string.crop_move_left to { move(-1, 0) })
            add(R.string.crop_move_right to { move(1, 0) })
            add(R.string.crop_move_up to { move(0, -1) })
            add(R.string.crop_move_down to { move(0, 1) })
        }
    }.map { (label, action) -> CustomAccessibilityAction(stringResource(label), action) }

    Canvas(
        modifier
            .focusRing()
            .onKeyEvent { event ->
                if (event.key in listOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)) {
                    if (event.type == KeyEventType.KeyUp) zoom.toggle()
                    return@onKeyEvent true
                }
                val change: () -> Boolean = when (event.key) {
                    Key.Plus, Key.Equals, Key.NumPadAdd -> ({ zoom.change(CLOSER) })
                    Key.Minus, Key.NumPadSubtract -> ({ zoom.change(1 / CLOSER) })
                    Key.DirectionLeft -> ({ move(-1, 0) })
                    Key.DirectionRight -> ({ move(1, 0) })
                    Key.DirectionUp -> ({ move(0, -1) })
                    Key.DirectionDown -> ({ move(0, 1) })
                    else -> return@onKeyEvent false
                }
                // where the photo cannot go any further, an arrow goes on to the next button
                event.type == KeyEventType.KeyDown && change()
            }
            .focusable()
            .semantics {
                role = Role.Image
                name?.let { contentDescription = it }
                state?.let { stateDescription = it }
                onClick(toggle) {
                    zoom.toggle()
                    true
                }
                customActions = actions
            }
            .pointerInput(Unit) {
                photoGestures(
                    onHold = {
                        if (it) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        hold(it)
                    },
                    onDoubleTap = { current.toggle(it) },
                    canMove = { current.isClose },
                    onMove = { at, by, pan -> current.change(by, at, pan) },
                )
            },
    ) {
        val place = zoom.area?.place(zoom.now) ?: size.fitting(image.width, image.height)
        clipRect {
            draw(image, place)
            if (detail != null && sharp != null) {
                draw(
                    sharp,
                    Rect(
                        place.left + (detail.left * place.width).toFloat(), place.top + (detail.top * place.height).toFloat(),
                        place.left + (detail.right * place.width).toFloat(), place.top + (detail.bottom * place.height).toFloat(),
                    ),
                )
            }
        }
    }
}

private fun DrawScope.draw(image: ImageBitmap, place: Rect) {
    val start = IntOffset(place.left.roundToInt(), place.top.roundToInt())
    drawImage(image, dstOffset = start, dstSize = IntSize(place.right.roundToInt() - start.x, place.bottom.roundToInt() - start.y))
}

/** What the first finger turned out to do. */
private sealed interface Touch {
    class Tap(val up: PointerInputChange) : Touch
    class Move(val event: PointerEvent) : Touch
    data object Other : Touch
}

private suspend fun PointerInputScope.photoGestures(
    onHold: (Boolean) -> Unit,
    onDoubleTap: (Offset) -> Unit,
    canMove: () -> Boolean,
    onMove: (at: Offset, by: Float, pan: Offset) -> Unit,
) {
    var lastTap: PointerInputChange? = null
    awaitEachGesture {
        val finger = awaitFirstDown()
        val touch = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent()
                val changes = event.changes
                val change = changes.firstOrNull { it.id == finger.id }
                when {
                    change == null || changes.any { it.isConsumed } -> return@withTimeoutOrNull Touch.Other
                    changes.size > 1 -> return@withTimeoutOrNull Touch.Move(event)
                    change.changedToUp() -> return@withTimeoutOrNull Touch.Tap(change)
                    (change.position - finger.position).getDistance() > viewConfiguration.touchSlop -> return@withTimeoutOrNull Touch.Move(event)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            Touch.Other
        }
        val before = lastTap
        lastTap = null
        when (touch) {
            null -> {
                onHold(true)
                try {
                    do {
                        val changes = awaitPointerEvent().changes
                        changes.forEach { it.consume() }
                    } while (changes.any { it.pressed })
                } finally {
                    onHold(false)
                }
            }
            is Touch.Tap -> {
                val isSecond = before != null && touch.up.uptimeMillis - before.uptimeMillis < viewConfiguration.doubleTapTimeoutMillis * 2 &&
                    (touch.up.position - before.position).getDistance() < viewConfiguration.touchSlop * 4
                if (isSecond) onDoubleTap(touch.up.position) else lastTap = touch.up
            }
            is Touch.Move -> {
                var event = touch.event
                while (event.changes.any { it.pressed } && event.changes.none { it.isConsumed }) {
                    val at = event.calculateCentroid(useCurrent = false)
                    if (at != Offset.Unspecified && (event.changes.count { it.pressed } > 1 || canMove())) {
                        onMove(at, event.calculateZoom(), event.calculatePan())
                        event.changes.forEach { it.consume() }
                    }
                    event = awaitPointerEvent()
                }
            }
            Touch.Other -> {}
        }
    }
}

/** Above the sliders for sharpness and noise, which show what they do only at 100 %. */
@Composable
fun DetailHeader(zoom: PhotoZoom, say: (String) -> Unit) {
    val area = zoom.area ?: return
    // a small photo is shown with all of its detail anyway
    if (area.full <= 1) return
    val said = stringResource(R.string.zoom_state, if (zoom.isFull) (100 / area.full).roundToInt() else 100)
    Row(Modifier.fillMaxWidth().padding(start = Spacing.medium, end = Spacing.small), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.detail_hint),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            {
                zoom.glideTo(if (zoom.isFull) 1f else area.full)
                say(said)
            },
        ) { Text(stringResource(if (zoom.isFull) R.string.zoom_fit else R.string.zoom_full)) }
    }
}
