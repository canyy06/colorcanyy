package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.CROP_ANGLE
import com.mertcan.colorcanyy.data.Control
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.CurveChannel
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.History
import com.mertcan.colorcanyy.data.LocalEdit
import com.mertcan.colorcanyy.data.MASK_ERASE_LABEL
import com.mertcan.colorcanyy.data.MASK_PAINT_LABEL
import com.mertcan.colorcanyy.data.MASK_SHAPE
import com.mertcan.colorcanyy.data.MASK_SHAPE_LABEL
import com.mertcan.colorcanyy.data.MaskKind
import com.mertcan.colorcanyy.data.MaskOp
import com.mertcan.colorcanyy.data.MaskPart
import com.mertcan.colorcanyy.data.MaskShape
import com.mertcan.colorcanyy.data.Masks
import com.mertcan.colorcanyy.data.Painted
import com.mertcan.colorcanyy.data.PRESET_AMOUNT
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.PresetAmountSpec
import com.mertcan.colorcanyy.data.Ratio
import com.mertcan.colorcanyy.data.RedEye
import com.mertcan.colorcanyy.data.Retouch
import com.mertcan.colorcanyy.data.RetouchMode
import com.mertcan.colorcanyy.data.Spot
import com.mertcan.colorcanyy.data.Stamp
import com.mertcan.colorcanyy.data.StampOnPhoto
import com.mertcan.colorcanyy.data.StampStore
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.ToneCurve
import com.mertcan.colorcanyy.data.addEye
import com.mertcan.colorcanyy.data.addMask
import com.mertcan.colorcanyy.data.addPart
import com.mertcan.colorcanyy.data.addSpot
import com.mertcan.colorcanyy.data.beginDrag
import com.mertcan.colorcanyy.data.copySettings
import com.mertcan.colorcanyy.data.crop
import com.mertcan.colorcanyy.data.curveLabel
import com.mertcan.colorcanyy.data.deleteEye
import com.mertcan.colorcanyy.data.deleteMask
import com.mertcan.colorcanyy.data.deletePart
import com.mertcan.colorcanyy.data.renameMask
import com.mertcan.colorcanyy.data.deleteSpot
import com.mertcan.colorcanyy.data.editLabel
import com.mertcan.colorcanyy.data.endDrag
import com.mertcan.colorcanyy.data.engineControls
import com.mertcan.colorcanyy.data.engineValues
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.isLocal
import com.mertcan.colorcanyy.data.isOfStamp
import com.mertcan.colorcanyy.data.isOfMask
import com.mertcan.colorcanyy.data.levelAngle
import com.mertcan.colorcanyy.data.looks
import com.mertcan.colorcanyy.data.masks
import com.mertcan.colorcanyy.data.mirrored
import com.mertcan.colorcanyy.data.newShape
import com.mertcan.colorcanyy.data.pasteSettings
import com.mertcan.colorcanyy.data.pickNeutral
import com.mertcan.colorcanyy.data.redo
import com.mertcan.colorcanyy.data.refreshSource
import com.mertcan.colorcanyy.data.resetAll
import com.mertcan.colorcanyy.data.resetCrop
import com.mertcan.colorcanyy.data.restoreStep
import com.mertcan.colorcanyy.data.retouch
import com.mertcan.colorcanyy.data.rotate
import com.mertcan.colorcanyy.data.setBlackAndWhite
import com.mertcan.colorcanyy.data.setControls
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.setCurve
import com.mertcan.colorcanyy.data.setFavorite
import com.mertcan.colorcanyy.data.setShape
import com.mertcan.colorcanyy.data.setSpotMode
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.data.toCaptureDate
import com.mertcan.colorcanyy.data.turned
import com.mertcan.colorcanyy.data.uncropped
import com.mertcan.colorcanyy.data.undo
import com.mertcan.colorcanyy.data.withBrightness
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.engine.PresetAmount
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.engine.RegionRequest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EditorState(
    val photo: PhotoInfo? = null,
    /** The thumbnail until the preview is there. */
    val image: Bitmap? = null,
    /** The size the photo of [image] has with all of its pixels. Null until the preview is there. */
    val full: IntSize? = null,
    /** More of a photo that is zoomed in. It goes with the [image], or with [before]. */
    val detail: Detail? = null,
    val detailBefore: Detail? = null,
    val detailing: Boolean = false,
    /** The photo before its edits is wanted instead: until it is there the other one stays. */
    val comparing: Boolean = false,
    val before: Before? = null,
    /** The preview has been there: loading only makes a new one, for another size. */
    val opened: Boolean = false,
    val loading: Boolean = true,
    val error: EditorException? = null,
    /** The library does not have this photo any more. */
    val gone: Boolean = false,
    /** The adjustments by their id, empty until the photo is there. A drag shows here before the engine has it. */
    val controls: Map<String, Control> = emptyMap(),
    val blackAndWhite: Boolean = false,
    /** The curves with points, as empty and as early as the [controls]. */
    val curves: Map<CurveChannel, ToneCurve> = emptyMap(),
    /** What is applied, as long as nothing else was changed after it. Its amount shows here before the photo has it, as with the sliders. */
    val preset: PresetAmount? = null,
    /** A preset is on its way to the photo, which can take long. */
    val applying: Boolean = false,
    /** Another object once the photo can have been edited; null until it is there. */
    val version: Any? = null,
    /** The photo's history has a step before this one, or after it. */
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** An edit went wrong, to be told once. */
    val notice: EditorException? = null,
    /** Something was done, to be told once. */
    val done: Done? = null,
    /** While the Crop tool is open. */
    val crop: CropView? = null,
    /** How often the lines in the photo have levelled it: the screen reader is not at the slider. */
    val leveled: Int = 0,
    /** Kept when the Retouch tool closes, for the next time. */
    val retouch: Retouch = Retouch(),
    /** And these when the Mask tool does. */
    val masks: Masks = Masks(),
    /** A finger is on a slider for the size of the next stroke. */
    val sizing: Boolean = false,
    /** Null until the photo is there. */
    val stamp: StampOnPhoto? = null,
) {
    /** With the sliders of what is selected on the photo, and those of the stamp. */
    fun withLocal() =
        copy(controls = controls.filterKeys { !isLocal(it) && !isOfStamp(it) } + retouch.controls + masks.controls + stamp?.controls.orEmpty())

    /** With the slider for the amount of this [preset]. */
    fun withPreset(preset: PresetAmount?) = copy(
        preset = preset,
        controls = if (preset == null) controls - PRESET_AMOUNT else controls + (PRESET_AMOUNT to Control(PresetAmountSpec, preset.amount.toDouble())),
    )

    /** With other [values] of those. */
    fun withLocal(values: Map<String, Double>) =
        (if (values.keys.all(::isOfMask)) copy(masks = masks.with(values)) else copy(retouch = retouch.with(values))).withLocal()

    fun localEdit(controls: Set<String>): LocalEdit? = when {
        controls.all(::isOfMask) -> masks.localEdit(controls)
        controls.all(::isLocal) -> retouch.localEdit()
        else -> null
    }
}

