package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.LinearGradient
import com.mertcan.colorcanyy.data.Mask
import com.mertcan.colorcanyy.data.MaskKind
import com.mertcan.colorcanyy.data.MaskOp
import com.mertcan.colorcanyy.data.MaskPart
import com.mertcan.colorcanyy.data.MaskShape
import com.mertcan.colorcanyy.data.Masks
import com.mertcan.colorcanyy.data.OtherShape
import com.mertcan.colorcanyy.data.Painted
import com.mertcan.colorcanyy.data.PhotoSize
import com.mertcan.colorcanyy.data.RadialGradient
import com.mertcan.colorcanyy.ui.ChoiceChip
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.Note
import com.mertcan.colorcanyy.ui.SwitchRow
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlin.math.abs
import kotlin.math.roundToInt

@get:StringRes
val MaskKind?.title: Int
    get() = when (this) {
        MaskKind.Brush -> R.string.mask_brush
        MaskKind.Linear -> R.string.mask_linear
        MaskKind.Radial -> R.string.mask_radial
        MaskKind.Sky -> R.string.mask_sky
        MaskKind.Subject -> R.string.mask_subject
        null -> R.string.mask_other
    }

@get:DrawableRes
private val MaskKind?.icon: Int
    get() = when (this) {
        MaskKind.Brush -> R.drawable.ic_brush
        MaskKind.Linear -> R.drawable.ic_gradient
        MaskKind.Radial -> R.drawable.ic_vignette
        MaskKind.Sky -> R.drawable.ic_cloud
        MaskKind.Subject -> R.drawable.ic_person
        null -> R.drawable.ic_ink_highlighter
    }

@get:StringRes
val MaskOp.title: Int
    get() = when (this) {
        MaskOp.Add -> R.string.mask_op_add
        MaskOp.Subtract -> R.string.mask_op_subtract
        MaskOp.Intersect -> R.string.mask_op_intersect
    }

/** What the panel says about it. */
@get:StringRes
private val MaskKind.help: Int
    get() = when (this) {
        MaskKind.Brush -> R.string.mask_brush_help
        MaskKind.Linear -> R.string.mask_linear_help
        MaskKind.Radial -> R.string.mask_radial_help
        MaskKind.Sky, MaskKind.Subject -> R.string.mask_found_help
    }

/** Its shape is changed on the photo. */
val MaskKind?.isDrawn get() = this == MaskKind.Brush || this == MaskKind.Linear || this == MaskKind.Radial

/** The photo's masks and, always there, the button that adds one. */
@Composable
fun MaskList(masks: Masks, onSelect: (Long) -> Unit, onAdd: (MaskKind) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Spacing.medium, end = Spacing.small), verticalAlignment = Alignment.CenterVertically) {
        if (masks.all.isEmpty()) {
            Text(stringResource(R.string.masks_empty), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        } else {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.small)) {
                masks.all.forEach { mask -> key(mask.id) { MaskChip(mask, mask === masks.mask, onSelect) } }
            }
        }
        KindMenu(onAdd) { open -> IconAction(R.drawable.ic_add, R.string.mask_add, onClick = open) }
    }
}

@Composable
private fun MaskChip(mask: Mask, selected: Boolean, onSelect: (Long) -> Unit) {
    val name = mask.name ?: stringResource(R.string.mask_name, mask.id)
    val kind = mask.parts.firstOrNull()?.shape?.kind
    val description = "$name, ${stringResource(kind.title)}"
    KindChip(name, kind, selected, { onSelect(mask.id) }, Modifier.semantics { contentDescription = description })
}

@Composable
private fun KindChip(name: String, kind: MaskKind?, selected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    val view = remember { BringIntoViewRequester() }
    if (selected) LaunchedEffect(Unit) { view.bringIntoView() }
    ChoiceChip(
        name, selected, onSelect, modifier.bringIntoViewRequester(view),
        icon = { if (selected) SegmentedButtonDefaults.ActiveIcon() else Icon(painterResource(kind.icon), contentDescription = null, Modifier.size(18.dp)) },
    )
}

