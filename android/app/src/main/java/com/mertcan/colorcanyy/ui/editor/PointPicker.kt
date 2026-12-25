package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlin.math.min
import kotlin.math.roundToInt

/** Above the white balance sliders: the button that lets a point of the photo decide. */
@Composable
fun WhiteBalanceHeader(picking: Boolean, enabled: Boolean, onPicking: (Boolean) -> Unit) {
    val focus = remember { FocusRequester() }
    // for a keyboard, which was on the photo
    var wasPicking by remember { mutableStateOf(false) }
    LaunchedEffect(picking) {
        if (wasPicking && !picking) focus.requestFocus()
        wasPicking = picking
    }
    Row(Modifier.fillMaxWidth().padding(start = Spacing.medium, end = Spacing.small), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.white_balance),
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconToggleButton(picking, onPicking, Modifier.focusRequester(focus).focusRing(), enabled = enabled) {
            Icon(painterResource(R.drawable.ic_colorize), stringResource(R.string.pick_neutral))
        }
    }
}

/** Where a [width] x [height] photo is that is as large as fits into this. */
fun Size.fitting(width: Int, height: Int): Rect {
    val scale = min(this.width / width, this.height / height)
    val (w, h) = width * scale to height * scale
    return Rect(Offset((this.width - w) / 2, (this.height - h) / 2), Size(w, h))
}

/**
 * Asks for a point of the [image], which is shown behind this where [zoom] puts it, and stays there. A finger looks for it with a magnifier and
 * takes it when it lifts; beside the photo it takes none. A keyboard moves it with the arrows and takes it with Enter.
 */
@Composable
fun PointPicker(image: Bitmap, zoom: PhotoZoom, onPick: (x: Double, y: Double) -> Unit, modifier: Modifier = Modifier) {
    val pick by rememberUpdatedState(onPick)
    val currentZoom by rememberUpdatedState(zoom)
    /** What of the photo is on the screen. */
    val visible = zoom.area?.visible(zoom.now) ?: Rect(0f, 0f, 1f, 1f)
    /** On the photo, from 0 to 1. */
    var at by remember { mutableStateOf(visible.center) }
    var touched by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val byKeyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun move(x: Int, y: Int, by: Float) {
        val step = by / zoom.now.scale
        at = Offset((at.x + x * step).coerceIn(visible.left, visible.right), (at.y + y * step).coerceIn(visible.top, visible.bottom))
    }
    fun take() = pick(at.x.toDouble(), at.y.toDouble())
    val help = stringResource(R.string.pick_neutral_help)
    val place = stringResource(R.string.point_state, (at.x * 100).roundToInt(), (at.y * 100).roundToInt())
    val takeIt = stringResource(R.string.pick_point)
    val actions = listOf(
        R.string.crop_move_left to Offset(-1f, 0f), R.string.crop_move_right to Offset(1f, 0f),
        R.string.crop_move_up to Offset(0f, -1f), R.string.crop_move_down to Offset(0f, 1f),
    ).map { (name, way) ->
        CustomAccessibilityAction(stringResource(name)) {
            move(way.x.toInt(), way.y.toInt(), 0.05f)
            true
        }
    }
    val pixels = remember(image) { image.asImageBitmap() }
    val accent = MaterialTheme.colorScheme.primary

    Box(modifier) {
        Canvas(
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    when (event.key) {
                        Key.DirectionLeft -> if (event.type == KeyEventType.KeyDown) move(-1, 0, 0.01f)
                        Key.DirectionRight -> if (event.type == KeyEventType.KeyDown) move(1, 0, 0.01f)
                        Key.DirectionUp -> if (event.type == KeyEventType.KeyDown) move(0, -1, 0.01f)
                        Key.DirectionDown -> if (event.type == KeyEventType.KeyDown) move(0, 1, 0.01f)
                        Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> if (event.type == KeyEventType.KeyUp) take()
                        else -> return@onKeyEvent false
                    }
                    true
                }
                .focusable()
                .semantics {
                    contentDescription = help
                    stateDescription = place
                    onClick(takeIt) { take().let { true } }
                    customActions = actions
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val finger = awaitFirstDown()
                        // where it is by now: it can have moved since the last finger, and is nowhere until it is open
                        val photo = currentZoom.run { area?.place(now) } ?: return@awaitEachGesture
                        fun look(position: Offset) {
                            touched = photo.contains(position)
                            if (touched) at = Offset((position.x - photo.left) / photo.width, (position.y - photo.top) / photo.height)
                        }
                        look(finger.position)
                        try {
                            while (true) {
                                val changes = awaitPointerEvent().changes
                                // two fingers mean something else
                                if (changes.size > 1) break
                                val change = changes.firstOrNull { it.id == finger.id } ?: break
                                if (!change.pressed) {
                                    // Android can also take the finger away, as for its back gesture
                                    if (change.changedToUp() && touched) take()
                                    break
                                }
                                look(change.position)
                                change.consume()
                            }
                        } finally {
                            touched = false
                        }
                    }
                },
        ) {
            if (!touched && !(focused && byKeyboard)) return@Canvas
            val photo = zoom.area?.place(zoom.now) ?: return@Canvas
            val point = Offset(photo.left + at.x * photo.width, photo.top + at.y * photo.height)
            magnifier(point, accent) { middle ->
                val magnified = photo.width / image.width * maxOf(1.5f, MAGNIFIED / zoom.now.scale)
                val shown = Size(image.width * magnified, image.height * magnified)
                drawImage(
                    pixels,
                    dstOffset = IntOffset((middle.x - at.x * shown.width).roundToInt(), (middle.y - at.y * shown.height).roundToInt()),
                    dstSize = IntSize(shown.width.roundToInt(), shown.height.roundToInt()),
                    filterQuality = FilterQuality.None,
                )
            }
        }
        // said by the screen itself
        PhotoNote(help, Modifier.align(Alignment.TopCenter).clearAndSetSemantics { })
    }
}

private const val MAGNIFIED = 4

/** A round window above [point], or below it where there is no room above, with a cross on what the point is on. */
private fun DrawScope.magnifier(point: Offset, ring: Color, draw: DrawScope.(middle: Offset) -> Unit) {
    val radius = 48.dp.toPx()
    val away = radius + 40.dp.toPx()
    val x = point.x.coerceIn(radius.coerceAtMost(size.width / 2), (size.width - radius).coerceAtLeast(size.width / 2))
    val middle = Offset(x, if (point.y - away - radius >= 0) point.y - away else point.y + away)
    val circle = Rect(middle, radius)
    clipPath(Path().apply { addOval(circle) }) {
        drawRect(Color.Black, circle.topLeft, circle.size)
        draw(middle)
    }
    drawCircle(Color.Black, radius + 1.5.dp.toPx(), middle, style = Stroke(5.dp.toPx()))
    drawCircle(ring, radius + 1.5.dp.toPx(), middle, style = Stroke(3.dp.toPx()))
    // seen on any color
    for ((color, width) in listOf(Color.Black to 3.dp.toPx(), Color.White to 1.dp.toPx())) {
        val arm = 8.dp.toPx()
        drawLine(color, middle - Offset(arm, 0f), middle + Offset(arm, 0f), width)
        drawLine(color, middle - Offset(0f, arm), middle + Offset(0f, arm), width)
    }
}