/** The photo before its crop, and the crop. Both are null until they are read. */
data class CropView(
    val crop: Crop? = null,
    /** All of the photo, upright and not mirrored. */
    val image: Bitmap? = null,
    /** Something else has changed the crop: this is shown until the new one is read, and cannot be moved. */
    val outdated: Boolean = false,
    /** Its slider is held. */
    val straightening: Boolean = false,
)

/** The photo as it was added, in the crop it has now, or [whole] while the Crop tool shows all of it. */
class Before(val image: Bitmap, val whole: Boolean)

/** The photo between these edges, from 0 to 1, with more in it than the preview has; made for [part] after so many edits. */
class Detail(
    val image: Bitmap, val left: Double, val top: Double, val right: Double, val bottom: Double,
    /** Not all there is: it would not have fit in memory. */
    val reduced: Boolean,
    val part: Part, val edit: Int,
)

/** Not a data class: the same words again are a new message. A [quiet] one is for screen readers only: the photo shows it. */
class Done(@StringRes val text: Int, val quiet: Boolean = false)

/** The open photo: its preview and its adjustments. The functions are called on the UI thread. */
class EditorViewModel(
    private val photoId: ULong,
    private val editor: EditorHost,
    private val thumbnails: Thumbnails,
    private val edits: EditQueue,
    private val stamps: StampStore,
    /** The engine has copied settings: from any photo, until the app ends. */
    private val copied: MutableStateFlow<Boolean> = MutableStateFlow(false),
) : ViewModel() {
    /** [edit] counts the edits, so that each asks for a new preview. */
    private data class Request(val width: Int, val height: Int, val attempt: Int = 0, val edit: Int = 0, val draft: Boolean = false)

    private class Drag(val controls: Set<String>, val from: Map<String, Control>, val local: LocalEdit?) {
        val engineControls = controls.flatMap(::engineControls)
        val isLocal = controls.all(::isLocal)

        /** The newest change the engine does not have yet; it is told the number of the drag. Null when no edit is waiting to take it. */
        val next = AtomicReference<((EditorInterface, Long?) -> Unit)?>(null)

        // these two are used by the edits only, which run one after the other
        var number: Long? = null
        var failed = false
    }

    private val _state = MutableStateFlow(EditorState())
    val state = _state.asStateFlow()
    val canPaste = copied.asStateFlow()

    /** Holds only the newest request, and one coroutine works on it: requests that come in during a render replace each other. */
    private val request = MutableStateFlow<Request?>(null)

    @Volatile
    private var drag: Drag? = null

    /** What a finger held when something else ended its drag: until it lifts, the rest of its way changes nothing. */
    private var cut: Set<String>? = null

    /** This photo's edits that are not done yet, the running one included. Counted before their value shows. */
    private val waiting = AtomicInteger()

    /** Commands on their way that change any adjustment. Until the sliders show what came of it, an edit would start from old values. */
    private val replacing = AtomicInteger()

    /** Those of them after which a spot can be another one than before, as after an undo: what is selected is not known until then. */
    private val shuffling = AtomicInteger()

    /** The edits after the last of these. */
    @Volatile
    private var shuffledAt = 0

    /** The Retouch or the Mask tool while it is open. */
    @Volatile
    private var marking: Tool? = null

    /** And what it shows on the photo is this photo's. */
    @Volatile
    private var marksRead = false

    /** They could not be read, so [retry] has to. */
    @Volatile
    private var marksMissed = false

    /** The sliders, the history and the photo's own facts are there. */
    @Volatile
    private var loaded = false

    /** The edits after the last command that can have changed the crop too, and those the [EditorState.image] has. */
    @Volatile
    private var replacedAt = 0

    @Volatile
    private var shownEdit = 0

    /** An edit went wrong and the sliders have not been brought back yet. Used by the edits only. */
    private var astray = false

    /** What a finger or key changes in the crop until it is let go, and the crop it began with. */
    private class CropDrag(val edit: CropEdit, val from: Crop, val gesture: Any?)

    private var cropDrag: CropDrag? = null

    /** What the slider for the amount was moved to, until the photo has it: previews are made with it. */
    private val tried = AtomicReference<PresetAmount?>()

    /** That slider is held. */
    @Volatile
    private var amountHeld = false

    /** One of the stamp's sliders is held: it is kept when that is let go. */
    private var stampHeld = false

    private var language = Locale.ENGLISH

    /** Of the edits that are [waiting], those that put a preset on the photo: that slider need not wait for them. */
    private val applying = AtomicInteger()

    /** The gesture on the frame that is over for the crop, also when the finger is still down. */
    private var endedGesture: Any? = null

    /** The crop the engine has; null until it is read. Used by the edits only. */
    private var engineCrop: Crop? = null

    /** An edit came too fast for the uncropped photo to be shown. Used by the edits only. */
    private var cropMissed = false

    /** The Crop tool is open. Its view stays until the photo is there without it. */
    @Volatile
    private var cropping = false

    private var beforeJob: Job? = null

    /** The [part] is what is on the screen of a photo that is zoomed in; null while all of it is. Another [attempt] asks for it again. */
    private data class Look(val part: Part?, val attempt: Int = 0)

    private val look = MutableStateFlow(Look(null))

    init {
        viewModelScope.launch {
            combine(look, request.filterNotNull(), state.map { it.comparing }.distinctUntilChanged(), ::Triple).collectLatest { (look, request, before) -> showDetail(look.part, request, before) }
        }
        viewModelScope.launch { request.filterNotNull().collect { render(it) } }
        // also when another mask is the selected one, whatever did that
        viewModelScope.launch { state.map { it.masks.overlay }.distinctUntilChanged().drop(1).collect { preview(draft = false) } }
    }

    /** Asks for a preview that fits [width] x [height] pixels. */
    fun fit(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val last = request.getAndUpdate { it?.copy(width = width, height = height) ?: Request(width, height) }
        if (last?.width != width || last.height != height) forgetBefore()
    }

    /** The photo is zoomed in, and [part] of it is on the screen. */
    fun look(part: Part?) {
        look.update { it.copy(part = part) }
    }

    /** What needed the memory is over: detail that was made without enough of it is made again. */
    fun completeDetail() {
        if (state.value.run { detail?.reduced == true || detailBefore?.reduced == true }) look.update { it.copy(attempt = it.attempt + 1) }
    }

    /**
     * Once the photo rests, the part of it that is on the screen comes with all of its detail; until then the preview is there,
     * enlarged. A started one cannot be stopped and is shown even when the photo has moved on, but not when it was edited.
     */
    private suspend fun showDetail(part: Part?, request: Request, before: Boolean) {
        if (part == null) return _state.update { it.copy(detail = null, detailBefore = null) }
        // while a slider is dragged the processor is needed for the drafts
        if (request.draft) return
        delay(150)
        val loaded = state.first { !it.loading }
        val shown = if (before) loaded.detailBefore else loaded.detail
        if (shown?.part == part && shown.edit == request.edit && !shown.reduced) return
        // the preview has it all already
        if (loaded.full.let { it == null || it.width <= (loaded.image?.width ?: 0) }) return
        // meanwhile the photo can be without its crop
        edits.awaitEarlier()
        if (cropping || drag != null || tried.get() != null) return
        withContext(NonCancellable) {
            _state.update { it.copy(detailing = true) }
            try {
                val size = RegionRequest(
                    photoId, part.left, part.top, part.right, part.bottom, part.width.toUInt(), part.height.toUInt(), before,
                    maskOverlay = overlay.takeUnless { before }, stamp = state.value.stamp?.drawn.takeUnless { before },
                )
                val detail = editor.call { it.renderRegion(size).run { Detail(image.toBitmap(), left, top, right, bottom, reduced, part, request.edit) } }
                _state.update {
                    when {
                        this@EditorViewModel.request.value?.edit != request.edit || look.value.part == null -> it
                        before -> it.copy(detailBefore = detail)
                        else -> it.copy(detail = detail)
                    }
                }
            } catch (_: EditorException.InvalidRequest) {
                // the photo is gone, which its preview tells
            } catch (e: EditorException) {
                _state.update { it.copy(notice = e) }
            } finally {
                _state.update { it.copy(detailing = false) }
            }
        }
    }

    /** Shows the photo before its edits until this is turned off or something is edited. The crop stays: the two lie on each other. */
    fun compare(on: Boolean) {
        _state.update { it.copy(comparing = on) }
        if (on) renderBefore()
    }

    private fun renderBefore() {
        val size = request.value ?: return
        if (state.value.before != null || beforeJob?.isActive == true) return
        val whole = cropping
        beforeJob = viewModelScope.launch {
            try {
                val look = PreviewRequest(photoId, size.width.toUInt(), size.height.toUInt(), draft = false, before = true)
                val image = if (whole) {
                    edits.run { editor.call { it.wholePhoto(engineCrop ?: it.crop(photoId), look) } }
                } else {
                    edits.awaitEarlier()
                    editor.call { it.renderPreview(look).toBitmap() }
                }
                _state.update { it.copy(before = Before(image, whole)) }
            } catch (e: EditorException) {
                _state.update { it.copy(comparing = false, notice = e) }
            }
        }
    }

    /** It is of another size or crop now. */
    private fun forgetBefore() {
        beforeJob?.cancel()
        beforeJob = null
        _state.update { it.copy(before = null, detailBefore = null) }
        if (state.value.comparing) renderBefore()
    }

    /** What is edited has to be seen. */
    private fun endCompare() {
        if (!state.value.comparing && state.value.before == null && beforeJob == null) return
        _state.update { it.copy(comparing = false) }
        forgetBefore()
    }

    fun retry() = request.update { it?.copy(attempt = it.attempt + 1, draft = false) }

    /**
     * A slider moves, or a color wheel with its two [values]. All of it up to [endDrag] is one step in the history; meanwhile
     * the other sliders stand still: false, as while all adjustments are replaced.
     */
    fun drag(values: Map<String, Double>, label: String = editLabel(values.keys)): Boolean {
        if (values.keys == cut) return false
        values[PRESET_AMOUNT]?.let { return moveAmount(it) }
        if (values.keys.all(::isOfStamp)) return moveStamp(values)
        if (CROP_ANGLE in values) return moveCrop(CropEdit.Straighten) { it.straightened(values.getValue(CROP_ANGLE), size(it)) }
        if (drag == null && forNextSpot(values)) {
            _state.update { it.copy(sizing = values.keys.any(::isOfTip)) }
            return true
        }
        if (isHeld(values.keys)) return false
        val drag = hold(values.keys) ?: return false
        val moved = engineValues(values, drag.from)
        move(drag, label, { show(moved) }) { editor, number -> editor.put(drag.local, moved, number) }
        return true
    }

    /** Begins to drag [controls] or goes on with it. Null while something else is held. */
    private fun hold(controls: Set<String>): Drag? =
        (drag ?: Drag(controls.toSet(), state.value.controls, state.value.localEdit(controls)).also { drag = it }).takeIf { it.controls == controls }

    /** Shows the next of a [drag] at once. The engine gets each [change] or, when it is slower, the newest of them. */
    private fun move(drag: Drag, label: String, show: () -> Unit, change: (EditorInterface, Long?) -> Unit) {
        endCompare()
        waiting.incrementAndGet()
        show()
        // an edit that is waiting takes this change along instead of the one it was made for
        if (drag.next.getAndSet(change) != null) {
            waiting.decrementAndGet()
            return
        }
        add {
            val newest = drag.next.getAndSet(null) ?: change
            val failure = attempt { editor ->
                fun begin() = editor.beginDrag(photoId, label).also { drag.number = it }
                val running = drag.number
                if (running == null) begin()
                try {
                    newest(editor, running)
                } catch (e: EditorException.InvalidRequest) {
                    // removing another photo ends the drag; without a new one every move would be a step of its own
                    if (running == null) throw e
                    begin()
                    newest(editor, null)
                }
            }
            if (failure != null) drag.failed = true
            preview(draft = true)
        }
    }

    fun drag(control: String, value: Double) = drag(mapOf(control to value))

    /** Lets go of the slider or wheel for [controls], or of whatever is held. */
    fun endDrag(controls: Set<String>? = null) {
        if (controls == null || controls.any(::isOfTip)) _state.update { it.copy(sizing = false) }
        if (controls != null && controls == cut) cut = null
        if (controls == null || controls == AmountOnly) endAmount()
        if (controls == null || controls.all(::isOfStamp)) endStamp()
        if (controls == null) endCrop() else if (controls == setOf(CROP_ANGLE)) endCrop(CropEdit.Straighten)
        val drag = drag?.takeIf { controls == null || it.controls == controls } ?: return
        this.drag = null
        waiting.incrementAndGet()
        add {
            val failure = attempt { if (drag.number != null) it.endDrag(photoId) }
            settle(reload = drag.failed || failure != null)
        }
    }

    fun endDrag(control: String) = endDrag(setOf(control))

    /** A finger or key changes the [curve] of a [channel]. All of it up to [endCurve] is one step in the history. */
    fun moveCurve(channel: CurveChannel, curve: ToneCurve, label: String = curveLabel(channel)): Boolean {
        if (cut == CurveOnly || replacing.get() > 0 || channel !in state.value.curves) return false
        val drag = hold(CurveOnly) ?: return false
        move(drag, label, { _state.update { it.copy(curves = it.curves + (channel to curve)) } }) { editor, number ->
            editor.setCurve(photoId, channel, curve, number)
        }
        return true
    }

    fun endCurve() = endDrag(CurveOnly)

    /** The same in one step. False while something is held. */
    fun setCurve(channel: CurveChannel, curve: ToneCurve, reset: Boolean = false): Boolean {
        if (drag != null || !moveCurve(channel, curve, curveLabel(channel, reset))) return false
        endCurve()
        return true
    }

    /** Before a command that changes what is held. */
    private fun cutDrag() {
        (drag?.controls ?: AmountOnly.takeIf { amountHeld } ?: setOf(CROP_ANGLE).takeIf { cropDrag?.edit == CropEdit.Straighten })?.let { cut = it }
        endDrag()
    }

    fun set(control: String, value: Double) {
        if (isOfStamp(control)) return changeStamp { it.with(mapOf(control to value)) }
        when (control) {
            CROP_ANGLE -> changeCrop(CropEdit.Straighten) { it.straightened(value, size(it)) }
            PRESET_AMOUNT -> setAmount(value)
            else -> change(mapOf(control to value))
        }
    }

    /** Brings [controls] back in one step. False while a slider is held or all adjustments are replaced. */
    fun reset(controls: Set<String>): Boolean {
        if (controls == setOf(CROP_ANGLE)) return changeCrop(CropEdit.Straighten) { it.straightened(0.0, size(it)) }
        if (controls == AmountOnly) return setAmount(PresetAmountSpec.default)
        if (drag != null || isHeld(controls)) return false
        val defaults = controls.associateWith { state.value.controls[it]?.spec?.default ?: return false }
        if (controls.all(::isOfStamp)) {
            changeStamp { it.with(defaults) }
            return true
        }
        change(defaults, editLabel(controls, reset = true))
        return true
    }

    fun reset(control: String) = reset(setOf(control))

    /** Keeps the settings in [groups] for [paste], here or on another photo. */
    fun copy(groups: Set<CopyGroup>) = tell(R.string.copy_done) { editor ->
        editor.copySettings(photoId, groups.map { it.id })
        copied.value = true
    }

    fun paste() = replace(R.string.paste_done) { it.pasteSettings(photoId) }

    /**
     * What shows at [x], [y] of the photo is meant to be grey; both from 0 to 1. False when it shows a crop that is not there any
     * more, as just after an undo: it would be another place.
     */
    fun pickNeutral(x: Double, y: Double): Boolean {
        if (replacing.get() > 0 || shownEdit < replacedAt) return false
        replace(R.string.neutral_picked, quiet = true) { it.pickNeutral(photoId, x, y) }
        return true
    }

    /** Shows on the switch at once. */
    fun setBlackAndWhite(on: Boolean) {
        _state.update { it.copy(blackAndWhite = on) }
        replace(null) { it.setBlackAndWhite(photoId, on) }
    }

    /** In place of the one before it, whose step in the history it takes. The one that is applied keeps its amount. */
    fun applyPreset(id: String) {
        // with another edit on its way, such as an undo, the one that shows can be gone when this comes
        if (waiting.get() > applying.get() || state.value.preset?.presetId != id) put(id.withAmount(PresetAmountSpec.default), R.string.preset_applied)
    }

    private fun String.withAmount(amount: Double) = PresetAmount(this, amount.roundToInt().toUInt())

    private fun put(preset: PresetAmount, @StringRes done: Int? = null) {
        applying.incrementAndGet()
        val whenDone = { if (applying.decrementAndGet() == 0) _state.update { it.copy(applying = false) } }
        replace(null, show = { it.withPreset(preset).copy(applying = true) }, whenDone = whenDone) { editor ->
            try {
                editor.applyPreset(photoId, preset.presetId, preset.amount)
                if (done != null) _state.update { it.copy(done = Done(done, quiet = true)) }
            } catch (_: EditorException.Corrupt) {
                // the photo is not what is damaged
                _state.update { it.copy(done = Done(R.string.preset_damaged)) }
            } finally {
                tried.compareAndSet(preset, null) // the finger can have moved on by now
            }
        }
    }

    /** False when the amount cannot be moved now. */
    private fun canSetAmount() = amountHeld || (drag == null && waiting.get() <= applying.get())

    /** The photo is only shown with the amount; it gets the last one in [endAmount]. */
    private fun moveAmount(amount: Double): Boolean {
        val preset = state.value.preset?.presetId?.takeIf { canSetAmount() }?.withAmount(amount) ?: return false
        endCompare()
        amountHeld = true
        tried.set(preset)
        _state.update { it.withPreset(preset) }
        preview(draft = true)
        return true
    }

    private fun endAmount() {
        if (!amountHeld) return
        amountHeld = false
        tried.get()?.let { put(it) }
    }

    private fun setAmount(amount: Double): Boolean {
        val preset = state.value.preset?.takeIf { !amountHeld && canSetAmount() } ?: return false
        preset.presetId.withAmount(amount).let { if (it != preset) put(it) }
        return true
    }

    /** The month in a stamp is in this one. */
    fun speak(language: Locale) {
        this.language = language
        state.value.stamp?.let { if (it.language != language) show(it.copy(language = language)) }
    }

    /** It is no edit: there is no step for it in the history, and the photo's other settings need not be there yet. */
    fun changeStamp(change: (Stamp) -> Stamp) {
        endDrag()
        val stamp = state.value.stamp ?: return
        val changed = change(stamp.stamp)
        show(stamp.copy(stamp = changed))
        stamps.save(photoId, changed, before = stamp.stamp)
    }

    private fun moveStamp(values: Map<String, Double>): Boolean {
        val stamp = state.value.stamp?.takeIf { drag == null } ?: return false
        stampHeld = true
        show(stamp.copy(stamp = stamp.stamp.with(values)), draft = true)
        return true
    }

    private fun endStamp() {
        if (!stampHeld) return
        stampHeld = false
        val stamp = state.value.stamp?.stamp ?: return
        stamps.save(photoId, stamp, before = stamps.of(photoId))
        preview(draft = false)
    }

    private fun show(stamp: StampOnPhoto, draft: Boolean = false) {
        val before = state.value.stamp?.drawn
        _state.update { it.copy(stamp = stamp).withLocal() }
        if (stamp.drawn == before) return
        endCompare()
        preview(draft)
    }

    /** The preset can have been deleted meanwhile. */
    fun readPreset() {
        waiting.incrementAndGet()
        add { settle(reload = false) {} }
    }

    fun resetAll() = replace(R.string.reset_all_done) { it.resetAll(photoId) }

    /** What is held is a step first, and that one is undone. */
    fun undo() = replace(R.string.undone, quiet = true) { it.undo(photoId) }

    fun redo() = replace(R.string.redone, quiet = true) { it.redo(photoId) }

    /** Goes to a step of [history]. */
    fun restore(step: Int) = replace(null) { it.restoreStep(photoId, step) }

    fun setFavorite(favorite: Boolean) = tell(if (favorite) R.string.favorite_added else R.string.favorite_removed) { editor ->
        try {
            editor.setFavorite(photoId, favorite)
        } finally {
            // the engine keeps what it could not save yet
            val photo = editor.photo(photoId)
            _state.update { it.copy(photo = photo) }
        }
    }

    /** With every edit made before this call, the one that is held included. Null when it could not be read, which is told as a notice. */
    suspend fun history(): History? {
        endDrag()
        edits.awaitEarlier()
        var history: History? = null
        attempt { history = it.history(photoId) }
        return history
    }

    fun doneShown(done: Done) = _state.update { if (it.done == done) it.copy(done = null) else it }

    /** Runs a [command] that leaves the adjustments as they are. */
    private fun tell(@StringRes done: Int, command: (EditorInterface) -> Unit) {
        endDrag()
        edits.add { if (attempt(command) == null) _state.update { it.copy(done = Done(done)) } }
    }

    /** Runs a [command] after which any adjustment can be another. */
    private fun replace(
        @StringRes done: Int?,
        quiet: Boolean = false,
        shuffles: Boolean = true,
        /** It changes the photo. */
        preview: Boolean = true,
        /** What of it is known before it is done. */
        show: (EditorState) -> EditorState = { it },
        whenDone: () -> Unit = {},
        command: (EditorInterface) -> Unit,
    ) {
        cutDrag()
        endCompare()
        replacing.incrementAndGet()
        if (shuffles) shuffling.incrementAndGet()
        waiting.incrementAndGet()
        _state.update(show)
        add(whenDone) {
            if (attempt(command) == null && done != null) _state.update { it.copy(done = Done(done, quiet)) }
            forgetCrop()
            settle(reload = true) { if (preview) preview(draft = false) }
            replacedAt = request.value?.edit ?: 0
            replacing.decrementAndGet()
            if (shuffles) {
                shuffledAt = replacedAt
                shuffling.decrementAndGet()
                placeMarks()
            }
        }
    }

    /** These adjustments cannot be moved now: something changes them all, or they are not there. */
    private fun isHeld(controls: Set<String>) =
        (if (controls.all(::isLocal)) shuffling.get() > 0 || !marksRead else replacing.get() > 0) || controls.any { it !in state.value.controls }

    /** With nothing selected the sliders of the Retouch tool change nothing in the photo. */
    private fun forNextSpot(values: Map<String, Double>): Boolean {
        if (!values.keys.all(::isLocal) || state.value.localEdit(values.keys) != null || values.keys.any { it !in state.value.controls }) return false
        show(values)
        return true
    }

    private fun EditorInterface.put(local: LocalEdit?, values: Map<String, Double>, drag: Long? = null) =
        if (local == null) setControls(photoId, values, drag) else local.change(this, photoId, values, drag)

    fun noticeShown(notice: EditorException) = _state.update { if (it.notice == notice) it.copy(notice = null) else it }

    /** The photo was left with a finger still on a slider. */
    override fun onCleared() {
        endDrag()
        cropping = false
    }

    private fun change(values: Map<String, Double>, label: String = editLabel(values.keys)) {
        val now = state.value.controls
        if (drag != null || forNextSpot(values) || isHeld(values.keys) || values.all { (control, value) -> now[control]?.value == value }) return
        val local = state.value.localEdit(values.keys)
        endCompare()
        val changed = engineValues(values, now)
        waiting.incrementAndGet()
        show(changed)
        add {
            val failure = attempt {
                // a drag of one move: only a drag can have a label. Not by its number: removing another photo can have ended it,
                // and then this is a step without a name
                it.beginDrag(photoId, label)
                try {
                    it.put(local, changed)
                } finally {
                    it.endDrag(photoId)
                }
            }
            settle(reload = failure != null)
        }
    }

    private fun add(whenDone: () -> Unit = {}, edit: suspend () -> Unit) = edits.add {
        edit()
        waiting.decrementAndGet()
        whenDone()
    }

    private fun show(values: Map<String, Double>) = _state.update {
        if (values.keys.all(::isLocal)) return@update it.withLocal(values)
        val changed = values.mapNotNull { (control, value) -> it.controls[control]?.let { shown -> control to shown.copy(value = value) } }
        it.copy(controls = (it.controls + changed).withBrightness())
    }

    private suspend fun attempt(command: (EditorInterface) -> Unit): EditorException? = try {
        editor.call(command)
        null
    } catch (e: EditorException) {
        _state.update { it.copy(notice = e) }
        e
    }

    /**
     * After an edit: the photo has a new revision and gets a sharp preview. [reload] brings the sliders back to what the engine
     * has. Only the engine knows that after a failure: it keeps an edit it could not save, but choosing the photo for the edit
     * can fail with the same error, and then there was no edit.
     */
    private suspend fun settle(reload: Boolean, show: () -> Unit = { preview(draft = false) }) {
        if (reload) astray = true
        try {
            val (photo, history, preset) = editor.call { Triple(it.photo(photoId), it.history(photoId), it.appliedPreset(photoId)) }
            // with more edits to come the engine's values are old already; the last of them brings the sliders back
            val (controls, looks, marks) = if (astray && waiting.get() == 1) {
                editor.call { Triple(it.sliders(photoId), it.looks(photoId), it.marks()) }
            } else {
                Triple(null, null, null)
            }
            var isBack = false
            _state.update {
                val current = controls?.takeIf { waiting.get() == 1 }
                // this can run twice, and the second time an edit can have come
                isBack = current != null
                val held = it.controls.filterKeys { id -> drag?.engineControls?.contains(id) == true }
                it.copy(
                    photo = photo, canUndo = history.canUndo, canRedo = history.canRedo,
                    controls = if (current == null) it.controls else (current + held).withBrightness(),
                    blackAndWhite = if (current == null || looks == null) it.blackAndWhite else looks.blackAndWhite,
                    // what a finger holds stays as it shows, like the sliders
                    curves = if (current == null || looks == null || drag?.controls == CurveOnly) it.curves else looks.curves,
                ).run { if (current == null || marks == null || drag?.isLocal == true) this else marks(this) }.withCropAngle().withLocal()
                    // with others on their way this one is not the last
                    .withPreset(if (waiting.get() == 1 && !amountHeld) preset else it.preset).copy(version = Any())
            }
            // the marks a finger holds one of are read when it lets go
            if (isBack && (marking == null || drag?.isLocal != true)) astray = false
        } catch (_: EditorException) {
            // it was told already, or the preview will
        }
        show()
    }

    /** With the frame the photo behind it stays the same. */
    private fun previewBehindFrame() {
        if (cropMissed || !cropping || cropNow == null) preview(draft = false)
    }

    /** Opens the Retouch or the Mask tool; any other [tool] closes it. */
    fun openMarks(tool: Tool) {
        val opened = tool.takeIf { it == Tool.Retouch || it == Tool.Mask }
        if (opened == marking) return
        endDrag()
        marking = opened
        marksRead = false
        // it can have been turned or cropped since, and with it everything on it
        _state.update { it.copy(retouch = it.retouch.copy(selected = null, placed = false), masks = it.masks.copy(placed = false, shown = false)).withLocal() }
        if (opened != null) readMarks(opened)
    }

    private fun readMarks(opened: Tool) = edits.add {
        marksMissed = null != attempt { editor ->
            val marks = editor.marks()
            // another tool can be open by now
            if (marks == null || marking != opened) return@attempt
            _state.update { marks(it).withLocal() }
            marksRead = true
            placeMarks()
        }
    }

    /** Reads what the open tool has on the photo, to be put into the state. */
    private fun EditorInterface.marks(): ((EditorState) -> EditorState)? = when (marking) {
        Tool.Retouch -> retouch(photoId).let { read -> { it.copy(retouch = it.retouch.reloaded(read)) } }
        Tool.Mask -> masks(photoId).let { read -> { it.copy(masks = it.masks.reloaded(read)) } }
        else -> null
    }

    /** The photo on the screen is the one the marks were read from, not the one before an undo or without the crop. */
    private fun areMarksPlaced(state: EditorState) =
        marking != null && marksRead && state.opened && state.crop == null && shuffling.get() == 0 && shownEdit >= shuffledAt

    /** After each thing that can have made it so. */
    private fun placeMarks() = _state.update {
        if (!areMarksPlaced(it)) return@update it
        it.copy(retouch = it.retouch.copy(placed = marking == Tool.Retouch), masks = it.masks.copy(placed = marking == Tool.Mask))
    }

    /** False while the masks are not known. */
    private val masksRead get() = marking == Tool.Mask && marksRead && shuffling.get() == 0

    /** In the middle of [seen], the part of the photo that is on the screen. */
    fun addMask(kind: MaskKind, seen: CropRect) {
        if (!masksRead) return
        val shape = newShape(kind, state.value.masks.frame, seen)
        edit(R.string.mask_added, { it.copy(masks = it.masks.plus(shape)) }) {
            it.addMask(photoId, kind, shape)
        }
    }

    /** To the selected mask. */
    fun addMaskPart(op: MaskOp, kind: MaskKind, seen: CropRect) {
        val masks = state.value.masks
        val mask = masks.mask?.takeIf { masksRead } ?: return
        val shape = newShape(kind, masks.frame, seen)
        edit(R.string.mask_part_added, { it.copy(masks = it.masks.plus(MaskPart(shape, op))) }) {
            it.addPart(photoId, mask.id, mask.parts.size, op, kind, shape)
        }
    }

    fun selectMask(id: Long) = select(id, null)
    fun selectMaskPart(index: Int) = select(state.value.masks.mask?.id, index)

    private fun select(mask: Long?, part: Int?) {
        val before = state.value.masks
        val after = before.copy(chosen = mask, chosenPart = part)
        if (after.mask === before.mask && after.partIndex == before.partIndex) return
        // a finger that still holds something would go on with that of the other one
        cutDrag()
        _state.update { it.copy(masks = it.masks.copy(chosen = mask, chosenPart = part, erasing = false)).withLocal() }
    }

    /** Paints red what the selected mask takes in. */
    fun showMask(on: Boolean) {
        endCompare()
        _state.update { it.copy(masks = it.masks.copy(shown = on)) }
    }

    fun deleteMask() {
        val id = state.value.masks.mask?.id?.takeIf { masksRead } ?: return
        edit(R.string.mask_deleted, { it.copy(masks = it.masks.withoutMask()) }) { it.deleteMask(photoId, id) }
    }

    /** The selected one of the shapes the mask is made of. */
    fun deleteMaskPart() {
        val masks = state.value.masks
        val id = masks.mask?.id?.takeIf { masksRead && masks.canDeletePart } ?: return
        edit(R.string.mask_part_deleted, { it.copy(masks = it.masks.withoutPart()) }) { it.deletePart(photoId, id, masks.partIndex) }
    }

    /** False while it is not known which mask has this [id]. */
    fun renameMask(id: Long, name: String): Boolean {
        if (!masksRead || state.value.masks.all.none { it.id == id }) return false
        edit(R.string.mask_renamed, { it.copy(masks = it.masks.renamed(id, name)) }, preview = false) { it.renameMask(photoId, id, name) }
        return true
    }

    /** A finger or key changes the shape of the mask. All of it up to [endShape] is one step in the history. */
    fun moveShape(shape: MaskShape): Boolean {
        val masks = state.value.masks
        val mask = masks.mask
        if (cut == Shape || mask == null || !masks.placed || !areMarksPlaced(state.value)) return false
        val drag = hold(Shape) ?: return false
        val label = if (shape !is Painted) MASK_SHAPE_LABEL else if (masks.erases) MASK_ERASE_LABEL else MASK_PAINT_LABEL
        move(drag, label, { _state.update { it.copy(masks = it.masks.with(shape)) } }) { editor, number ->
            editor.setShape(photoId, mask.id, masks.partIndex, shape, number)
        }
        return true
    }

    fun endShape() = endDrag(Shape)

    fun setErasing(erasing: Boolean) = _state.update { it.copy(masks = it.masks.copy(erasing = erasing)) }

    fun setRetouchMode(mode: RetouchMode) {
        val (retouch, selected) = state.value.retouch.let { it to it.selected }
        if (mode == retouch.mode || shuffling.get() > 0) return
        // spots can be made into each other
        if (selected == null || retouch.spot == null || mode == RetouchMode.RedEye) {
            cutDrag()
            return _state.update { it.copy(retouch = it.retouch.copy(mode = mode, selected = null)).withLocal() }
        }
        editSpots(null, { it.copy(mode = mode, spots = it.spots.mapIndexed { index, spot -> if (index == selected) spot.copy(mode = mode) else spot }) }) {
            it.setSpotMode(photoId, selected, mode)
        }
    }

    /** One of the spots, or of the eyes in their mode; null for none. */
    fun select(index: Int?) {
        if (shuffling.get() > 0) return
        // a finger that still holds a slider would go on with that of the other one
        cutDrag()
        _state.update {
            val retouch = it.retouch.copy(selected = index)
            it.copy(retouch = retouch.copy(mode = retouch.spot?.mode ?: retouch.mode)).withLocal()
        }
    }

    /** Repairs where a finger was on the photo. False while that is about to look different. */
    fun repair(points: List<PhotoPoint>): Boolean {
        val retouch = state.value.retouch
        if (!retouch.placed || !areMarksPlaced(state.value) || points.isEmpty()) return false
        val spot = retouch.brush.run { Spot(retouch.mode, points, size, feather, opacity) }
        editSpots(R.string.spot_added, { it.copy(spots = it.spots + spot, selected = it.spots.size) }) { it.addSpot(photoId, spot) }
        return true
    }

    fun repairEye(eye: RedEye): Boolean {
        if (!state.value.retouch.placed || !areMarksPlaced(state.value)) return false
        editSpots(R.string.eye_added, { it.copy(eyes = it.eyes + eye, selected = it.eyes.size) }) { it.addEye(photoId, eye) }
        return true
    }

    fun deleteSelected() {
        val retouch = state.value.retouch
        val index = retouch.selected?.takeIf { shuffling.get() == 0 } ?: return
        val isEye = retouch.eye != null
        editSpots(R.string.spot_deleted, {
            if (isEye) it.copy(eyes = it.eyes.without(index), selected = null) else it.copy(spots = it.spots.without(index), selected = null)
        }) { if (isEye) it.deleteEye(photoId, index) else it.deleteSpot(photoId, index) }
    }

    private fun <T> List<T>.without(index: Int) = filterIndexed { at, _ -> at != index }

    fun refreshSource() {
        val index = state.value.retouch.selected?.takeIf { shuffling.get() == 0 && state.value.retouch.spot != null } ?: return
        editSpots(null, { it }) {
            val done = try {
                it.refreshSource(photoId, index)
                Done(R.string.source_changed, quiet = true)
            } catch (_: EditorException.InvalidRequest) {
                Done(R.string.no_other_source)
            }
            _state.update { state -> state.copy(done = done) }
        }
    }

    private fun editSpots(@StringRes done: Int?, change: (Retouch) -> Retouch, command: (EditorInterface) -> Unit) =
        edit(done, { it.copy(retouch = change(it.retouch)) }, command = command)

    /** Shows [change] at once: what comes next counts the spots and masks as the engine will have them after the [command]. */
    private fun edit(@StringRes done: Int?, change: (EditorState) -> EditorState, preview: Boolean = true, command: (EditorInterface) -> Unit) =
        replace(done, quiet = true, shuffles = false, preview, show = { change(it).withLocal() }, command = command)

    /** Opens or closes the Crop tool. */
    fun openCrop(open: Boolean) {
        if (open == cropping) return
        endDrag()
        cropping = open
        if (open) _state.update { it.copy(crop = it.crop ?: CropView()) }
        forgetBefore()
        // while the photo before its edits is made for the tool, the engine has no crop: the photo without the tool comes after it
        if (open) preview(draft = false) else edits.add { preview(draft = false) }
    }

    /**
     * A finger or key changes the crop, always from the one it began with: one step in the history up to [endCrop]. False when
     * it stays as it is, because something else is held or changes it. A [gesture] that has met this is over: it counts from where
     * it began, and would do all of it again to another crop.
     */
    fun moveCrop(edit: CropEdit, gesture: Any? = null, change: (Crop) -> Crop): Boolean {
        val held = cropDrag ?: cropNow?.let { CropDrag(edit, it, gesture) }
        if (held == null || !cropping || drag != null || replacing.get() > 0 || held.edit != edit || (gesture != null && gesture === endedGesture)) {
            if (gesture != null) endedGesture = gesture
            return false
        }
        val next = change(held.from)
        endCompare()
        cropDrag = held
        showCrop(next, straightening = edit == CropEdit.Straighten)
        return true
    }

    fun endCrop(edit: CropEdit? = null) {
        val held = cropDrag?.takeIf { edit == null || it.edit == edit } ?: return
        cropDrag = null
        endedGesture = held.gesture
        val moved = state.value.crop?.crop ?: return
        val now = if (moved.looksLike(held.from)) held.from.copy(ratio = moved.ratio) else moved
        showCrop(now)
        if (now.rect != held.from.rect || now.angle != held.from.angle) {
            waiting.incrementAndGet()
            add { settle(reload = !cropStep(held.from, now) { it.setCrop(photoId, now, held.edit) }, ::previewBehindFrame) }
        } else if (now.ratio != held.from.ratio) {
            // nothing to see in the photo, so no step: the next one takes it along
            edits.add { engineCrop = engineCrop?.copy(ratio = now.ratio) }
        }
    }

    /** All at once. False when something is held, or the crop stays. */
    private fun changeCrop(edit: CropEdit, change: (Crop) -> Crop): Boolean {
        if (cropDrag != null || !moveCrop(edit, change = change)) return false
        endCrop(edit)
        return true
    }

    fun setRatio(ratio: Ratio?) = changeCrop(CropEdit.Ratio) { it.withRatio(ratio, size(it)) }

    /** These three are false while the crop is changed by something else. */
    fun resetCrop() = turnCrop({ Crop(turned = it.turned) }) { editor, _ -> editor.resetCrop(photoId) }

    fun rotate() = turnCrop(Crop::rotatedLeft, turnsImage = true) { editor, crop -> editor.rotate(photoId, left = !crop.mirrored) }

    fun flip(horizontally: Boolean) = turnCrop({ if (horizontally) it.copy(flipH = !it.flipH) else it.copy(flipV = !it.flipV) }) { editor, _ ->
        editor.flip(photoId, horizontally)
    }

    /** Levels the photo by the lines in it, or tells that it has none. */
    fun autoStraighten() {
        if (cropNow == null || replacing.get() > 0) return
        cutDrag()
        endCompare()
        // the frame stands still until the angle is there
        replacing.incrementAndGet()
        waiting.incrementAndGet()
        add {
            val crop = state.value.crop?.takeIf { !it.outdated }?.crop
            val spec = state.value.controls[CROP_ANGLE]?.spec
            var level: Double? = null
            val failure = if (crop == null) null else attempt { level = it.levelAngle(photoId, crop) }
            val next = level?.let { angle -> crop?.straightened((if (crop.mirrored) -angle else angle).let { spec?.snap(it) ?: it }, size(crop)) }
            var right = failure == null
            when {
                // an edit before this one went wrong, which was told
                failure != null || crop == null -> {}
                next == null -> _state.update { it.copy(done = Done(R.string.no_lines)) }
                next == crop -> _state.update { it.copy(done = Done(R.string.already_level)) }
                else -> {
                    showCrop(next)
                    right = cropStep(crop, next) { it.setCrop(photoId, next, CropEdit.Straighten) }
                    if (right) _state.update { it.copy(leveled = it.leveled + 1) }
                }
            }
            if (failure != null) forgetCrop()
            settle(reload = !right, ::previewBehindFrame)
            replacing.decrementAndGet()
        }
    }

    /** The crop as it shows, where it can be changed. */
    private val cropNow get() = state.value.crop?.takeIf { cropping && !it.outdated }?.crop

    /** The photo's size as it is turned in [crop]. */
    fun size(crop: Crop) = state.value.photo.let { crop.size(it?.width?.toInt() ?: 1, it?.height?.toInt() ?: 1) }

    private fun showCrop(crop: Crop, image: Bitmap? = null, straightening: Boolean = false) =
        _state.update { it.copy(crop = it.crop?.copy(crop = crop, image = image ?: it.crop.image, straightening = straightening)).withCropAngle() }

    private fun EditorState.withCropAngle(): EditorState {
        val (angle, control) = crop?.crop?.shownAngle to controls[CROP_ANGLE]
        return if (angle == null || control == null) this else copy(controls = controls + (CROP_ANGLE to control.copy(value = angle)))
    }

    /** Runs the [command] that makes [after] of [before]. False when something went wrong, and the screen has to be brought back. */
    private suspend fun cropStep(before: Crop, after: Crop, command: (EditorInterface) -> Unit): Boolean {
        // the edit before this one went wrong: this one was made for a crop that never was
        if (engineCrop != before) {
            forgetCrop()
            return false
        }
        var revision: ULong? = null
        val failure = attempt { editor ->
            revision = editor.photo(photoId).revision
            command(editor)
        }
        // see settle(): with this error there can have been an edit or none
        val kept = failure is EditorException.NotSaved && try {
            revision != null && editor.call { it.photo(photoId).revision } != revision
        } catch (_: EditorException) {
            false
        }
        if (failure == null || kept) engineCrop = after else forgetCrop()
        return failure == null
    }

    /** Runs a [command] of the engine that is a step of its own; it is told the crop before it. */
    private fun turnCrop(change: (Crop) -> Crop, turnsImage: Boolean = false, command: (EditorInterface, Crop) -> Unit): Boolean {
        if (cropNow == null || replacing.get() > 0) return false
        cutDrag()
        endCompare()
        val before = cropNow ?: return false
        val after = change(before)
        waiting.incrementAndGet()
        showCrop(after, state.value.crop?.image?.takeIf { turnsImage }?.turned(if (before.mirrored) 90f else -90f))
        add {
            val right = cropStep(before, after) { command(it, before) }
            // turned, the photo has another size on the screen
            settle(reload = !right) { if (turnsImage) preview(draft = false) else previewBehindFrame() }
        }
        return true
    }

    private fun forgetCrop() {
        engineCrop = null
        _state.update { it.copy(crop = it.crop?.copy(outdated = true)) }
    }

    /** Upright and not mirrored. Used by the edits only: meanwhile the photo has no crop. */
    private fun EditorInterface.wholePhoto(crop: Crop, size: PreviewRequest) =
        uncropped(photoId, crop) { renderPreview(size).toBitmap() }.mirrored(crop.flipH, crop.flipV)

    /** Shows the photo behind the frame. False when it is not the time for that. */
    private suspend fun renderCrop(request: Request): Boolean = edits.run {
        if (!cropping) return@run false
        val size = PreviewRequest(photoId, request.width.toUInt(), request.height.toUInt(), false)
        val (crop, image) = editor.call { editor ->
            val crop = engineCrop ?: editor.crop(photoId)
            crop to editor.wholePhoto(crop, size)
        }
        engineCrop = crop
        cropMissed = false
        _state.update {
            when {
                it.crop == null -> it
                // what is on its way may have turned the photo again
                waiting.get() > 0 -> it.also { cropMissed = true }
                else -> it.copy(crop = CropView(it.crop.crop?.takeIf { _ -> !it.crop.outdated } ?: crop, image, straightening = it.crop.straightening), loading = false, opened = true, error = null).withCropAngle()
            }
        }
        true
    }

    private val overlay get() = state.value.masks.overlay?.toUInt()

    private fun preview(draft: Boolean) = request.update { it?.copy(edit = it.edit + 1, draft = draft) }

    private suspend fun render(request: Request) {
        if (!request.draft) _state.update { it.copy(loading = true, error = null) }
        val trying = tried.get()
        try {
            if (!loaded) load()
            if (cropping && renderCrop(request)) return
            // half the size is enough for what moves
            val scale = if (request.draft) 2 else 1
            val size = PreviewRequest(
                photoId, request.width.dividedBy(scale), request.height.dividedBy(scale), request.draft,
                maskOverlay = overlay, preset = trying, stamp = state.value.stamp?.drawn,
            )
            // other previews are asked for by an edit; this one can come while the photo is without its crop
            if (trying != null) edits.awaitEarlier()
            val (image, photo) = editor.call { it.renderPreview(size).toBitmap() to it.photo(photoId) }
            val full = IntSize(photo.outputWidth.toInt(), photo.outputHeight.toInt())
            shownEdit = request.edit
            _state.update {
                it.copy(
                    image = image, full = full, detail = it.detail?.takeIf { it.edit == request.edit }, detailBefore = it.detailBefore?.takeIf { it.edit == request.edit },
                    opened = true, loading = false, error = null, crop = it.crop.takeIf { cropping },
                )
            }
            placeMarks()
        } catch (e: EditorException) {
            _state.update {
                when {
                    // the preset can be what is wrong, which is told when the photo is to get it
                    trying != null -> it.copy(loading = false)
                    // the size is never what is wrong, see fit()
                    e is EditorException.InvalidRequest -> it.copy(loading = false, gone = true)
                    else -> it.copy(loading = false, error = e)
                }
            }
        }
    }

    private companion object {
        /** What is held when a finger is on the shape of a mask. */
        val Shape = setOf(MASK_SHAPE)

        val AmountOnly = setOf(PRESET_AMOUNT)

        /** No slider: it is only told apart by this from what else can be held. */
        val CurveOnly = setOf("curve.points")
    }

    private fun Int.dividedBy(scale: Int) = ((this + scale - 1) / scale).toUInt()

    private suspend fun load() {
        // the last edit from before this photo was left can still be on its way
        edits.awaitEarlier()
        val photo = editor.call { it.photo(photoId) }
        val stamp = StampOnPhoto(stamps.of(photoId), photo.capturedAt?.toCaptureDate(), language)
        _state.update { it.copy(photo = photo, stamp = stamp, image = it.image ?: thumbnails.cached(photo)) }
        val (controls, history, looks) = editor.call { Triple(it.sliders(photoId), it.history(photoId), it.looks(photoId)) }
        val preset = editor.call { it.appliedPreset(photoId) }
        _state.update {
            it.copy(
                controls = controls, blackAndWhite = looks.blackAndWhite, curves = looks.curves, canUndo = history.canUndo, canRedo = history.canRedo, version = Any(),
            ).withLocal().withPreset(preset)
        }
        loaded = true
        if (marksMissed) marking?.let(::readMarks)
    }
}