/** What a mask is made of, one after the other. */
@Composable
private fun PartList(parts: List<MaskPart>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.medium).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        parts.forEachIndexed { index, part ->
            val kind = part.shape.kind
            val name = stringResource(kind.title)
            key(index) {
                KindChip(
                    // the engine takes the first one as it is, whatever it would do with others
                    if (index == 0) name else stringResource(R.string.mask_part, stringResource(part.op.title), name),
                    kind, index == selected, { onSelect(index) },
                )
            }
        }
    }
}

/** A [button] that opens the list of the kinds. */
@Composable
private fun KindMenu(onChoose: (MaskKind) -> Unit, button: @Composable (open: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        button { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            MaskKind.entries.forEach { kind ->
                DropdownMenuItem(
                    text = { Text(stringResource(kind.title)) },
                    onClick = {
                        open = false
                        onChoose(kind)
                    },
                    leadingIcon = { Icon(painterResource(kind.icon), contentDescription = null) },
                )
            }
        }
    }
}

/** What is said about the shape of the selected mask, and what can be done to it. */
@Composable
fun MaskShapePanel(masks: Masks, viewModel: EditorViewModel) {
    val shape = masks.shape ?: return
    val parts = masks.mask?.parts.orEmpty()
    if (parts.size > 1) key(masks.mask?.id) { PartList(parts, masks.partIndex, viewModel::selectMaskPart) }
    Column(Modifier.padding(horizontal = Spacing.medium)) {
        // in the place of the words when these have been followed: the sliders stay where they are
        if (shape is Painted && shape.strokes.isNotEmpty()) SwitchRow(R.string.mask_eraser, masks.erasing, onChange = viewModel::setErasing)
        else shape.kind?.let { Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { Note(stringResource(it.help)) } }
    }
}

/** Below the sliders: what can be done to the mask. */
@Composable
fun MaskActions(viewModel: EditorViewModel, onAdd: (MaskOp, MaskKind) -> Unit) {
    Column(Modifier.padding(horizontal = Spacing.medium)) { Note(stringResource(R.string.mask_combine)) }
    FlowRow(Modifier.padding(horizontal = Spacing.small)) {
        MaskOp.entries.forEach { op ->
            KindMenu({ onAdd(op, it) }) { open -> TextButton(open, Modifier.focusRing()) { Text(stringResource(op.title)) } }
        }
        TextButton(viewModel::deleteMask, Modifier.focusRing()) { Text(stringResource(R.string.mask_delete)) }
    }
}

/** What a finger can take hold of is this near to it. */
private val Reach = 24.dp

/** From the edge of an ellipse to the handle that turns it: out of the reach of the one on the edge. */
private val Beside = 40.dp

/** Beside a side that is on the screen, if there is one, and always the same as long as it is. */
private fun RadialGradient.turnSide(place: PhotoPlace, distance: Float, size: PhotoSize, screen: Rect) =
    (0..3).firstOrNull { screen.contains(place.onScreen(turnHandle(it, distance, size))) } ?: 0

/** The shape of the selected mask on the photo, to be changed there. */
@Composable
fun MaskCanvas(masks: Masks, size: PhotoSize, zoom: PhotoZoom, viewModel: EditorViewModel, modifier: Modifier = Modifier) =
    when (val shape = masks.shape) {
        is Painted -> BrushCanvas(masks, shape, size, zoom, viewModel, modifier)
        is LinearGradient, is RadialGradient -> HandleCanvas(masks, shape, size, zoom, viewModel, modifier)
        is OtherShape, null -> Unit
    }

