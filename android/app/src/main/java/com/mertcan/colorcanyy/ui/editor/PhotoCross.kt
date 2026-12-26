package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.focusable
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.focusRing
import kotlin.math.roundToInt

/** For a keyboard and a screen reader: the place on the photo that a tool works at, as it does at one under a finger. */
class PhotoCross(private val zoom: () -> PhotoZoom, private val place: () -> PhotoPlace?) {
    private var at by mutableStateOf(Offset(0.5f, 0.5f))
    var focused by mutableStateOf(false)

    /** On the part of the shown photo that is on the screen, from 0 to 1. Keys can come faster than this is composed: they ask each time. */
    val shown get() = at.onScreen()

    private fun Offset.onScreen() =
        (zoom().run { area?.visible(now) } ?: Rect(0f, 0f, 1f, 1f)).let { Offset(x.coerceIn(it.left, it.right), y.coerceIn(it.top, it.bottom)) }

    /** False at the edge. */
    fun move(x: Int, y: Int, by: Float): Boolean {
        val (step, before) = by / zoom().now.scale to shown
        at = (before + Offset(x * step, y * step)).onScreen()
        return at != before
    }

    fun goTo(onScreen: Offset) = place()?.place?.run { at = Offset((onScreen.x - left) / width, (onScreen.y - top) / height) }

    /** In pixels. */
    fun onScreen() = place()?.place?.run { shown.let { Offset(left + it.x * width, top + it.y * height) } }
}

@Composable
fun rememberCross(zoom: PhotoZoom, place: PhotoPlace?): PhotoCross {
    val currentZoom by rememberUpdatedState(zoom)
    val currentPlace by rememberUpdatedState(place)
    return remember { PhotoCross({ currentZoom }, { currentPlace }) }
}

/** A cross is only in the way of a finger. */
@Composable
fun PhotoCross.isSeen() = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard

/** [help] says what the tool does, [state] how things are besides the place, and [here] what [work] does there. */
@Composable
fun Modifier.worksAt(
    cross: PhotoCross,
    zoom: PhotoZoom,
    help: String,
    here: String,
    work: (at: Offset) -> Unit,
    state: String? = null,
    onDelete: (() -> Unit)? = null,
    /** More for the screen reader, by name. */
    more: List<Pair<Int, () -> Unit>> = emptyList(),
): Modifier {
    val place = stringResource(R.string.point_state, (cross.shown.x * 100).roundToInt(), (cross.shown.y * 100).roundToInt())
    val actions = buildList {
        val step = 0.05f
        add(R.string.crop_move_left to { cross.move(-1, 0, step) })
        add(R.string.crop_move_right to { cross.move(1, 0, step) })
        add(R.string.crop_move_up to { cross.move(0, -1, step) })
        add(R.string.crop_move_down to { cross.move(0, 1, step) })
        addAll(more)
        add(R.string.zoom_in to { zoom.change(1.5f) })
        if (zoom.isClose) add(R.string.zoom_out to { zoom.change(1 / 1.5f) })
    }.map { (name, action) -> CustomAccessibilityAction(stringResource(name)) { action().let { true } } }
    return focusRing()
        .onFocusChanged { cross.focused = it.isFocused }
        .onKeyEvent { event ->
            val action: () -> Any = when (event.key) {
                Key.DirectionLeft -> ({ cross.move(-1, 0, 0.01f) })
                Key.DirectionRight -> ({ cross.move(1, 0, 0.01f) })
                Key.DirectionUp -> ({ cross.move(0, -1, 0.01f) })
                Key.DirectionDown -> ({ cross.move(0, 1, 0.01f) })
                Key.Plus, Key.Equals, Key.NumPadAdd -> ({ zoom.change(1.5f) })
                Key.Minus, Key.NumPadSubtract -> ({ zoom.change(1 / 1.5f) })
                Key.Delete, Key.Backspace -> onDelete ?: return@onKeyEvent false
                Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
                    // once for a key that is held
                    if (event.type == KeyEventType.KeyUp) cross.onScreen()?.let(work)
                    return@onKeyEvent true
                }
                else -> return@onKeyEvent false
            }
            // where the cross cannot go any further, an arrow goes on to the next button
            event.type != KeyEventType.KeyDown || action() != false
        }
        .focusable()
        .semantics {
            contentDescription = help
            stateDescription = listOfNotNull(place, state).joinToString(". ")
            onClick(here) {
                cross.onScreen()?.let(work)
                true
            }
            customActions = actions
        }
}

fun DrawScope.cross(at: Offset) {
    val arm = 8.dp.toPx()
    seen(
        Path().apply {
            moveTo(at.x - arm, at.y)
            lineTo(at.x + arm, at.y)
            moveTo(at.x, at.y - arm)
            lineTo(at.x, at.y + arm)
        },
    )
}
