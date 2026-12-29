package com.mertcan.colorcanyy.data

import android.net.Uri
import android.webkit.MimeTypeMap
import com.mertcan.colorcanyy.engine.EditorException

enum class FailureReason { Unsupported, Heic, TooLarge, Corrupt, OutOfMemory, StorageFull, SourceUnavailable, Other }

data class ImportFailure(val fileName: String, val reason: FailureReason)

data class ImportSummary(
    val added: Int,
    val alreadyThere: Int,
    val failures: List<ImportFailure>,
    /** The names of those of the [added] ones that came with more spots and masks than the engine takes, and are without any now. */
    val withoutMarks: List<String> = emptyList(),
    /** They were for an album: [added] are new in there, and [alreadyThere] were in it before. */
    val inAlbum: Boolean = false,
)

/** Brings picked photos into the library. */
class PhotoImporter(private val files: PickedFiles, private val editor: EditorHost) {
    /**
     * Throws only when the library cannot be opened. A full disk ends the import, and the photos left count as failed. With an [album]
     * the photos go in there too, also those that are in the library already.
     */
    suspend fun import(uris: List<Uri>, album: ULong? = null, onProgress: (done: Int) -> Unit): ImportSummary {
        editor.call { } // opening removes what an earlier process left in the cache, so it comes before the first copy
        var added = 0
        var alreadyThere = 0
        var full = false
        val failures = mutableListOf<ImportFailure>()
        val withoutMarks = mutableListOf<String>()
        uris.forEachIndexed { index, uri ->
            onProgress(index)
            val mimeType = files.mimeType(uri)
            val name = safeFileName(files.displayName(uri), mimeType)
            val reason = if (full) FailureReason.StorageFull else try {
                val (result, isNew) = files.withCopy(uri, name) { copy ->
                    editor.call {
                        val result = it.importPhoto(copy.path)
                        // at once, and not after the last one: the app can end before that
                        result to if (album == null) !result.alreadyInLibrary else it.addToAlbum(album, listOf(result.photo.id)) > 0
                    }
                }
                if (isNew) added++ else alreadyThere++
                if (result.spotsAndMasksLeftOut) withoutMarks += name
                null
            } catch (_: SourceUnavailable) {
                FailureReason.SourceUnavailable
            } catch (e: EditorException) {
                reason(e, name, mimeType)
            }
            if (reason != null) failures += ImportFailure(name, reason)
            full = reason == FailureReason.StorageFull
        }
        return ImportSummary(added, alreadyThere, failures, withoutMarks, inAlbum = album != null)
    }

    private fun reason(e: EditorException, name: String, mimeType: String?): FailureReason {
        val heic = mimeType in HEIC_TYPES || name.substringAfterLast('.').lowercase() in HEIC_EXTENSIONS
        return if (e is EditorException.Unsupported && heic) FailureReason.Heic else e.reason
    }

    private companion object {
        val HEIC_TYPES = setOf("image/heic", "image/heif", "image/heic-sequence", "image/heif-sequence")
        val HEIC_EXTENSIONS = setOf("heic", "heif")
    }
}

val EditorException.reason: FailureReason
    get() = when (this) {
        is EditorException.Unsupported -> FailureReason.Unsupported
        is EditorException.TooLarge -> FailureReason.TooLarge
        is EditorException.Corrupt -> FailureReason.Corrupt
        is EditorException.OutOfMemory -> FailureReason.OutOfMemory
        is EditorException.StorageFull -> FailureReason.StorageFull
        else -> FailureReason.Other
    }

/**
 * The name the photo keeps in the library: no folders, nothing the file system refuses, and an extension, because the engine
 * tells RAW formats apart by it.
 */
internal fun safeFileName(displayName: String?, mimeType: String?): String {
    val name = withoutFolders(displayName)
    val ending = name.substringAfterLast('.', "")
    val hasExtension = ending.length in 2..4 && ending.any { it.isLetter() } && ending.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
    val extension = when {
        hasExtension -> ending
        mimeType == "image/x-adobe-dng" -> "dng" // older Android versions do not know this one
        else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
    }
    val stem = (if (hasExtension) name.substringBeforeLast('.') else name).asStem(orElse = "photo")
    return if (extension == null) stem else "$stem.$extension"
}