/** One finger moves it or what it holds of it; for a keyboard and a screen reader there are steps. */
@Composable
private fun HandleCanvas(masks: Masks, shape: MaskShape, size: PhotoSize, zoom: PhotoZoom, viewModel: EditorViewModel, modifier: Modifier) {
    val area = zoom.area
    val place = remember(area, zoom.now, masks.crop, size) { area?.let { PhotoPlace(it.place(zoom.now), masks.crop, size, it.screen) } }
    /** For a finger or a key, which can be faster than what it did is shown. */
    fun now() = viewModel.state.value.masks
    val currentPlace by rememberUpdatedState(place)
    val currentSize by rememberUpdatedState(size)
    val currentZoom by rememberUpdatedState(zoom)
    val currentScreen by rememberUpdatedState(Rect(Offset.Zero, area?.screen ?: Size.Zero))
    val (reach, beside) = with(LocalDensity.current) { Reach.toPx() to Beside.toPx() }
    /** Counts the handles; null while none is held. */
    var held by remember { mutableStateOf<Int?>(null) }
    /** Where the finger found the one that turns the shape: it stays on that side as long as it is held. */
    var side by remember { mutableIntStateOf(0) }
    var focused by remember { mutableStateOf(false) }

    /** False where it cannot go on. */
    fun change(to: (MaskShape) -> MaskShape?): Boolean {
        val shape = now().shape ?: return false
        return to(shape)?.takeIf { it != shape }?.let(viewModel::moveShape) == true
    }
    /** To a side of the screen, whichever way the photo lies on it. */
    fun move(x: Int, y: Int, by: Float) = change { shape ->
        val place = currentPlace ?: return@change null
        val step = Offset(x.toFloat(), y.toFloat()) * (by * place.scale / currentZoom.now.scale)
        shape.shifted(place.measured(step) - place.measured(Offset.Zero), currentSize)
    }
    /** False where its middle is at the edge of the photo already. */
    fun step(x: Int, y: Int): Boolean {
        val (shape, place) = (now().shape ?: return true) to (currentPlace ?: return true)
        val further = shape.shifted(place.measured(Offset(x.toFloat(), y.toFloat())) - place.measured(Offset.Zero), currentSize)
        if ((further.middle(currentSize) - shape.middle(currentSize)).getDistance() < 1e-6f) return false
        move(x, y, 0.01f)
        return true
    }
    fun resize(by: Float) = change { it.resized(by, currentSize) }
    fun turn(degrees: Float) = change { it.turned(if (now().crop.mirrored) -degrees else degrees, currentSize) }

    val help = shape.kind?.let { stringResource(it.help) }.orEmpty()
    val middle = masks.crop.run { size.point(shape.middle(size)).let { onShown(it.x, it.y, size) } }
    val turn = (shape.turn(size) + masks.crop.angle).withinHalfTurn() * if (masks.crop.mirrored) -1 else 1
    val state = stringResource(R.string.point_state, (middle.first * 100).roundToInt(), (middle.second * 100).roundToInt()) + ". " +
        stringResource(R.string.mask_shape_state, (shape.extent(size) * 100).roundToInt(), turn.roundToInt())
    val actions = listOf<Pair<Int, () -> Boolean>>(
        R.string.crop_move_left to { move(-1, 0, 0.05f) },
        R.string.crop_move_right to { move(1, 0, 0.05f) },
        R.string.crop_move_up to { move(0, -1, 0.05f) },
        R.string.crop_move_down to { move(0, 1, 0.05f) },
        R.string.crop_larger to { resize(1.2f) },
        R.string.crop_smaller to { resize(1 / 1.2f) },
        R.string.mask_turn_left to { turn(-15f) },
        R.string.mask_turn_right to { turn(15f) },
    ).map { (name, action) -> CustomAccessibilityAction(stringResource(name)) { action().also { viewModel.endShape() } } }

    Canvas(
        modifier
            .clipToBounds()
            .systemGestureExclusion()
            .focusRing()
            .onFocusChanged {
                if (focused && !it.isFocused) viewModel.endShape()
                focused = it.isFocused
            }
            .onKeyEvent { event ->
                val action: () -> Boolean = when (event.key) {
                    Key.DirectionLeft -> ({ step(-1, 0) })
                    Key.DirectionRight -> ({ step(1, 0) })
                    Key.DirectionUp -> ({ step(0, -1) })
                    Key.DirectionDown -> ({ step(0, 1) })
                    Key.Plus, Key.Equals, Key.NumPadAdd -> ({ resize(1.05f).let { true } })
                    Key.Minus, Key.NumPadSubtract -> ({ resize(1 / 1.05f).let { true } })
                    Key.Comma -> ({ turn(-3f).let { true } })
                    Key.Period -> ({ turn(3f).let { true } })
                    else -> return@onKeyEvent false
                }
                // where it cannot go any further, an arrow goes on to the next button
                if (event.type == KeyEventType.KeyDown) return@onKeyEvent action()
                viewModel.endShape()
                true
            }
            .focusable()
            .semantics {
                contentDescription = help
                stateDescription = state
                customActions = actions
            }
            .pointerInput(Unit) {
                toolGestures({ currentZoom }, {
                    object : ToolTouch {
                        // where the photo was when the finger came down; not named like the canvas's own place, which Kotlin would take here
                        // instead: that is the one from when the tool was opened
                        private val placeThen = currentPlace
                        private val target = now().target
                        private var moving = false
                        /** What the finger makes of the shape it came down on. */
                        private var moved: ((by: Offset) -> MaskShape?)? = null

                        override fun down(at: Offset) {
                            val shape = now().shape
                            val placeThen = placeThen
                            if (placeThen == null || shape == null || !now().placed) return
                            val turnedBy = (shape as? RadialGradient)?.run {
                                side = turnSide(placeThen, beside / placeThen.scale, currentSize, currentScreen)
                                turnHandle(side, beside / placeThen.scale, currentSize)
                            }
                            // in the middle it is held as a whole, also where the points of a small or soft one are close to that
                            val middle = if (shape is RadialGradient) (placeThen.toScreen(shape.center) - at).getDistance() else Float.MAX_VALUE
                            val near = shape.handles(currentSize, turnedBy).withIndex().minByOrNull { it.value.distance(at, placeThen) }
                                ?.takeIf { it.value.distance(at, placeThen).run { this <= reach && this < middle } }
                            held = near?.index
                            moved = near?.value?.moved ?: { shape.shifted(it, currentSize) }
                        }

                        override fun move(from: Offset, to: Offset) {
                            val placeThen = placeThen ?: return
                            val shape = moved?.invoke(placeThen.measured(to) - placeThen.measured(from)) ?: return
                            // the finger can still be down when there is another shape
                            if (!moving && now().target != target) return
                            moving = viewModel.moveShape(shape) || moving
                        }

                        override fun end(finished: Boolean) {
                            held = null
                            // a second finger came: it was to move the photo
                            if (!finished && moving) target.third?.let(viewModel::moveShape)
                            viewModel.endShape()
                        }
                    }
                })
            },
    ) {
        if (place == null || !masks.placed) return@Canvas
        val turnedBy = (shape as? RadialGradient)?.run {
            turnHandle(if (held == TURN_HANDLE) side else turnSide(place, beside / place.scale, size, currentScreen), beside / place.scale, size)
        }
        val handles = shape.handles(size, turnedBy)
        clipRect(place.place.left, place.place.top, place.place.right, place.place.bottom) {
            handles.forEachIndexed { index, handle ->
                val along = handle.along ?: return@forEachIndexed
                // longer than any photo
                val (from, to) = place.cut(place.onScreen(handle.at - along * 4f), place.onScreen(handle.at + along * 4f)) ?: return@forEachIndexed
                val line = Path().apply {
                    moveTo(from.x, from.y)
                    lineTo(to.x, to.y)
                }
                seen(line, strong = index == 0, dashed = index == handles.lastIndex)
            }
            if (shape is RadialGradient) {
                val full = 1 - shape.feather / 100
                fun ring(part: Double) = place.onScreen(ellipse(shape.center, shape.rx * part, shape.ry * part, shape.angle, size))
                if (full > 0 && full < 1) seen(ring(full), dashed = true)
                seen(ring(1.0), strong = true)
            }
        }
        handles.forEachIndexed { index, handle -> dot(place.onScreen(handle.at), held == index) }
    }
}

private fun MaskHandle.distance(finger: Offset, place: PhotoPlace): Float {
    val at = place.onScreen(at)
    if (along == null) return (finger - at).getDistance()
    val way = place.onScreen(this.at + along) - at
    return abs((finger - at).run { x * way.y - y * way.x }) / way.getDistance()
}

private fun DrawScope.dot(at: Offset, held: Boolean) {
    val radius = (if (held) 10.dp else 6.dp).toPx()
    drawCircle(Color.Black.copy(alpha = 0.55f), radius + 1.5.dp.toPx(), at)
    drawCircle(Color.White, radius, at)
}
