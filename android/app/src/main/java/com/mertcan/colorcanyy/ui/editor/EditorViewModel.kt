package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.data.Control
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.beginDrag
import com.mertcan.colorcanyy.data.controls
import com.mertcan.colorcanyy.data.endDrag
import com.mertcan.colorcanyy.data.resetControl
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.data.toBitmap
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
)

/** The open photo: its preview and its adjustments. The functions are called on the UI thread. */
class EditorViewModel(
    private val photoId: ULong,
    private val editor: EditorHost,
    private val thumbnails: Thumbnails,
    private val edits: EditQueue,
) : ViewModel() {
    /** [edit] counts the edits, so that each asks for a new preview. */
    private data class Request(val width: Int, val height: Int, val attempt: Int = 0, val edit: Int = 0, val draft: Boolean = false)

    private class Drag(val control: String) {
        /** The newest value the engine does not have yet. Null when no edit is waiting to take it. */
        val next = AtomicReference<Double?>(null)

        // these two are used by the edits only, which run one after the other
        var number: Long? = null
        var failed = false
    }

    private val _state = MutableStateFlow(EditorState())
    val state = _state.asStateFlow()

    /** Holds only the newest request, and one coroutine works on it: requests that come in during a render replace each other. */
    private val request = MutableStateFlow<Request?>(null)

    @Volatile
    private var drag: Drag? = null

    /** This photo's edits that are not done yet, the running one included. Counted before their value shows. */
    private val waiting = AtomicInteger()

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

    /** A slider moves. All of it up to [endDrag] is one step in the history; meanwhile the other sliders stand still: false. */
    fun drag(control: String, value: Double): Boolean {
        val spec = state.value.controls[control]?.spec ?: return false
        val drag = drag ?: Drag(control).also { drag = it }
        if (drag.control != control) return false
        waiting.incrementAndGet()
        show(control, value)
        // an edit that is waiting takes this value along instead of the one it was made for
        if (drag.next.getAndSet(value) != null) {
            waiting.decrementAndGet()
            return true
        }
        add {
            val newest = drag.next.getAndSet(null) ?: value
            val failure = attempt { editor ->
                fun begin() = editor.beginDrag(photoId, spec.label).also { drag.number = it }
                val running = drag.number
                if (running == null) begin()
                try {
                    editor.setControl(photoId, control, newest, running)
                } catch (e: EditorException.InvalidRequest) {
                    // removing another photo ends the drag; without a new one every move would be a step of its own
                    if (running == null) throw e
                    begin()
                    editor.setControl(photoId, control, newest)
                }
            }
            if (failure != null) drag.failed = true
            preview(draft = true)
        }
        return true
    }

    /** Lets go of [control], or of whatever slider is held. */
    fun endDrag(control: String? = null) {
        val drag = drag?.takeIf { control == null || it.control == control } ?: return
        this.drag = null
        waiting.incrementAndGet()
        add {
            val failure = attempt { if (drag.number != null) it.endDrag(photoId) }
            settle(reload = drag.failed || failure != null)
        }
    }

    fun set(control: String, value: Double) = change(control, value) { it.setControl(photoId, control, value) }

    /** False while a slider is held. */
    fun reset(control: String): Boolean {
        val spec = state.value.controls[control]?.spec?.takeIf { drag == null } ?: return false
        change(control, spec.default) { it.resetControl(photoId, control) }
        return true
    }

    fun noticeShown(notice: EditorException) = _state.update { if (it.notice == notice) it.copy(notice = null) else it }

    /** The photo was left with a finger still on a slider. */
    override fun onCleared() = endDrag()

    private fun change(control: String, value: Double, command: (EditorInterface) -> Unit) {
        if (drag != null || state.value.controls[control]?.value.let { it == null || it == value }) return
        waiting.incrementAndGet()
        show(control, value)
        add { settle(reload = attempt(command) != null) }
    }

    private fun add(edit: suspend () -> Unit) = edits.add {
        edit()
        waiting.decrementAndGet()
    }

    private fun show(control: String, value: Double) = _state.update {
        val shown = it.controls[control] ?: return@update it
        it.copy(controls = it.controls + (control to shown.copy(value = value)))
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
        try {
            val photo = editor.call { it.photo(photoId) }
            if (reload) astray = true
            // with more edits to come the engine's values are old already; the last of them brings the sliders back
            val controls = if (astray && waiting.get() == 1) editor.call { it.controls(photoId) } else null
            _state.update {
                val current = controls?.takeIf { waiting.get() == 1 }
                astray = astray && current == null
                val held = drag?.control?.let { id -> it.controls[id]?.let { control -> id to control } }
                it.copy(photo = photo, controls = if (current == null) it.controls else current + listOfNotNull(held))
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
