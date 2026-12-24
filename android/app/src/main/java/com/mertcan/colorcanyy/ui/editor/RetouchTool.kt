package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.PhotoSize
import com.mertcan.colorcanyy.data.RedEye
import com.mertcan.colorcanyy.data.Retouch
import com.mertcan.colorcanyy.data.RetouchMode
import com.mertcan.colorcanyy.data.SOURCE_X
import com.mertcan.colorcanyy.data.SOURCE_Y
import com.mertcan.colorcanyy.ui.ChoiceChip
import com.mertcan.colorcanyy.ui.Note
import com.mertcan.colorcanyy.ui.SwitchRow
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlin.math.min
import kotlin.math.roundToInt

@get:StringRes
val RetouchMode.title: Int
    get() = when (this) {
        RetouchMode.Remove -> R.string.retouch_remove
        RetouchMode.Heal -> R.string.retouch_heal
        RetouchMode.Clone -> R.string.retouch_clone
        RetouchMode.RedEye -> R.string.retouch_eye
    }

/** A finger is not finer than this. */
private val Reach = 24.dp

/** How much of the photo's longer side the engine looks for a pupil in; when the photo is close, no more than a finger covers. */
private const val EYE = 0.02
private const val EYE_SHAPE = 0.75

/** Moves the source of the selected spot. */
private val Source = setOf(SOURCE_X, SOURCE_Y)

