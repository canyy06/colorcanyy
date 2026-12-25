package com.mertcan.colorcanyy.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.ImportSummary
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PhotoInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryState(
    /** Null until the library has been read. */
    val photos: List<PhotoInfo>? = null,
    /** Why the library could not be read. */
    val error: EditorException? = null,
    /** The part of the running import that is done, 0 to 1. */
    val importing: Float? = null,
    /** The chosen photos while selecting, otherwise null. */
    val selection: Set<ULong>? = null,
    val notice: Notice? = null,
)

/** Something to tell once. */
sealed interface Notice {
    data class Imported(val summary: ImportSummary) : Notice
    data class Failed(val error: EditorException) : Notice
}

class LibraryViewModel(private val editor: EditorHost, private val importer: PhotoImporter, private val edits: EditQueue) : ViewModel() {
    private val _state = MutableStateFlow(LibraryState())
    val state = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        // trying again shows as loading, or a second failure would look as if nothing happened
        _state.update { if (it.photos == null) it.copy(error = null) else it }
        try {
            // the photo that was just left can still have an edit on its way
            edits.awaitEarlier()
            val photos = editor.call { it.photos() }
            _state.update { it.copy(photos = photos, error = null) }
        } catch (e: EditorException) {
            _state.update { it.copy(error = e) }
        }
    }

    fun import(uris: List<Uri>) {
        if (uris.isEmpty() || state.value.importing != null) return
        _state.update { it.copy(importing = 0f) }
        viewModelScope.launch {
            val notice = try {
                Notice.Imported(importer.import(uris) { done -> _state.update { it.copy(importing = done.toFloat() / uris.size) } })
            } catch (e: EditorException) {
                Notice.Failed(e)
            }
            load()
            _state.update { it.copy(importing = null, notice = notice) }
        }
    }

    fun select() = _state.update { it.copy(selection = emptySet()) }

    fun endSelection() = _state.update { it.copy(selection = null) }

    /** Adds the photo to the selection or takes it out, starting a selection if there is none. */
    fun toggle(id: ULong) = _state.update {
        val selection = it.selection.orEmpty()
        it.copy(selection = if (id in selection) selection - id else selection + id)
    }

    fun removeSelected() {
        val ids = state.value.selection.orEmpty().toList()
        endSelection()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val failed = try {
                // it ends a drag in the engine, the one that shows a photo without its crop too
                edits.run { editor.call { it.deletePhotos(ids) } }
                null
            } catch (e: EditorException) {
                Notice.Failed(e)
            }
            load()
            if (failed != null) _state.update { it.copy(notice = failed) }
        }
    }

    /** Leaves a newer notice alone, which may have taken the place of [notice] already. */
    fun noticeShown(notice: Notice) = _state.update { if (it.notice == notice) it.copy(notice = null) else it }
}
