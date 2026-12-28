package com.mertcan.colorcanyy.ui.editor

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.FAVORITES_GROUP
import com.mertcan.colorcanyy.data.PresetImportSummary
import com.mertcan.colorcanyy.data.PresetImporter
import com.mertcan.colorcanyy.data.PresetPictures
import com.mertcan.colorcanyy.data.USER_GROUP
import com.mertcan.colorcanyy.data.createPreset
import com.mertcan.colorcanyy.data.deletePreset
import com.mertcan.colorcanyy.data.renamePreset
import com.mertcan.colorcanyy.data.setPresetFavorite
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PresetInfo
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PresetsState(
    /** Null until the list has been read. */
    val all: List<PresetInfo>? = null,
    /** Came into the list just now, to be brought into sight once. */
    val added: PresetInfo? = null,
    val importing: Boolean = false,
    val notice: PresetNotice? = null,
)

/** Something to tell once. */
sealed interface PresetNotice {
    class Failed(val error: EditorException) : PresetNotice
    class Done(@StringRes val text: Int) : PresetNotice
    class Imported(val summary: PresetImportSummary) : PresetNotice
}

/** The list of presets, and what each makes of the photo. Applying one is an edit: see [EditorViewModel]. */
class PresetsViewModel(
    val photoId: ULong,
    private val editor: EditorHost,
    private val edits: EditQueue,
    val pictures: PresetPictures,
    private val importer: PresetImporter,
) : ViewModel() {
    private val _state = MutableStateFlow(PresetsState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch { importer.current.collect { if (it != null) follow(it) } }
    }

    fun refresh() {
        viewModelScope.launch { load()?.let(::tell) }
    }

    private suspend fun load(): PresetNotice? = try {
        val all = editor.call { it.presets() }
        _state.update { it.copy(all = all) }
        null
    } catch (e: EditorException) {
        PresetNotice.Failed(e)
    }

    /** Of the photo as it is after the edits made before this call. In the group of favorites it is one of the user's own with a heart. */
    fun create(name: String, group: String, parts: Set<CopyGroup>) = change(R.string.preset_created) { editor ->
        editor.createPreset(photoId, name, group.ifEmpty { USER_GROUP }, parts.map { it.id }).also {
            pictures.forget(it)
            if (group == FAVORITES_GROUP) editor.setPresetFavorite(it, true)
        }
    }

    fun rename(id: String, name: String) = change(R.string.preset_renamed) { it.renamePreset(id, name).let { null } }

    fun delete(id: String) = change(R.string.preset_deleted) { it.deletePreset(id).let { null } }

    fun setFavorite(id: String, favorite: Boolean) =
        change(if (favorite) R.string.favorite_added else R.string.favorite_removed) { it.setPresetFavorite(id, favorite).let { null } }

    /** In turn with the edits, which can be about the same preset. The [command] returns the id of a preset it has made. */
    private fun change(@StringRes done: Int, command: (EditorInterface) -> String?) {
        viewModelScope.launch {
            var added: String? = null
            val notice = try {
                added = edits.run { editor.call(command) }
                PresetNotice.Done(done)
            } catch (e: EditorException) {
                PresetNotice.Failed(e)
            }
            // also after a failure: what could not be saved is in the list
            val failure = load()
            _state.update { state -> state.copy(added = state.all?.firstOrNull { it.id == added } ?: state.added) }
            tell(if (notice is PresetNotice.Done) failure ?: notice else notice)
        }
    }

    /** Goes on when the photo is left; then the next one that is opened tells what came of it. */
    fun import(files: List<Uri>) = importer.start(files)

    private suspend fun follow(import: Deferred<PresetImportSummary>) {
        _state.update { it.copy(importing = true) }
        val notice = try {
            PresetNotice.Imported(import.await())
        } catch (e: EditorException) {
            PresetNotice.Failed(e)
        }
        val added = (notice as? PresetNotice.Imported)?.summary?.added.orEmpty()
        added.forEach { pictures.forget(it.id) } // of a deleted one that had the same id
        val failure = load()
        _state.update { it.copy(importing = false, added = added.firstOrNull() ?: it.added) }
        tell(if (added.isEmpty()) notice else failure ?: notice)
        importer.told(import)
    }

    private fun tell(notice: PresetNotice) = _state.update { it.copy(notice = notice) }

    fun noticeShown(notice: PresetNotice) = _state.update { if (it.notice === notice) it.copy(notice = null) else it }

    fun addedShown() = _state.update { it.copy(added = null) }
}
