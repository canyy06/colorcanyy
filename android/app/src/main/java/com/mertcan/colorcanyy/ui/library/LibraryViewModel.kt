package com.mertcan.colorcanyy.ui.library

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.ImportSummary
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.pasteSettings
import com.mertcan.colorcanyy.data.setFavorite
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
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

    /** Photos left the list, but not the disk: they can come back. */
    class RemovalNotSaved(val count: Int) : Notice

    /** Not a data class: the same words again are a new message. */
    class Done(@StringRes val text: Int) : Notice
}

class LibraryViewModel(
    private val editor: EditorHost,
    private val importer: PhotoImporter,
    private val edits: EditQueue,
    /** Photos have left the library. */
    private val onRemoved: (Collection<ULong>) -> Unit,
    /** The engine has copied settings: from any photo, until the app ends. */
    copied: MutableStateFlow<Boolean> = MutableStateFlow(false),
) : ViewModel() {
    val canPaste = copied.asStateFlow()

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

    /** Takes out what is not [shown] any more: nobody would see that it is removed or changed too. */
    fun keepSelected(shown: Set<ULong>) = _state.update { it.copy(selection = it.selection?.intersect(shown)) }

    /** Adds the photo to the selection or takes it out, starting a selection if there is none. */
    fun toggle(id: ULong) = _state.update {
        val selection = it.selection.orEmpty()
        it.copy(selection = if (id in selection) selection - id else selection + id)
    }

    // the edits run before it: removing a photo ends a drag in the engine, the one that shows a photo without its crop too
    fun removeSelected() = withSelected(null, notSaved = Notice::RemovalNotSaved) { editor, ids ->
        val failure = try {
            editor.deletePhotos(ids)
            null
        } catch (e: EditorException) {
            e
        }
        // when that is not saved, they have left the library all the same
        onRemoved(if (failure == null) ids else ids - editor.photos().map { it.id }.toSet())
        failure?.let { throw it }
    }

    fun setSelectedFavorite(favorite: Boolean) =
        withSelected(if (favorite) R.string.favorite_added else R.string.favorite_removed) { editor, ids -> editor.setFavorite(ids, favorite) }

    fun pasteToSelected() = withSelected(R.string.paste_done) { editor, ids -> editor.pasteSettings(ids) }

    /** Ends the selection, and says [done] or what went wrong: [notSaved] of so many photos when it is not on disk. */
    private fun withSelected(@StringRes done: Int?, notSaved: ((Int) -> Notice)? = null, work: (EditorInterface, List<ULong>) -> Unit) {
        val ids = state.value.selection.orEmpty().toList()
        endSelection()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val notice = try {
                edits.run { editor.call { work(it, ids) } }
                done?.let(Notice::Done)
            } catch (e: EditorException) {
                Notice.Failed(e)
            }
            load()
            _state.update { state ->
                // the engine has another error for the first time that the disk takes nothing, so what it did tells
                val halfDone = (notice as? Notice.Failed)?.error.let { it is EditorException.NotSaved || it is EditorException.Internal } &&
                    state.photos.orEmpty().none { it.id in ids }
                state.copy(notice = if (halfDone && notSaved != null) notSaved(ids.size) else notice ?: state.notice)
            }
        }
    }

    /** Leaves a newer notice alone, which may have taken the place of [notice] already. */
    fun noticeShown(notice: Notice) = _state.update { if (it.notice == notice) it.copy(notice = null) else it }
}
