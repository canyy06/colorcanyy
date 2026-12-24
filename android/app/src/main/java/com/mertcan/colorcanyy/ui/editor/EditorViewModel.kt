package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.CROP_ANGLE
import com.mertcan.colorcanyy.data.Control
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.History
import com.mertcan.colorcanyy.data.Ratio
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.autoStraighten
import com.mertcan.colorcanyy.data.beginDrag
import com.mertcan.colorcanyy.data.controls
import com.mertcan.colorcanyy.data.copySettings
import com.mertcan.colorcanyy.data.crop
import com.mertcan.colorcanyy.data.editLabel
import com.mertcan.colorcanyy.data.endDrag
import com.mertcan.colorcanyy.data.engineControls
import com.mertcan.colorcanyy.data.engineValues
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.levelAngle
import com.mertcan.colorcanyy.data.mirrored
import com.mertcan.colorcanyy.data.pasteSettings
import com.mertcan.colorcanyy.data.resetAll
import com.mertcan.colorcanyy.data.resetCrop
import com.mertcan.colorcanyy.data.restoreStep
import com.mertcan.colorcanyy.data.rotate
import com.mertcan.colorcanyy.data.setControls
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.setFavorite
import com.mertcan.colorcanyy.data.setRatio
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.data.turned
import com.mertcan.colorcanyy.data.uncropped
import com.mertcan.colorcanyy.data.withBrightness
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.engine.PreviewRequest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditorState(
    val photo: PhotoInfo? = null,
    /** The thumbnail until the preview is there. */
    val image: Bitmap? = null,
    /** The preview has been there: loading only makes a new one, for another size. */
    val opened: Boolean = false,
    val loading: Boolean = true,
    val error: EditorException? = null,
    /** The library does not have this photo any more. */
    val gone: Boolean = false,
    /** The adjustments by their id, empty until the photo is there. A drag shows here before the engine has it. */
    val controls: Map<String, Control> = emptyMap(),
    /** An edit went wrong, to be told once. */
    val notice: EditorException? = null,
    /** Something was done that does not show in the photo, to be told once. */
    val done: Done? = null,
    /** While the Crop tool is open. */
    val crop: CropView? = null,
    /** How often the lines in the photo have levelled it: the screen reader is not at the slider. */
    val leveled: Int = 0,
)

/** The photo before its crop, and the crop. Both are null until they are read. */
data class CropView(
    val crop: Crop? = null,
    /** All of the photo, upright and not mirrored. */
    val image: Bitmap? = null,
    /** The engine does not tell how this photo is cropped: no frame until the crop is reset. */
    val unknown: Boolean = false,
    /** Its slider is held. */
    val straightening: Boolean = false,
)

/** Not a data class: the same words again are a new message. */
class Done(@StringRes val text: Int)

