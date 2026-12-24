package com.mertcan.colorcanyy.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.webkit.MimeTypeMap
import com.mertcan.colorcanyy.fakeengine.EditorException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class FailureReason { Unsupported, Heic, TooLarge, Corrupt, OutOfMemory, StorageFull, SourceUnavailable, Other }

data class ImportFailure(val fileName: String, val reason: FailureReason)

data class ImportSummary(val added: Int, val alreadyThere: Int, val failures: List<ImportFailure>)

/**
 * Brings picked photos into the library: each is copied into its own folder under [cache], handed to the engine and the copy
 * deleted, whatever the outcome. [write] opens the copy for writing.
 */
class PhotoImporter(
    private val resolver: ContentResolver,
    private val cache: File,
    private val editor: EditorHost,
    private val write: (File) -> OutputStream = ::FileOutputStream,
) {
    private class SourceUnavailable : Exception()

    /** Throws only when the library cannot be opened. A full disk ends the import, and the photos left count as failed. */
    suspend fun import(uris: List<Uri>, onProgress: (done: Int) -> Unit): ImportSummary {
        editor.call { } // opening removes what an earlier process left in the cache, so it comes before the first copy
        var added = 0
        var alreadyThere = 0
        var full = false
        val failures = mutableListOf<ImportFailure>()
        uris.forEachIndexed { index, uri ->
            onProgress(index)
            val mimeType = mimeType(uri)
            val name = safeFileName(displayName(uri), mimeType)
            val reason = if (full) FailureReason.StorageFull else try {
                if (importOne(uri, name)) alreadyThere++ else added++
                null
            } catch (_: SourceUnavailable) {
                FailureReason.SourceUnavailable
            } catch (e: EditorException) {
                reason(e, name, mimeType)
            }
            if (reason != null) failures += ImportFailure(name, reason)
            full = reason == FailureReason.StorageFull
        }
        return ImportSummary(added, alreadyThere, failures)
    }

    /** True when the photo was in the library already. */
    private suspend fun importOne(uri: Uri, name: String): Boolean = withContext(Dispatchers.IO) {
        val folder = File(cache, UUID.randomUUID().toString())
        try {
            val copy = File(folder, name)
            copy(uri, copy)
            editor.call { it.importPhoto(copy.path) }.alreadyInLibrary
        } finally {
            folder.deleteRecursively()
        }
    }

    private suspend fun copy(uri: Uri, to: File) {
        fromSource { resolver.openInputStream(uri) ?: throw SourceUnavailable() }.use { input ->
            try {
                to.parentFile?.mkdirs()
                write(to).use { output -> copy(input, output) }
            } catch (e: IOException) {
                val errno = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<ErrnoException>().firstOrNull()?.errno
                val full = errno == OsConstants.ENOSPC || errno == OsConstants.EDQUOT
                throw if (full) EditorException.StorageFull("no space left") else EditorException.Internal("could not write the copy")
            }
        }
    }

    private suspend fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(1 shl 16)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = fromSource { input.read(buffer) }
            if (count < 0) return
            output.write(buffer, 0, count)
        }
    }

    /** The other app's side of the copy: a cloud photo that will not load, access that ended, or a fault in that app. */
    private inline fun <T> fromSource(block: () -> T): T = try {
        block()
    } catch (_: IOException) {
        throw SourceUnavailable()
    } catch (_: RuntimeException) {
        throw SourceUnavailable()
    }

    private suspend fun displayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: RuntimeException) {
            null
        } ?: uri.lastPathSegment
    }

    private suspend fun mimeType(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            resolver.getType(uri)
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun reason(e: EditorException, name: String, mimeType: String?): FailureReason = when (e) {
        is EditorException.Unsupported ->
            if (mimeType in HEIC_TYPES || name.substringAfterLast('.').lowercase() in HEIC_EXTENSIONS) FailureReason.Heic else FailureReason.Unsupported
        is EditorException.TooLarge -> FailureReason.TooLarge
        is EditorException.Corrupt -> FailureReason.Corrupt
        is EditorException.OutOfMemory -> FailureReason.OutOfMemory
        is EditorException.StorageFull -> FailureReason.StorageFull
        else -> FailureReason.Other
    }

    private companion object {
        val HEIC_TYPES = setOf("image/heic", "image/heif", "image/heic-sequence", "image/heif-sequence")
        val HEIC_EXTENSIONS = setOf("heic", "heif")
    }
}

/**
 * The name the photo keeps in the library: no folders, nothing the file system refuses, and an extension, because the engine
 * tells RAW formats apart by it.
 */
internal fun safeFileName(displayName: String?, mimeType: String?): String {
    val name = displayName.orEmpty().substringAfterLast('/').substringAfterLast('\\')
        .filterNot { it.isISOControl() }
        .replace(Regex("""\.{2,}"""), ".")
        .trim(' ', '.')
    val ending = name.substringAfterLast('.', "")
    val hasExtension = ending.length in 2..4 && ending.any { it.isLetter() } && ending.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
    val extension = when {
        hasExtension -> ending
        mimeType == "image/x-adobe-dng" -> "dng" // older Android versions do not know this one
        else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
    }
    // a file name holds 255 bytes, a character takes up to three, and an export adds to the name
    val stem = (if (hasExtension) name.substringBeforeLast('.') else name).take(60).trimEnd { it.isHighSurrogate() || it == ' ' || it == '.' }.ifEmpty { "photo" }
    return if (extension == null) stem else "$stem.$extension"
}
