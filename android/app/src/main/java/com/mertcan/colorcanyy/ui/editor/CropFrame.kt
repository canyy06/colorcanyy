package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.Handle
import com.mertcan.colorcanyy.data.PhotoSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The lines in the frame while it is moved. */
enum class Guides(@StringRes val label: Int, val parts: Int) {
    Thirds(R.string.guides_thirds, 3),
    Grid(R.string.guides_grid, 8),
    Off(R.string.guides_off, 1),
}

/** Half of what a finger can take hold of. */
private val Reach = 24.dp

/** Where the photo is on the screen: all of it, however it is turned, with room for a finger around it. */
private class Placement(private val area: Size, private val crop: Crop, photo: PhotoSize, margin: Float) {
    private val angle = crop.angle / 180 * PI
    val scale = min(
        (area.width - 2 * margin) / (photo.width * cos(angle) + photo.height * abs(sin(angle))),
        (area.height - 2 * margin) / (photo.width * abs(sin(angle)) + photo.height * cos(angle)),
    ).toFloat().coerceAtLeast(0f)
    val width = (photo.width * scale).toFloat()
    val height = (photo.height * scale).toFloat()
    val middle = Offset(area.width / 2, area.height / 2)
    val mirrorX = if (crop.flipH) -1 else 1
    val mirrorY = if (crop.flipV) -1 else 1

    /** The frame as it looks. */
    val frame: Rect
        get() {
            fun x(part: Double) = middle.x + (part - 0.5).toFloat() * width * mirrorX
            fun y(part: Double) = middle.y + (part - 0.5).toFloat() * height * mirrorY
            val (x1, x2) = x(crop.rect.left) to x(crop.rect.right)
            val (y1, y2) = y(crop.rect.top) to y(crop.rect.bottom)
            return Rect(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))
        }

    /** What a finger put down at [point] takes hold of, as it looks: the nearest corner or side, else the frame. Null beside it. */
    fun handleAt(point: Offset, reach: Float): Handle? {
        val frame = frame
        if (point !in frame.inflate(reach)) return null
        // in a small frame the middle must stay free to move it: its corners and sides are held from outside then
        fun side(at: Float, low: Float, high: Float): Int {
            val inside = ((high - low) / 2 - reach).coerceIn(0f, reach)
            return if (at <= low + inside) -1 else if (at >= high - inside) 1 else 0
        }
        return Handle(side(point.x, frame.left, frame.right), side(point.y, frame.top, frame.bottom))
    }

    /** From how it looks to how the photo has it, or back. */
    fun mirrored(handle: Handle) = Handle(handle.x * mirrorX, handle.y * mirrorY)
}

/**
 * All of the photo with the crop's frame on it. A finger on a corner or side resizes the frame, one inside moves it. For a
 * keyboard the arrows move it, and plus and minus resize it; a screen reader has the same as actions.
 */