/** The spots on the photo. One finger adds, selects and moves; for a keyboard and a screen reader there is a cross that does. */
@Composable
fun RetouchCanvas(retouch: Retouch, size: PhotoSize, zoom: PhotoZoom, viewModel: EditorViewModel, modifier: Modifier = Modifier) {
    val area = zoom.area
    val place = remember(area, zoom.now, retouch.crop, size) { area?.let { PhotoPlace(it.place(zoom.now), retouch.crop, size) } }
    /** For a finger, which can be faster than what it did is shown. */
    fun now() = viewModel.state.value.retouch
    val currentPlace by rememberUpdatedState(place)
    val currentZoom by rememberUpdatedState(zoom)
    val reach = with(LocalDensity.current) { Reach.toPx() }
    /** Where a finger has been so far. */
    var stroke by remember { mutableStateOf(emptyList<PhotoPoint>()) }
    val isEye = retouch.mode == RetouchMode.RedEye

    fun eyeAt(point: PhotoPoint, place: PhotoPlace) = min(EYE, reach.toDouble() / place.scale).let { RedEye(point, it, it * EYE_SHAPE) }

    /** The nearest one that a finger at [at] is on. */
    fun hit(at: Offset, place: PhotoPlace): Int? {
        fun distances(points: List<PhotoPoint>, radius: Double) =
            points.minOf { (place.toScreen(it) - at).getDistance() }.takeIf { it <= maxOf((radius * place.scale).toFloat(), reach / 2) }
        val all = if (now().mode == RetouchMode.RedEye) now().eyes.map { distances(listOf(it.center), it.rx) } else now().spots.map { distances(it.points, it.size) }
        return all.withIndex().filter { it.value != null }.minByOrNull { it.value!! }?.index
    }

    /** Selects what is there, or lets go of it; where nothing is, that is repaired. */
    fun work(at: Offset) {
        val place = currentPlace ?: return
        if (!now().placed || !place.place.contains(at)) return
        val there = hit(at, place)
        when {
            there != null -> viewModel.select(there.takeIf { it != now().selected })
            now().mode == RetouchMode.RedEye -> viewModel.repairEye(eyeAt(place.toPhoto(at), place))
            else -> viewModel.repair(listOf(place.toPhoto(at)))
        }
    }

    // the cross, on the shown photo from 0 to 1
    var cross by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    var focused by remember { mutableStateOf(false) }
    val byKeyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    /** On the part of the photo that is on the screen. Keys can come faster than this is composed: they ask each time. */
    fun Offset.onScreen() = (currentZoom.run { area?.visible(now) } ?: Rect(0f, 0f, 1f, 1f)).let { Offset(x.coerceIn(it.left, it.right), y.coerceIn(it.top, it.bottom)) }
    val shownCross = cross.onScreen()
    fun move(x: Int, y: Int, by: Float) {
        val step = by / currentZoom.now.scale
        cross = (cross.onScreen() + Offset(x * step, y * step)).onScreen()
    }
    fun crossOnScreen() = currentPlace?.place?.run { cross.onScreen().let { Offset(left + it.x * width, top + it.y * height) } }
    val count = if (isEye) retouch.eyes.size else retouch.spots.size
    fun selectNext() = now().run { if (mode == RetouchMode.RedEye) eyes.size else spots.size }.let { if (it > 0) viewModel.select(((now().selected ?: -1) + 1).mod(it)) }
    val help = stringResource(if (isEye) R.string.retouch_tap_eye else R.string.retouch_tap)
    val state = listOfNotNull(
        stringResource(R.string.point_state, (shownCross.x * 100).roundToInt(), (shownCross.y * 100).roundToInt()),
        retouch.selected?.let { stringResource(R.string.retouch_selected, it + 1, count) },
    ).joinToString(". ")
    val here = stringResource(R.string.retouch_here)
    val actions = buildList {
        val step = 0.05f
        add(R.string.crop_move_left to { move(-1, 0, step) })
        add(R.string.crop_move_right to { move(1, 0, step) })
        add(R.string.crop_move_up to { move(0, -1, step) })
        add(R.string.crop_move_down to { move(0, 1, step) })
        if (count > 0) add(R.string.retouch_next to { selectNext() })
        add(R.string.zoom_in to { zoom.change(1.5f) })
        if (zoom.isClose) add(R.string.zoom_out to { zoom.change(1 / 1.5f) })
    }.map { (name, action) -> CustomAccessibilityAction(stringResource(name)) { action().let { true } } }

    val spots = remember(retouch.spots, size) { retouch.spots.map { outline(it.points, it.size, size) } }
    val eyes = remember(retouch.eyes, size) { retouch.eyes.map { ring(it, size) } }
    Canvas(
        modifier
            .clipToBounds()
            .systemGestureExclusion()
            .focusRing()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                val action: () -> Unit = when (event.key) {
                    Key.DirectionLeft -> ({ move(-1, 0, 0.01f) })
                    Key.DirectionRight -> ({ move(1, 0, 0.01f) })
                    Key.DirectionUp -> ({ move(0, -1, 0.01f) })
                    Key.DirectionDown -> ({ move(0, 1, 0.01f) })
                    Key.Plus, Key.Equals, Key.NumPadAdd -> ({ zoom.change(1.5f) })
                    Key.Minus, Key.NumPadSubtract -> ({ zoom.change(1 / 1.5f) })
                    Key.Delete, Key.Backspace -> viewModel::deleteSelected
                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
                        // once for a key that is held
                        if (event.type == KeyEventType.KeyUp) crossOnScreen()?.let(::work)
                        return@onKeyEvent true
                    }
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) action()
                true
            }
            .focusable()
            .semantics {
                contentDescription = help
                stateDescription = state
                onClick(here) {
                    crossOnScreen()?.let(::work)
                    true
                }
                customActions = actions
            }
            .pointerInput(Unit) {
                toolGestures({ currentZoom }, {
                    object : ToolTouch {
                        private val place = currentPlace
                        /** From the finger to the source it holds. */
                        private var held: Offset? = null
                        private var painting = false

                        override fun down(at: Offset) {
                            if (place == null || !now().placed) return
                            val spot = now().spot
                            val source = spot?.source?.let { place.toScreen(PhotoPoint(spot.points[0].x + it.x, spot.points[0].y + it.y)) - at }
                            // the two can be so close that a finger is on both
                            val isNearer = source != null && spot.points.all { (place.toScreen(it) - at).getDistance() > source.getDistance() }
                            if (isNearer && source.getDistance() <= maxOf(spot.size.toFloat() * place.scale, reach)) held = source
                            else if (place.place.contains(at)) stroke = listOf(place.toPhoto(at))
                        }

                        override fun tap(at: Offset) {
                            if (held == null) work(at)
                        }

                        override fun move(from: Offset, to: Offset) {
                            val place = place ?: return
                            val offset = held
                            if (offset != null) {
                                val target = now().spot?.points?.get(0) ?: return
                                val source = place.toPhoto(to + offset)
                                viewModel.drag(mapOf(SOURCE_X to source.x - target.x, SOURCE_Y to source.y - target.y))
                            } else if (stroke.isNotEmpty() && now().mode != RetouchMode.RedEye) {
                                painting = true
                                // closer together they would only make the outline slower
                                val least = maxOf(now().brush.size.toFloat() * place.scale / 4, viewConfiguration.touchSlop / 4)
                                if ((place.toScreen(stroke.last()) - to).getDistance() >= least) stroke = stroke + place.toPhoto(to)
                            }
                        }

                        override fun end(finished: Boolean) {
                            if (held != null) viewModel.endDrag(Source) else if (painting && finished) viewModel.repair(stroke)
                            stroke = emptyList()
                        }
                    }
                })
            },
    ) {
        if (place == null || !retouch.placed) return@Canvas
        fun all(paths: List<Path>) = paths.forEachIndexed { index, path -> if (index != retouch.selected) seen(place.onScreen(path)) }
        if (isEye) all(eyes) else all(spots)
        retouch.eye?.let { seen(place.onScreen(ring(it, size)), strong = true) }
        retouch.spot?.let { spot ->
            val target = place.toScreen(spot.points[0])
            val radius = (spot.size * place.scale).toFloat()
            spot.source?.let {
                val source = place.toScreen(PhotoPoint(spot.points[0].x + it.x, spot.points[0].y + it.y))
                seen(Path().apply { addOval(Rect(source, radius)) }, strong = true, dashed = true)
                arrow(source, target, radius)
            }
            seen(place.onScreen(outline(spot.points, spot.size, size)), strong = true)
        }
        val at = stroke.ifEmpty { if (focused && byKeyboard) crossOnScreen()?.let { listOf(place.toPhoto(it)) }.orEmpty() else emptyList() }
        if (at.isNotEmpty()) {
            if (isEye) seen(place.onScreen(ring(eyeAt(at[0], place), size))) else {
                val under = place.onScreen(outline(at, retouch.brush.size, size))
                drawPath(under, Color.White.copy(alpha = 0.3f))
                seen(under)
            }
        }
        if (stroke.isEmpty() && focused && byKeyboard) crossOnScreen()?.let { cross(it) }
    }
}