/** The open photo: its preview and its adjustments. The functions are called on the UI thread. */
class EditorViewModel(
    private val photoId: ULong,
    private val editor: EditorHost,
    private val thumbnails: Thumbnails,
    private val edits: EditQueue,
    /** The engine has copied settings: from any photo, until the app ends. */
    private val copied: MutableStateFlow<Boolean> = MutableStateFlow(false),
) : ViewModel() {
    /** [edit] counts the edits, so that each asks for a new preview. */
    private data class Request(val width: Int, val height: Int, val attempt: Int = 0, val edit: Int = 0, val draft: Boolean = false)

    private class Drag(val controls: Set<String>, val from: Map<String, Control>) {
        val engineControls = controls.flatMap(::engineControls)

        /** The newest value the engine does not have yet. Null when no edit is waiting to take it. */
        val next = AtomicReference<Map<String, Double>?>(null)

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

    /** This photo's edits that are not done yet, the running one included. Counted before their value shows. */
    private val waiting = AtomicInteger()

    /** Commands on their way that change any adjustment. Until the sliders show what came of it, an edit would start from old values. */
    private val replacing = AtomicInteger()

    /** An edit went wrong and the sliders have not been brought back yet. Used by the edits only. */
    private var astray = false

    /** What a finger or key changes in the crop until it is let go, and the crop it began with. */
    private class CropDrag(val edit: CropEdit, val from: Crop, val gesture: Any?)

    private var cropDrag: CropDrag? = null

    /** The gesture on the frame that is over for the crop, also when the finger is still down. */
    private var endedGesture: Any? = null

    /** The crop the engine has; null until it is read, and when it is not known. Used by the edits only. */
    private var engineCrop: Crop? = null

    /** An edit came too fast for the uncropped photo to be shown. Used by the edits only. */
    private var cropMissed = false

    /** The Crop tool is open. Its view stays until the photo is there without it. */
    @Volatile
    private var cropping = false

    init {
        viewModelScope.launch { request.filterNotNull().collect { render(it) } }
    }

    /** Asks for a preview that fits [width] x [height] pixels. */
    fun fit(width: Int, height: Int) {
        if (width > 0 && height > 0) request.update { it?.copy(width = width, height = height) ?: Request(width, height) }
    }

    fun retry() = request.update { it?.copy(attempt = it.attempt + 1, draft = false) }

    /**
     * A slider moves, or a color wheel with its two [values]. All of it up to [endDrag] is one step in the history; meanwhile
     * the other sliders stand still: false, as while all adjustments are replaced.
     */
    fun drag(values: Map<String, Double>): Boolean {
        if (CROP_ANGLE in values) {
            if (!cropReady) return false
            if (hasCrop) return moveCrop(CropEdit.Straighten) { it.straightened(values.getValue(CROP_ANGLE), size(it)) }
        }
        if (replacing.get() > 0 || values.keys.any { it !in state.value.controls }) return false
        val label = editLabel(values.keys)
        val drag = drag ?: Drag(values.keys.toSet(), state.value.controls).also { drag = it }
        if (drag.controls != values.keys) return false
        val moved = engineValues(values, drag.from)
        waiting.incrementAndGet()
        show(moved)
        // an edit that is waiting takes this value along instead of the one it was made for
        if (drag.next.getAndSet(moved) != null) {
            waiting.decrementAndGet()
            return true
        }
        add {
            val newest = drag.next.getAndSet(null) ?: moved
            val failure = attempt { editor ->
                fun begin() = editor.beginDrag(photoId, label).also { drag.number = it }
                val running = drag.number
                if (running == null) begin()
                try {
                    editor.setControls(photoId, newest, running)
                } catch (e: EditorException.InvalidRequest) {
                    // removing another photo ends the drag; without a new one every move would be a step of its own
                    if (running == null) throw e
                    begin()
                    editor.setControls(photoId, newest)
                }
            }
            if (failure != null) drag.failed = true
            preview(draft = true)
        }
        return true
    }

    fun drag(control: String, value: Double) = drag(mapOf(control to value))

    /** Lets go of the slider or wheel for [controls], or of whatever is held. */
    fun endDrag(controls: Set<String>? = null) {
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

    fun set(control: String, value: Double) {
        if (control == CROP_ANGLE && !cropReady) return
        if (control == CROP_ANGLE && hasCrop) changeCrop(CropEdit.Straighten) { it.straightened(value, size(it)) } else change(mapOf(control to value))
    }

    /** Brings [controls] back in one step. False while a slider is held or all adjustments are replaced. */
    fun reset(controls: Set<String>): Boolean {
        if (controls == setOf(CROP_ANGLE)) {
            if (!cropReady) return false
            if (hasCrop) return changeCrop(CropEdit.Straighten) { it.straightened(0.0, size(it)) }
        }
        if (drag != null || replacing.get() > 0) return false
        val defaults = controls.associateWith { state.value.controls[it]?.spec?.default ?: return false }
        change(defaults, editLabel(controls, reset = true))
        return true
    }

    fun reset(control: String) = reset(setOf(control))

    /** Keeps the settings in [groups] for [paste], here or on another photo. */
    fun copy(groups: Set<CopyGroup>) = tell(R.string.copy_done) { editor ->
        editor.copySettings(photoId, groups.map { it.id })
        copied.value = true
    }

    fun paste() = replace(R.string.paste_done, keepsCrop = true) { it.pasteSettings(photoId) }

    fun resetAll() = replace(R.string.reset_all_done) { it.resetAll(photoId) }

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
    private fun replace(@StringRes done: Int?, keepsCrop: Boolean = false, command: (EditorInterface) -> Unit) {
        endDrag()
        replacing.incrementAndGet()
        waiting.incrementAndGet()
        add {
            if (attempt(command) == null && done != null) _state.update { it.copy(done = Done(done)) }
            if (!keepsCrop) forgetCrop()
            settle(reload = true)
            replacing.decrementAndGet()
        }
    }

    fun noticeShown(notice: EditorException) = _state.update { if (it.notice == notice) it.copy(notice = null) else it }

    /** The photo was left with a finger still on a slider. */
    override fun onCleared() {
        endDrag()
        cropping = false
    }

    private fun change(values: Map<String, Double>, label: String = editLabel(values.keys)) {
        val now = state.value.controls
        if (drag != null || replacing.get() > 0 || values.keys.any { it !in now } || values.all { (control, value) -> now[control]?.value == value }) return
        val changed = engineValues(values, now)
        waiting.incrementAndGet()
        show(changed)
        add {
            val failure = attempt {
                // a drag of one move: only a drag can have a label. Not by its number: removing another photo can have ended it,
                // and then this is a step without a name
                it.beginDrag(photoId, label)
                try {
                    it.setControls(photoId, changed)
                } finally {
                    it.endDrag(photoId)
                }
            }
            settle(reload = failure != null)
        }
    }

    private fun add(edit: suspend () -> Unit) = edits.add {
        edit()
        waiting.decrementAndGet()
    }

    private fun show(values: Map<String, Double>) = _state.update {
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
    private suspend fun settle(reload: Boolean, preview: Boolean = true) {
        if (reload) astray = true
        try {
            val photo = editor.call { it.photo(photoId) }
            // with more edits to come the engine's values are old already; the last of them brings the sliders back
            val controls = if (astray && waiting.get() == 1) editor.call { it.controls(photoId) } else null
            _state.update {
                val current = controls?.takeIf { waiting.get() == 1 }
                astray = astray && current == null
                val held = it.controls.filterKeys { id -> drag?.engineControls?.contains(id) == true }
                it.copy(photo = photo, controls = if (current == null) it.controls else (current + held).withBrightness()).withCropAngle()
            }
        } catch (_: EditorException) {
            // it was told already, or the preview will
        }
        // with the frame the photo behind it stays the same
        if (preview || cropMissed || !cropping || state.value.crop?.crop == null) preview(draft = false)
    }

    /** Opens or closes the Crop tool. */
    fun openCrop(open: Boolean) {
        if (open == cropping) return
        endDrag()
        cropping = open
        if (open) _state.update { it.copy(crop = it.crop ?: CropView()) }
        preview(draft = false)
    }

    /**
     * A finger or key changes the crop, always from the one it began with: one step in the history up to [endCrop]. False when
     * it stays as it is, because something else is held or changes it. A [gesture] that has met this is over: it counts from where
     * it began, and would do all of it again to another crop.
     */
    fun moveCrop(edit: CropEdit, gesture: Any? = null, change: (Crop) -> Crop): Boolean {
        val now = state.value.crop?.crop
        val held = cropDrag ?: now?.let { CropDrag(edit, it, gesture) }
        if (held == null || !cropping || drag != null || replacing.get() > 0 || held.edit != edit || (gesture != null && gesture === endedGesture)) {
            if (gesture != null) endedGesture = gesture
            return false
        }
        val next = change(held.from)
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
            add { settle(reload = !cropStep(held.from, now) { it.setCrop(photoId, now, held.edit) }, preview = false) }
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

    fun setRatio(ratio: Ratio?): Boolean {
        if (!cropReady) return false
        if (hasCrop) return changeCrop(CropEdit.Ratio) { it.withRatio(ratio, size(it)) }
        replace(null) { it.setRatio(photoId, ratio) }
        return true
    }

    /** These three are false while the crop is changed by something else. */
    fun resetCrop() = turnCrop({ Crop(turned = it.turned) }) { editor, _ -> editor.resetCrop(photoId) }

    fun rotate() = turnCrop(Crop::rotatedLeft, turnsImage = true) { editor, crop -> editor.rotate(photoId, left = crop?.mirrored != true) }

    fun flip(horizontally: Boolean) = turnCrop({ if (horizontally) it.copy(flipH = !it.flipH) else it.copy(flipV = !it.flipV) }) { editor, _ ->
        editor.flip(photoId, horizontally)
    }

    /** Levels the photo by the lines in it, or tells that it has none. */
    fun autoStraighten() {
        if (!cropReady || replacing.get() > 0) return
        if (!hasCrop) {
            replace(null) { if (!it.autoStraighten(photoId)) _state.update { state -> state.copy(done = Done(R.string.no_lines)) } }
            return
        }
        endDrag()
        // the frame stands still until the angle is there
        replacing.incrementAndGet()
        waiting.incrementAndGet()
        add {
            val crop = state.value.crop?.crop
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
            settle(reload = !right, preview = false)
            replacing.decrementAndGet()
        }
    }

    private val hasCrop get() = cropping && state.value.crop?.crop != null

    /** There is a frame, or it is known that there is none. */
    private val cropReady get() = hasCrop || (cropping && state.value.crop?.unknown == true)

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

    /** Runs a [command] of the engine that is a step of its own; it is told the crop before it, where that is known. */
    private fun turnCrop(change: (Crop) -> Crop, turnsImage: Boolean = false, command: (EditorInterface, Crop?) -> Unit): Boolean {
        if (!cropReady || replacing.get() > 0) return false
        endDrag()
        val view = state.value.crop
        val before = view?.crop
        if (before == null) {
            replace(null) { command(it, null) }
            return true
        }
        val after = change(before)
        waiting.incrementAndGet()
        showCrop(after, view.image?.takeIf { turnsImage }?.turned(if (before.mirrored) 90f else -90f))
        add {
            val right = cropStep(before, after) { command(it, before) }
            // turned, the photo has another size on the screen
            settle(reload = !right, preview = turnsImage)
        }
        return true
    }

    private fun forgetCrop() {
        engineCrop = null
        _state.update { if (it.crop == null) it else it.copy(crop = CropView()) }
    }

    /** Shows the photo behind the frame. False when there is no frame, as the crop is not known. */
    private suspend fun renderCrop(request: Request): Boolean = edits.run {
        val photo = state.value.photo
        if (!cropping || photo == null) return@run false
        val size = PreviewRequest(photoId, request.width.toUInt(), request.height.toUInt(), false)
        val (crop, image) = editor.call { editor ->
            val crop = engineCrop ?: editor.readCrop(photo)
            crop to crop?.let { editor.uncropped(photoId, it) { editor.renderPreview(size).toBitmap() }.mirrored(it.flipH, it.flipV) }
        }
        engineCrop = crop
        cropMissed = false
        _state.update {
            when {
                it.crop == null -> it
                crop == null -> it.copy(crop = CropView(unknown = true))
                // what is on its way may have turned the photo again
                waiting.get() > 0 -> it.also { cropMissed = true }
                else -> it.copy(crop = CropView(it.crop.crop ?: crop, image, straightening = it.crop.straightening), loading = false, opened = true, error = null).withCropAngle()
            }
        }
        crop != null
    }

    private fun preview(draft: Boolean) = request.update { it?.copy(edit = it.edit + 1, draft = draft) }

    private suspend fun render(request: Request) {
        if (!request.draft) _state.update { it.copy(loading = true, error = null) }
        try {
            if (state.value.controls.isEmpty()) load()
            if (cropping && (!request.draft || state.value.crop?.unknown != true) && renderCrop(request)) return
            // half the size is enough for what moves
            val scale = if (request.draft) 2 else 1
            val size = PreviewRequest(photoId, request.width.dividedBy(scale), request.height.dividedBy(scale), request.draft)
            val image = editor.call { it.renderPreview(size).toBitmap() }
            _state.update { it.copy(image = image, opened = true, loading = false, error = null, crop = it.crop.takeIf { cropping }) }
        } catch (_: EditorException.InvalidRequest) {
            // the size is never what is wrong, see fit()
            _state.update { it.copy(loading = false, gone = true) }
        } catch (e: EditorException) {
            _state.update { it.copy(loading = false, error = e) }
        }
    }

    /** See [History.crop]. A photo can also come with a crop from another app: what it looks like must match too. */
    private fun EditorInterface.readCrop(photo: PhotoInfo): Crop? {
        val controls = controls(photoId)
        val crop = history(photoId).crop(controls.keys) ?: return null
        val angle = controls[CROP_ANGLE]?.value ?: return null
        val shown = renderPreview(PreviewRequest(photoId, 256u, 256u, true))
        // after a reset the steps can be gone that turned the photo before it
        return listOf(crop, crop.copy(turned = !crop.turned)).firstOrNull {
            val size = it.size(photo.width.toInt(), photo.height.toInt())
            val aspect = it.rect.width * size.width / (it.rect.height * size.height)
            abs(it.angle - angle) < 0.01 && abs(shown.width.toDouble() - shown.height.toDouble() * aspect) <= 1 + aspect
        }
    }

    private fun Int.dividedBy(scale: Int) = ((this + scale - 1) / scale).toUInt()

    private suspend fun load() {
        // the last edit from before this photo was left can still be on its way
        edits.awaitEarlier()
        val photo = editor.call { it.photo(photoId) }
        _state.update { it.copy(photo = photo, image = it.image ?: thumbnails.cached(photo)) }
        val controls = editor.call { it.controls(photoId) }
        _state.update { it.copy(controls = controls) }
    }
}
