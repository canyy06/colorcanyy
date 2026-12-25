package com.mertcan.colorcanyy.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.mertcan.colorcanyy.engine.EditorException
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

/** The other app did not give the file it offered. */
class SourceUnavailable : Exception()

/** Files that were picked in another app, which the engine can only read as a copy under [cache]. [read] opens one, [write] its copy. */
class PickedFiles(
    private val resolver: ContentResolver,
    private val cache: File,
    private val read: (Uri) -> InputStream? = resolver::openInputStream,
    private val write: (File) -> OutputStream = ::FileOutputStream,
) {
    /**
     * Hands [use] a copy called [name], in a folder of its own that is deleted whatever the outcome. More than [limit] bytes are
     * [EditorException.TooLarge], and not copied to the end.
     */
    suspend fun <T> withCopy(uri: Uri, name: String, limit: Long = Long.MAX_VALUE, use: suspend (File) -> T): T = withContext(Dispatchers.IO) {
        val folder = File(cache, UUID.randomUUID().toString())
        try {
            val copy = File(folder, name)
            copy(uri, copy, limit)
            use(copy)
        } finally {
            folder.deleteRecursively()
        }
    }

    private suspend fun copy(uri: Uri, to: File, limit: Long) {
        val input = fromSource { read(uri) ?: throw SourceUnavailable() }
        try {
            to.parentFile?.mkdirs()
            write(to).use { output -> copy(input, output, limit) }
        } catch (e: IOException) {
            throw if (e.isDiskFull()) EditorException.StorageFull("no space left") else EditorException.Internal("could not write the copy")
        } finally {
            try {
                fromSource(input::close)
            } catch (_: SourceUnavailable) {
                // nothing more is needed from the other app, and what went wrong before counts
            }
        }
    }

    private suspend fun copy(input: InputStream, output: OutputStream, limit: Long) {
        val buffer = ByteArray(1 shl 16)
        var copied = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = fromSource { input.read(buffer) }
            if (count < 0) return
            copied += count
            if (copied > limit) throw EditorException.TooLarge("more than $limit bytes")
            output.write(buffer, 0, count)
        }
    }

    /** The other app's side of the copy: a cloud file that will not load, access that ended, or a fault in that app. */
    private inline fun <T> fromSource(block: () -> T): T = try {
        block()
    } catch (_: IOException) {
        throw SourceUnavailable()
    } catch (_: RuntimeException) {
        throw SourceUnavailable()
    }

    suspend fun displayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: RuntimeException) {
            null
        } ?: uri.lastPathSegment
    }

    suspend fun mimeType(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            resolver.getType(uri)
        } catch (_: RuntimeException) {
            null
        }
    }
}

/** No folders, and nothing the file system refuses. */
internal fun withoutFolders(displayName: String?) = displayName.orEmpty().substringAfterLast('/').substringAfterLast('\\')
    .filterNot { it.isISOControl() }
    .replace(Regex("""\.{2,}"""), ".")
    .trim(' ', '.')

/** Short enough for a file name, which holds 255 bytes: a character takes up to three, and an export adds to the name. */
internal fun String.asStem(orElse: String) = take(60).trimEnd { it.isHighSurrogate() || it == ' ' || it == '.' }.ifEmpty { orElse }
