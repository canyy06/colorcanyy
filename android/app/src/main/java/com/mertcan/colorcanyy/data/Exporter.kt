package com.mertcan.colorcanyy.data

import android.net.Uri
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportStage
import com.mertcan.colorcanyy.engine.ExportedFile
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExportTarget { Gallery, Share }

enum class ExportStep { Rendering, Saving, PreparingToShare }

sealed interface ExportResult {
    data class Saved(val uri: Uri, val mimeType: String) : ExportResult
    data class ReadyToShare(val uri: Uri, val mimeType: String) : ExportResult
    data class Failed(val reason: Reason) : ExportResult

    /** [TooLarge] is for the file: a kind of file can hold only so many pixels, as WebP. */
    enum class Reason { OutOfMemory, TooLarge, StorageFull, Other }
}

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val photoId: ULong, val step: ExportStep) : ExportState

    /** The engine cannot stop a render it has begun: the next export waits for it. */
    data object Cancelling : ExportState

    /** Stays until it was shown, see [Exporter.resultShown]. */
    data class Done(val photoId: ULong, val result: ExportResult) : ExportState

    /** The engine is at it, or can still be. */
    val isBusy get() = this is Running || this is Cancelling
}

/**
 * Exports one photo at a time, for the whole app: turning the phone or closing the sheet does not touch a running export.
 *
 * The engine writes into [work], which is emptied after every export. What is shared moves to [shared], the only folder other
 * apps can be let into; it is emptied before the next share, and when its photo is removed. [uriFor] names a file in it for the
 * other app.
 */
class Exporter(
    private val scope: CoroutineScope,
    private val editor: EditorHost,
    private val edits: EditQueue,
    private val gallery: Gallery,
    private val work: File,
    private val shared: File,
    private val uriFor: (File) -> Uri,
) {
    /** Whose photo is in [shared], which also is the lock for both. */
    private var sharedPhoto: ULong? = null

    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state = _state.asStateFlow()

    /** Exports the photo with every edit made before this call. False when another export is not finished yet. */
    fun start(photoId: ULong, settings: ExportSettings, target: ExportTarget): Boolean {
        val before = _state.getAndUpdate { if (it.isBusy) it else ExportState.Running(photoId, ExportStep.Rendering) }
        if (before.isBusy) return false
        scope.launch(Dispatchers.IO) {
            val result = try {
                // the engine takes the photo's settings before the first step: an edit in between would be in the file, or half of one
                edits.runBefore { goOn ->
                    if (!proceed()) throw EditorException.Cancelled("cancelled")
                    export(photoId, settings, target, onSettingsTaken = goOn)
                }
            } catch (_: EditorException.Cancelled) {
                null
            } catch (_: EditorException.OutOfMemory) {
                ExportResult.Failed(ExportResult.Reason.OutOfMemory)
            } catch (_: EditorException.TooLarge) {
                ExportResult.Failed(ExportResult.Reason.TooLarge)
            } catch (_: EditorException.StorageFull) {
                ExportResult.Failed(ExportResult.Reason.StorageFull)
            } catch (_: Exception) {
                ExportResult.Failed(ExportResult.Reason.Other)
            } finally {
                work.deleteRecursively()
            }
            val finished = result != null &&
                _state.getAndUpdate { if (it is ExportState.Running) ExportState.Done(photoId, result) else it } is ExportState.Running
            if (!finished) {
                // the cancel can come after the last check, when everything is done already
                if (result is ExportResult.Saved) gallery.delete(result.uri)
                if (result is ExportResult.ReadyToShare) synchronized(shared) { emptyShared() }
                _state.value = ExportState.Idle
            }
        }
        return true
    }

    /** Ends the export of [photoId] at the next step. Nothing of it is kept. */
    fun cancel(photoId: ULong) = _state.update { if (it is ExportState.Running && it.photoId == photoId) ExportState.Cancelling else it }

    fun resultShown(result: ExportResult) = _state.update { if (it is ExportState.Done && it.result == result) ExportState.Idle else it }

    /** Photos have left the library: what was shared of them goes too. That of another photo stays, and its export goes on. */
    fun photosRemoved(ids: Collection<ULong>) {
        ids.forEach(::cancel) // or it would come back when the export ends
        synchronized(shared) { if (sharedPhoto in ids) emptyShared() }
    }

    /** The longest edge the memory lets the photo have, with every edit made before this call; null when full size fits. */
    suspend fun maxLongEdge(photoId: ULong): Int? = edits.run { editor.call { it.maxExportLongEdge(photoId) }?.toInt() }

    private suspend fun export(photoId: ULong, settings: ExportSettings, target: ExportTarget, onSettingsTaken: () -> Unit): ExportResult {
        // opens the library first, because opening empties the folders below
        editor.call { }
        work.deleteRecursively()
        work.mkdirs()
        val listener = object : ExportListener {
            override fun onStage(stage: ExportStage): Boolean {
                onSettingsTaken()
                return enter(if (stage == ExportStage.RENDERING) ExportStep.Rendering else ExportStep.Saving)
            }
        }
        val file = editor.call { it.exportPhoto(photoId, settings, work.path, listener) }
        return when (target) {
            ExportTarget.Gallery -> ExportResult.Saved(gallery.save(File(file.path), file.fileName, file.mimeType, ::proceed), file.mimeType)
            ExportTarget.Share -> ExportResult.ReadyToShare(share(photoId, file), file.mimeType)
        }
    }

    private fun share(photoId: ULong, file: ExportedFile): Uri {
        if (!enter(ExportStep.PreparingToShare)) throw EditorException.Cancelled("cancelled")
        val target = File(shared, file.fileName)
        synchronized(shared) {
            emptyShared()
            shared.mkdirs()
            if (!File(file.path).renameTo(target)) throw EditorException.Internal("could not move the file")
            sharedPhoto = photoId
        }
        return uriFor(target)
    }

    private fun emptyShared() {
        shared.deleteRecursively()
        sharedPhoto = null
    }

    private fun proceed() = _state.value is ExportState.Running

    /** False when the export was cancelled. */
    private fun enter(step: ExportStep): Boolean {
        _state.update { if (it is ExportState.Running) it.copy(step = step) else it }
        return proceed()
    }

}
