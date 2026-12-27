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
import com.mertcan.colorcanyy.data.addToAlbum
import com.mertcan.colorcanyy.data.createAlbum
import com.mertcan.colorcanyy.data.deleteAlbum
import com.mertcan.colorcanyy.data.pasteSettings
import com.mertcan.colorcanyy.data.removeFromAlbum
import com.mertcan.colorcanyy.data.renameAlbum
import com.mertcan.colorcanyy.data.setFavorite
import com.mertcan.colorcanyy.engine.AlbumInfo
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
    val albums: List<AlbumInfo> = emptyList(),
    /** One that was just made, until it is opened. */
    val created: ULong? = null,
    /** The album whose photos these were is not there any more. */
    val gone: Boolean = false,
    /** Why the library could not be read. */
    val error: EditorException? = null,
    /** The part of the running import that is done, 0 to 1. */
    val importing: Float? = null,
    /** It is for the library alone, and not for an album. */
    val importsHere: Boolean = false,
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

    /** Photos were put into the album [name]; none were [added] when it had them all. */
    class InAlbum(val name: String, val added: Int) : Notice

    /** They can be put back. */
    class LeftAlbum(val photos: List<ULong>) : Notice
}

/** The photos of the library, or with an [album] only those in there. */
class LibraryViewModel(
    private val editor: EditorHost,
    private val importer: PhotoImporter,
    private val edits: EditQueue,
    /** Photos have left the library. */
    private val onRemoved: (Collection<ULong>) -> Unit,
    /** The engine has copied settings: from any photo, until the app ends. */
    copied: MutableStateFlow<Boolean> = MutableStateFlow(false),
    val album: ULong? = null,
) : ViewModel() {
    val canPaste = copied.asStateFlow()

    private val _state = MutableStateFlow(LibraryState())
    val state = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch { load() }
    }

    /** A [notice] comes with what was read: the screen of an album that is gone closes, but not over a message. */
    private suspend fun load(notice: Notice? = null) {
        // trying again shows as loading, or a second failure would look as if nothing happened
        _state.update { if (it.photos == null) it.copy(error = null) else it }
        try {
            // the photo that was just left can still have an edit on its way
            edits.awaitEarlier()
            editor.call { engine ->
                val albums = engine.albums()
                if (album != null && albums.none { it.id == album }) {
                    _state.update { it.copy(albums = albums, gone = true, selection = null, notice = notice ?: it.notice) }
                } else {
                    val photos = if (album == null) engine.photos() else engine.albumPhotos(album)
                    _state.update { it.copy(photos = photos, albums = albums, error = null, notice = notice ?: it.notice) }
                }
            }
        } catch (e: EditorException) {
            _state.update { it.copy(error = e, notice = notice ?: it.notice) }
        }
    }

    /** The library does it also [into] an album, whose screen can be left before the last photo. */
    fun import(uris: List<Uri>, into: LibraryViewModel? = null) {
        if (uris.isEmpty() || state.value.importing != null) return
        _state.update { it.copy(importing = 0f, importsHere = into == null) }
        viewModelScope.launch {
            val notice = try {
                Notice.Imported(importer.import(uris, into?.album) { done -> _state.update { it.copy(importing = done.toFloat() / uris.size) } })
            } catch (e: EditorException) {
                Notice.Failed(e)
            }
            load()
            into?.load()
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
    fun removeSelected() = withSelected(notSaved = Notice::RemovalNotSaved) { editor, ids ->
        val failure = try {
            editor.deletePhotos(ids)
            null
        } catch (e: EditorException) {
            e
        }
        // when that is not saved, they have left the library all the same
        onRemoved(if (failure == null) ids else ids - editor.photos().map { it.id }.toSet())
        failure?.let { throw it }
        null
    }

    fun setSelectedFavorite(favorite: Boolean) =
        withSelected { editor, ids ->
            editor.setFavorite(ids, favorite)
            Notice.Done(if (favorite) R.string.favorite_added else R.string.favorite_removed)
        }

    fun pasteToSelected() = withSelected { editor, ids ->
        editor.pasteSettings(ids)
        Notice.Done(R.string.paste_done)
    }

    fun addSelectedTo(album: AlbumInfo) = withSelected { editor, ids -> Notice.InAlbum(album.name, editor.addToAlbum(album.id, ids)) }

    /** The [name] is one that [com.mertcan.colorcanyy.data.typedName] gives, here and below. */
    fun addSelectedToNew(name: String) = withSelected { editor, ids -> Notice.InAlbum(name, editor.addToAlbum(editor.createAlbum(name), ids)) }

    fun removeSelectedFromAlbum() = withSelected { editor, ids ->
        editor.removeFromAlbum(checkNotNull(album), ids)
        Notice.LeftAlbum(ids)
    }

    fun putBack(left: Notice.LeftAlbum) = change { editor ->
        val name = editor.albums().firstOrNull { it.id == album }?.name.orEmpty()
        Notice.InAlbum(name, editor.addToAlbum(checkNotNull(album), left.photos))
    }

    fun createAlbum(name: String) = change { editor ->
        val id = editor.createAlbum(name)
        _state.update { it.copy(created = id) }
        null
    }

    fun createdOpened() = _state.update { it.copy(created = null) }

    fun renameAlbum(name: String) = change { editor ->
        editor.renameAlbum(checkNotNull(album), name)
        null
    }

    fun deleteAlbum() = change { editor ->
        editor.deleteAlbum(checkNotNull(album))
        null
    }

    /** What [work] has to tell is shown, or what went wrong. */
    private fun change(work: (EditorInterface) -> Notice?) {
        viewModelScope.launch {
            val notice = try {
                edits.run { editor.call(work) }
            } catch (e: EditorException) {
                Notice.Failed(e)
            }
            load(notice)
        }
    }

    /** Ends the selection, and shows what [work] has to tell or what went wrong: [notSaved] of so many photos when it is not on disk. */
    private fun withSelected(notSaved: ((Int) -> Notice)? = null, work: (EditorInterface, List<ULong>) -> Notice?) {
        val ids = state.value.selection.orEmpty().toList()
        endSelection()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val notice = try {
                edits.run { editor.call { work(it, ids) } }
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