private fun ring(eye: RedEye, size: PhotoSize) = ellipse(eye.center, eye.rx, eye.ry, 0.0, size)

private fun DrawScope.cross(at: Offset) {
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

/** From one ring to the other, where there is room between them. */
private fun DrawScope.arrow(from: Offset, to: Offset, radius: Float) {
    val way = to - from
    val distance = way.getDistance()
    val head = 8.dp.toPx()
    if (distance <= 2 * radius + head) return
    val along = way / distance
    val across = Offset(-along.y, along.x)
    val (start, tip) = from + along * radius to to - along * radius
    seen(
        Path().apply {
            moveTo(start.x, start.y)
            lineTo(tip.x, tip.y)
            for (side in listOf(1f, -1f)) {
                val end = tip - along * head + across * (head * 0.6f * side)
                moveTo(end.x, end.y)
                lineTo(tip.x, tip.y)
            }
        },
    )
}

/** Above the sliders: what the next touch does, and what can be done to the spot that is selected. */
@Composable
fun RetouchHeader(retouch: Retouch, viewModel: EditorViewModel) {
    Column {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.medium).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            RetouchMode.entries.forEach { ChoiceChip(stringResource(it.title), it == retouch.mode, { viewModel.setRetouchMode(it) }) }
        }
        if (retouch.spot == null && retouch.eye == null) {
            Text(
                stringResource(if (retouch.mode == RetouchMode.RedEye) R.string.retouch_tap_eye else R.string.retouch_tap),
                // as high as the buttons that take its place: the sliders stay where they are
                Modifier.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = Spacing.medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            FlowRow(Modifier.padding(horizontal = Spacing.small)) {
                @Composable
                fun Action(@StringRes name: Int, action: () -> Unit) = TextButton(action, Modifier.focusRing()) { Text(stringResource(name)) }
                if (retouch.spot != null) Action(R.string.retouch_source, viewModel::refreshSource)
                Action(R.string.retouch_delete, viewModel::deleteSelected)
                Action(R.string.retouch_deselect) { viewModel.select(null) }
            }
        }
    }
}

@Composable
fun RetouchFooter(hidden: Boolean, onHidden: (Boolean) -> Unit) {
    Column(Modifier.padding(horizontal = Spacing.medium), verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
        SwitchRow(R.string.retouch_hide, hidden, onChange = onHidden)
        Note(stringResource(R.string.retouch_help))
    }
}
