package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Control
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.History
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.beginDrag
import com.mertcan.colorcanyy.data.controls
import com.mertcan.colorcanyy.data.copySettings
import com.mertcan.colorcanyy.data.editLabel
import com.mertcan.colorcanyy.data.endDrag
import com.mertcan.colorcanyy.data.engineControls
import com.mertcan.colorcanyy.data.engineValues
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.pasteSettings
import com.mertcan.colorcanyy.data.resetAll
import com.mertcan.colorcanyy.data.restoreStep
import com.mertcan.colorcanyy.data.setControls
import com.mertcan.colorcanyy.data.setFavorite
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.data.withBrightness
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.engine.PreviewRequest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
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
        val drag = drag?.takeIf { controls == null || it.controls == controls } ?: return
        this.drag = null
        waiting.incrementAndGet()
        add {
            val failure = attempt { if (drag.number != null) it.endDrag(photoId) }
            settle(reload = drag.failed || failure != null)
        }
    }

    fun endDrag(control: String) = endDrag(setOf(control))

    fun set(control: String, value: Double) = change(mapOf(control to value))

    /** Brings [controls] back in one step. False while a slider is held or all adjustments are replaced. */
    fun reset(controls: Set<String>): Boolean {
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

    fun paste() = replace(R.string.paste_done) { it.pasteSettings(photoId) }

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
    private fun replace(@StringRes done: Int?, command: (EditorInterface) -> Unit) {
        endDrag()
        replacing.incrementAndGet()
        waiting.incrementAndGet()
        add {
            if (attempt(command) == null && done != null) _state.update { it.copy(done = Done(done)) }
            settle(reload = true)
            replacing.decrementAndGet()
        }
    }

    fun noticeShown(notice: EditorException) = _state.update { if (it.notice == notice) it.copy(notice = null) else it }

    /** The photo was left with a finger still on a slider. */
    override fun onCleared() = endDrag()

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
    private suspend fun settle(reload: Boolean) {
        if (reload) astray = true
        try {
            val photo = editor.call { it.photo(photoId) }
            // with more edits to come the engine's values are old already; the last of them brings the sliders back
            val controls = if (astray && waiting.get() == 1) editor.call { it.controls(photoId) } else null
            _state.update {
                val current = controls?.takeIf { waiting.get() == 1 }
                astray = astray && current == null
                val held = it.controls.filterKeys { id -> drag?.engineControls?.contains(id) == true }
                it.copy(photo = photo, controls = if (current == null) it.controls else (current + held).withBrightness())
            }
        } catch (_: EditorException) {
            // it was told already, or the preview will
        }
        preview(draft = false)
    }

    private fun preview(draft: Boolean) = request.update { it?.copy(edit = it.edit + 1, draft = draft) }

    private suspend fun render(request: Request) {
        if (!request.draft) _state.update { it.copy(loading = true, error = null) }
        try {
            if (state.value.controls.isEmpty()) load()
            // half the size is enough for what moves
            val scale = if (request.draft) 2 else 1
            val size = PreviewRequest(photoId, request.width.dividedBy(scale), request.height.dividedBy(scale), request.draft)
            val image = editor.call { it.renderPreview(size).toBitmap() }
            _state.update { it.copy(image = image, opened = true, loading = false, error = null) }
        } catch (_: EditorException.InvalidRequest) {
            // the size is never what is wrong, see fit()
            _state.update { it.copy(loading = false, gone = true) }
        } catch (e: EditorException) {
            _state.update { it.copy(loading = false, error = e) }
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