@Composable
fun CropFrame(
    image: Bitmap,
    crop: Crop,
    size: PhotoSize,
    guides: Guides,
    /** The frame is changed from elsewhere. */
    moving: Boolean,
    /** Changes the crop from what it was before the move, until [onEnd]. */
    onMove: (gesture: Any?, change: (Crop) -> Crop) -> Boolean,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentCrop by rememberUpdatedState(crop)
    val currentSize by rememberUpdatedState(size)
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    var dragging by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    /** Where a held key has brought the crop: its repeats can be faster than the screen. */
    var keyed by remember { mutableStateOf<Crop?>(null) }
    var keyGesture by remember { mutableStateOf<Any?>(null) }
    fun letGo() {
        keyed = null
        end()
    }

    /** As it looks: a mirrored photo's left is right. */
    fun Crop.moved(x: Int, y: Int, by: Double) =
        dragged(Handle.Inside, x * by * (if (flipH) -1 else 1), y * by * (if (flipV) -1 else 1), currentSize)

    val name = stringResource(R.string.crop_frame)
    fun percent(part: Double) = (part * 100).roundToInt().coerceIn(0, 100)
    val state = stringResource(
        R.string.crop_frame_state, percent(crop.rect.width), percent(crop.rect.height),
        percent(if (crop.flipH) 1 - crop.rect.right else crop.rect.left), percent(if (crop.flipV) 1 - crop.rect.bottom else crop.rect.top),
    )
    val actions = listOf<Pair<Int, Crop.() -> Crop>>(
        R.string.crop_larger to { resized(0.1, currentSize) },
        R.string.crop_smaller to { resized(-0.1, currentSize) },
        R.string.crop_move_left to { moved(-1, 0, 0.05) },
        R.string.crop_move_right to { moved(1, 0, 0.05) },
        R.string.crop_move_up to { moved(0, -1, 0.05) },
        R.string.crop_move_down to { moved(0, 1, 0.05) },
    ).map { (label, change) ->
        CustomAccessibilityAction(stringResource(label)) {
            val next = currentCrop.change()
            // at an edge there is nothing to do, and the screen reader says so
            (!next.looksLike(currentCrop) && move(null) { next }).also { end() }
        }
    }
    val photo = remember(image) { image.asImageBitmap() }
    val reach = with(LocalDensity.current) { Reach.toPx() }
    fun placementIn(area: IntSize) = Placement(area.toSize(), currentCrop, currentSize, reach)

    /** Keeps the edges of the screen for the app, a finger's height at a part of the frame. */
    fun Modifier.exclusionAt(y: (Rect) -> Float) = systemGestureExclusion {
        val at = y(placementIn(it.size).frame)
        Rect(0f, at - reach, it.size.width.toFloat(), at + reach)
    }

    Canvas(
        modifier
            .onFocusChanged {
                if (focused && !it.isFocused) letGo()
                focused = it.isFocused
            }
            .onKeyEvent { event ->
                val change: (Crop.() -> Crop) = when (event.key) {
                    Key.DirectionLeft -> ({ moved(-1, 0, 0.01) })
                    Key.DirectionRight -> ({ moved(1, 0, 0.01) })
                    Key.DirectionUp -> ({ moved(0, -1, 0.01) })
                    Key.DirectionDown -> ({ moved(0, 1, 0.01) })
                    Key.Plus, Key.Equals, Key.NumPadAdd -> ({ resized(0.02, currentSize) })
                    Key.Minus, Key.NumPadSubtract -> ({ resized(-0.02, currentSize) })
                    else -> return@onKeyEvent false
                }
                if (event.type != KeyEventType.KeyDown) {
                    val held = keyed != null
                    letGo()
                    return@onKeyEvent held
                }
                val from = keyed ?: currentCrop
                val next = from.change()
                // with nowhere to go an arrow leaves the frame, as anywhere else; not one that is held since before the edge
                if (keyed == null) {
                    if (next.looksLike(from)) return@onKeyEvent false
                    keyGesture = Any()
                }
                keyed = next.takeIf { move(keyGesture) { next } }
                true
            }
            .focusable()
            .semantics {
                contentDescription = name
                stateDescription = state
                customActions = actions
            }
            // Android would take a finger near the edge for its back gesture. It leaves an app 200 dp of each edge: the corners and sides
            .exclusionAt { it.top }
            .exclusionAt { it.center.y }
            .exclusionAt { it.bottom }
            .pointerInput(Unit) {
                var handle: Handle? = null
                var gesture = Any()
                var moved = Offset.Zero
                try {
                    detectDragGestures(
                        orientationLock = null,
                        // where the finger came down: a quick one is past the corner when the drag begins
                        onDragStart = { down, _, _ ->
                            val placement = placementIn(this.size)
                            handle = placement.handleAt(down.position, reach)?.let(placement::mirrored)
                            moved = Offset.Zero
                            gesture = Any()
                        },
                        onDragEnd = { _ ->
                            dragging = false
                            if (handle != null) end()
                        },
                        onDragCancel = {
                            dragging = false
                            if (handle != null) end()
                        },
                    ) { change, by ->
                        val held = handle ?: return@detectDragGestures
                        change.consume()
                        moved += by
                        val placement = placementIn(this.size)
                        val x = moved.x.toDouble() / placement.width * placement.mirrorX
                        val y = moved.y.toDouble() / placement.height * placement.mirrorY
                        dragging = move(gesture) { it.dragged(held, x, y, currentSize) }
                    }
                } finally {
                    // the frame went away under the finger, as when the phone turns
                    if (dragging) end()
                    dragging = false
                }
            },
    ) {
        val placement = Placement(this.size, crop, size, reach)
        if (placement.scale <= 0f) return@Canvas
        withTransform({
            translate(placement.middle.x, placement.middle.y)
            scale(placement.mirrorX.toFloat(), placement.mirrorY.toFloat(), Offset.Zero)
            rotate(crop.angle.toFloat(), Offset.Zero)
        }) {
            val shown = IntSize(placement.width.roundToInt(), placement.height.roundToInt())
            drawImage(photo, dstOffset = IntOffset(-shown.width / 2, -shown.height / 2), dstSize = shown)
        }
        drawFrame(placement.frame, if (dragging || moving || keyed != null) guides.parts else 1, focused)
    }
}

private fun DrawScope.drawFrame(frame: Rect, parts: Int, focused: Boolean) {
    val outside = Color.Black.copy(alpha = 0.6f)
    drawRect(outside, Offset.Zero, Size(size.width, frame.top))
    drawRect(outside, Offset(0f, frame.bottom), Size(size.width, size.height - frame.bottom))
    drawRect(outside, Offset(0f, frame.top), Size(frame.left, frame.height))
    drawRect(outside, Offset(frame.right, frame.top), Size(size.width - frame.right, frame.height))

    /** White with a dark edge, to be seen on any photo. */
    fun line(from: Offset, to: Offset, width: Float) {
        drawLine(Color.Black.copy(alpha = 0.5f), from, to, width + 2.dp.toPx())
        drawLine(Color.White, from, to, width)
    }
    for (i in 1 until parts) {
        val (x, y) = frame.left + frame.width * i / parts to frame.top + frame.height * i / parts
        line(Offset(x, frame.top), Offset(x, frame.bottom), 1.dp.toPx() / 2)
        line(Offset(frame.left, y), Offset(frame.right, y), 1.dp.toPx() / 2)
    }
    val thin = if (focused) 3.dp.toPx() else 1.dp.toPx()
    drawRect(Color.Black.copy(alpha = 0.5f), frame.topLeft, frame.size, style = Stroke(thin + 2.dp.toPx()))
    drawRect(Color.White, frame.topLeft, frame.size, style = Stroke(thin))

    val thick = 4.dp.toPx()
    val long = min(24.dp.toPx(), min(frame.width, frame.height) / 3)
    for ((x, inX) in listOf(frame.left to 1, frame.right to -1)) {
        for ((y, inY) in listOf(frame.top to 1, frame.bottom to -1)) {
            line(Offset(x - inX * thick / 2, y), Offset(x + inX * long, y), thick)
            line(Offset(x, y - inY * thick / 2), Offset(x, y + inY * long), thick)
        }
        line(Offset(x, frame.center.y - long / 2), Offset(x, frame.center.y + long / 2), thick)
    }
    for (y in listOf(frame.top, frame.bottom)) line(Offset(frame.center.x - long / 2, y), Offset(frame.center.x + long / 2, y), thick)
}
