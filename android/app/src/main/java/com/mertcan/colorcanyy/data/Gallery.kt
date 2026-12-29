package com.mertcan.colorcanyy.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.database.sqlite.SQLiteFullException
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.annotation.RequiresApi
import com.mertcan.colorcanyy.engine.EditorException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** `Pictures/ColorCanyy` in the phone's gallery. [open] opens a new entry for writing. All of it blocks. */
class Gallery(
    private val resolver: ContentResolver,
    private val open: (Uri) -> OutputStream? = resolver::openOutputStream,
) {
    /**
     * Copies [file] into the gallery under [name]; if the name is taken the new one gets a number. Nobody sees the photo before
     * it is complete, and nothing is left when copying fails or [proceed] turns false.
     */
    fun save(file: File, name: String, mimeType: String, proceed: () -> Boolean): Uri = try {
        if (Build.VERSION.SDK_INT >= 29) savePending(file, name, mimeType, proceed) else saveFile(file, name, mimeType, proceed)
    } catch (e: IOException) {
        throw if (e.isDiskFull()) EditorException.StorageFull("no space left") else EditorException.Internal("could not write to the gallery")
    } catch (_: SQLiteFullException) {
        // there is not even room for the photo's entry in the gallery
        throw EditorException.StorageFull("no space left")
    }

    fun delete(uri: Uri) {
        try {
            resolver.delete(uri, null, null)
        } catch (_: RuntimeException) {
            // gone already, or the gallery is not available: there is nothing more to do about it
        }
    }

    /** Deletes what a process that was killed while saving left behind. */
    fun removeUnfinished() {
        // before Android 10 the unfinished file has a fixed name, and the next save replaces it
        if (Build.VERSION.SDK_INT < 29) return
        try {
            unfinished().forEach(::delete)
        } catch (_: RuntimeException) {
            // the gallery is not available; Android drops unfinished entries by itself after a week
        }
    }

    @RequiresApi(29)
    private fun savePending(file: File, name: String, mimeType: String, proceed: () -> Boolean): Uri {
        val values = ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, name)
            put(MediaColumns.MIME_TYPE, mimeType)
            put(MediaColumns.RELATIVE_PATH, FOLDER)
            put(MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(images(), values) ?: throw EditorException.Internal("the gallery refused the photo")
        var saved = false
        try {
            val output = open(uri) ?: throw EditorException.Internal("the gallery cannot be written to")
            output.use { copy(file, it, proceed) }
            if (publish(uri, name) != 1) throw EditorException.Internal("the gallery lost the photo")
            saved = true
            return uri
        } finally {
            if (!saved) delete(uri)
        }
    }

    /** Android numbers a name that is taken, but refuses it after 32 numbers; the time makes it a new one. */
    @RequiresApi(29)
    private fun publish(uri: Uri, name: String): Int {
        val values = ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }
        return try {
            resolver.update(uri, values, null, null)
        } catch (_: IllegalStateException) {
            val time = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).format(LocalDateTime.now())
            values.put(MediaColumns.DISPLAY_NAME, "${name.substringBeforeLast('.')} $time.${name.substringAfterLast('.')}")
            resolver.update(uri, values, null, null)
        }
    }

    @Suppress("DEPRECATION") // the way to do it before Android 10
    private fun saveFile(file: File, name: String, mimeType: String, proceed: () -> Boolean): Uri {
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "ColorCanyy")
        folder.mkdirs()
        val unfinished = File(folder, ".unfinished")
        var saved: File? = null
        try {
            FileOutputStream(unfinished).use { copy(file, it, proceed) }
            val target = freeName(folder, name)
            // left when a file manager deleted the photo; the gallery allows one entry per path. Not after the rename: this deletes the file too
            resolver.delete(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "${MediaColumns.DATA} = ?", arrayOf(target.path))
            if (!unfinished.renameTo(target)) throw EditorException.Internal("could not keep the photo")
            saved = target
            val values = ContentValues().apply {
                put(MediaColumns.DATA, target.path)
                put(MediaColumns.DISPLAY_NAME, target.name)
                put(MediaColumns.MIME_TYPE, mimeType)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw EditorException.Internal("the gallery refused the photo")
            saved = null
            return uri
        } finally {
            unfinished.delete()
            saved?.delete()
        }
    }

    private fun freeName(folder: File, name: String): File {
        val stem = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.')
        return generateSequence(1) { it + 1 }.map { File(folder, "$stem ($it).$extension") }
            .let { numbered -> sequenceOf(File(folder, name)) + numbered }.first { !it.exists() }
    }

    private fun copy(file: File, output: OutputStream, proceed: () -> Boolean) = file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            if (!proceed()) throw EditorException.Cancelled("cancelled")
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
        }
    }

    @RequiresApi(29)
    private fun images(): Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** This app's entries that were never completed. */
    @RequiresApi(29)
    private fun unfinished(): List<Uri> {
        val id = arrayOf(MediaColumns._ID)
        val rows = if (Build.VERSION.SDK_INT >= 30) {
            val query = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_ONLY) }
            resolver.query(images(), id, query, null)
        } else {
            @Suppress("DEPRECATION") // the way to do it on Android 10
            resolver.query(MediaStore.setIncludePending(images()), id, "${MediaColumns.IS_PENDING} = 1", null, null)
        }
        return rows?.use { generateSequence { if (it.moveToNext()) it.getLong(0) else null }.toList() }.orEmpty()
            .map { ContentUris.withAppendedId(images(), it) }
    }

    private companion object {
        val FOLDER = "${Environment.DIRECTORY_PICTURES}/ColorCanyy"
    }
}
