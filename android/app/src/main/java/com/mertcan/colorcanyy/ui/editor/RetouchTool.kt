package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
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
fun RetouchCanvas(retouch: Retouch, sizing: Boolean, zoom: PhotoZoom, viewModel: EditorViewModel, modifier: Modifier = Modifier) {
    val area = zoom.area
    val size = retouch.frame.size
    val place = remember(area, zoom.now, retouch.frame) { area?.let { PhotoPlace(it.place(zoom.now), retouch.frame, it.screen) } }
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
            place.distance(points, at).takeIf { it <= maxOf((radius * place.scale).toFloat(), reach / 2) }
        val all = if (now().mode == RetouchMode.RedEye) now().eyes.map { distances(listOf(it.center), it.rx) } else now().spots.map { distances(it.points, it.size) }
        return all.withIndex().filter { it.value != null }.minByOrNull { it.value!! }?.index
    }

    /** Selects what is there, or lets go of it; where nothing is, that is repaired. */
    fun work(at: Offset) {
        val place = currentPlace ?: return
        if (!now().placed || at !in place) return
        val there = hit(at, place)
        when {
            there != null -> viewModel.select(there.takeIf { it != now().selected })
            now().mode == RetouchMode.RedEye -> viewModel.repairEye(eyeAt(place.toPhoto(at), place))
            else -> viewModel.repair(listOf(place.toPhoto(at)))
        }
    }

    val cross = rememberCross(zoom, place)
    val isCrossSeen = cross.isSeen()
    val count = if (isEye) retouch.eyes.size else retouch.spots.size
    fun selectNext() {
        val places = now().run { if (mode == RetouchMode.RedEye) eyes.map { it.center } else spots.map { it.points[0] } }
        val next = ((now().selected ?: -1) + 1).mod(places.size.coerceAtLeast(1))
        viewModel.select(next.takeIf { it in places.indices } ?: return)
        // the place that is read out is the spot's
        currentPlace?.toScreen(places[next])?.let(cross::goTo)
    }
    val help = stringResource(if (isEye) R.string.retouch_tap_eye else R.string.retouch_tap)
    val state = retouch.selected?.let { stringResource(R.string.retouch_selected, it + 1, count) }
    val next: List<Pair<Int, () -> Unit>> = if (count > 0) listOf(R.string.retouch_next to { selectNext() }) else emptyList()

    val spots = remember(retouch.spots, size) { retouch.spots.map { outline(it.points, it.size, size) } }
    val eyes = remember(retouch.eyes, size) { retouch.eyes.map { ring(it, size) } }
    val isTipSeen = isTipSeen(sizing, retouch.brush.size, retouch.brush.feather)
    Canvas(
        modifier
            .clipToBounds()
            .systemGestureExclusion()
            .worksAt(cross, zoom, help, stringResource(R.string.retouch_here), ::work, state, viewModel::deleteSelected, next)
            .pointerInput(Unit) {
                toolGestures({ currentZoom }, {
                    object : ToolTouch {
                        // where the photo was when the finger came down; not named like the canvas's own place, which Kotlin would take here
                        // instead: that is the one from when the tool was opened
                        private val placeThen = currentPlace
                        /** From the finger to the source it holds. */
                        private var held: Offset? = null
                        private val spot = now().spot
                        private var dragging = false
                        private var painting = false

                        override fun down(at: Offset) {
                            val placeThen = placeThen
                            if (placeThen == null || !now().placed) return
                            val source = spot?.sourcePoint?.let(placeThen::toScreen)?.let { it - at }
                            // the two can be so close that a finger is on both
                            val isNearer = source != null && placeThen.distance(spot.points, at) > source.getDistance()
                            if (isNearer && source.getDistance() <= maxOf(spot.size.toFloat() * placeThen.scale, reach)) held = source
                            else if (at in placeThen) stroke = listOf(placeThen.toPhoto(at))
                        }

                        override fun tap(at: Offset) {
                            if (held == null) work(at)
                        }

                        override fun move(from: Offset, to: Offset) {
                            val placeThen = placeThen ?: return
                            val offset = held
                            if (offset != null) {
                                // the finger can still be down when another spot is selected
                                val target = spot?.takeIf { dragging || it == now().spot }?.points?.get(0) ?: return
                                val source = placeThen.toPhoto(to + offset)
                                dragging = viewModel.drag(mapOf(SOURCE_X to source.x - target.x, SOURCE_Y to source.y - target.y)) || dragging
                            } else if (stroke.isNotEmpty() && now().mode != RetouchMode.RedEye) {
                                painting = true
                                // closer together they would only make the outline slower
                                val least = maxOf(now().brush.size.toFloat() * placeThen.scale / 4, viewConfiguration.touchSlop / 4)
                                if (placeThen.distance(listOf(stroke.last()), to) >= least) stroke = stroke + placeThen.toPhoto(to)
                            }
                        }

                        override fun end(finished: Boolean) {
                            // a second finger came: it was to move the photo
                            if (!finished && dragging) spot?.source?.let { viewModel.drag(mapOf(SOURCE_X to it.x, SOURCE_Y to it.y)) }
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
            spot.sourcePoint?.let { point ->
                seen(place.onScreen(outline(listOf(point), spot.size, size)), strong = true, dashed = true)
                val (source, target) = place.toScreen(point) to place.toScreen(spot.points[0])
                if (source != null && target != null) arrow(source, target, (spot.size * place.scale).toFloat())
            }
            seen(place.onScreen(outline(spot.points, spot.size, size)), strong = true)
        }
        val at = stroke.ifEmpty { if (isCrossSeen) cross.onScreen()?.let { listOf(place.toPhoto(it)) }.orEmpty() else emptyList() }
        if (at.isNotEmpty()) {
            if (isEye) seen(place.onScreen(ring(eyeAt(at[0], place), size))) else {
                val under = place.onScreen(outline(at, retouch.brush.size, size))
                drawPath(under, Color.White.copy(alpha = 0.3f))
                seen(under)
            }
        }
        // the ring of a spot that is selected changes itself; the engine makes no spot softer than a fifth from its middle
        if (isTipSeen && !isEye && retouch.spot == null) tip(place.place, retouch.brush.size.toFloat() * place.scale, retouch.brush.feather * 0.8)
        if (stroke.isEmpty() && isCrossSeen) cross.onScreen()?.let { cross(it) }
    }
}

private fun ring(eye: RedEye, size: PhotoSize) = ellipse(eye.center, eye.rx, eye.ry, 0.0, size)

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
