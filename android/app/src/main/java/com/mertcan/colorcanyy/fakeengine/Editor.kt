package com.mertcan.colorcanyy.fakeengine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.media.ExifInterface
import android.system.ErrnoException
import android.system.OsConstants
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * Stands in for the engine until the bridge is ready. It keeps real copies of the photos and decodes them with Android's own
 * decoder, so most RAW formats are refused here. It cannot edit or export.
 *
 * Each photo is one folder, `<id>_<sha256>`, that holds the file under its own name.
 */
class Editor private constructor(private val library: File) : EditorInterface, AutoCloseable {
    private class Entry(val info: PhotoInfo, val hash: String, val file: File, val orientation: Int)

    private val entries = sortedMapOf<ULong, Entry>()

    init {
        library.listFiles().orEmpty().forEach { folder ->
            val id = folder.name.substringBefore('_').toULongOrNull()
            val file = folder.listFiles()?.singleOrNull()
            if (id == null || file == null) {
                folder.deleteRecursively() // a copy that never finished
            } else {
                entries[id] = read(id, folder.name.substringAfter('_'), file)
            }
        }
    }

    override fun importPhoto(path: String): ImportResult {
        val source = File(path)
        read(0u, "", source) // refuses what cannot be opened before anything is copied
        val hash = sha256(source)
        synchronized(entries) {
            entries.values.find { it.hash == hash }?.let { return ImportResult(it.info, alreadyInLibrary = true) }
            // never the id of a deleted photo: thumbnails are cached by id
            val id = max(System.currentTimeMillis(), (entries.keys.lastOrNull() ?: 0u).toLong() + 1).toULong()
            val unfinished = File(library, "unfinished")
            val folder = File(library, "${id}_$hash")
            try {
                source.copyTo(File(unfinished, source.name), overwrite = true)
                if (!unfinished.renameTo(folder)) throw EditorException.Internal("could not keep the copy")
            } catch (e: IOException) {
                unfinished.deleteRecursively()
                val full = (e.cause as? ErrnoException)?.errno == OsConstants.ENOSPC
                throw if (full) EditorException.StorageFull("no space left") else EditorException.Internal("could not copy the file")
            }
            return ImportResult(read(id, hash, File(folder, source.name)).also { entries[id] = it }.info, alreadyInLibrary = false)
        }
    }

    override fun photos(): List<PhotoInfo> = synchronized(entries) { entries.values.map { it.info }.reversed() }

    override fun photo(photoId: ULong): PhotoInfo = entry(photoId).info

    override fun deletePhotos(photoIds: List<ULong>) = synchronized(entries) {
        photoIds.forEach { id -> entries.remove(id)?.file?.parentFile?.deleteRecursively() }
    }

    override fun renderPreview(request: PreviewRequest): PixelImage =
        decode(entry(request.photoId), request.maxWidth.toInt(), request.maxHeight.toInt())

    override fun thumbnail(photoId: ULong, longEdge: UInt): PixelImage = decode(entry(photoId), longEdge.toInt(), longEdge.toInt())

    override fun trimMemory() = Unit

    override fun maxExportLongEdge(photoId: ULong): UInt? = null

    override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile =
        throw EditorException.Internal("the fake engine cannot export")

    override fun execute(photoId: ULong?, command: String, paramsJson: String): String =
        throw EditorException.InvalidRequest("the fake engine runs no commands")

    override fun close() = Unit

    private fun entry(id: ULong): Entry =
        synchronized(entries) { entries[id] } ?: throw EditorException.InvalidRequest("no photo $id")

    private fun read(id: ULong, hash: String, file: File): Entry {
        val extension = file.extension.lowercase()
        if (extension !in RAW && extension !in IMAGES) throw EditorException.Unsupported("not a supported file type")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outMimeType in HEIF) throw EditorException.Unsupported("HEIF is not supported")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw if (extension in RAW) EditorException.Unsupported("the fake engine cannot read this RAW") else EditorException.Corrupt("not readable")
        }
        val orientation = try {
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val sideways = orientation in SIDEWAYS
        val info = PhotoInfo(
            id = id,
            fileName = file.name,
            width = (if (sideways) bounds.outHeight else bounds.outWidth).toUInt(),
            height = (if (sideways) bounds.outWidth else bounds.outHeight).toUInt(),
            isRaw = extension in RAW,
            favorite = false,
            edited = false,
            revision = 0u,
        )
        return Entry(info, hash, file, orientation)
    }

    private fun decode(entry: Entry, maxWidth: Int, maxHeight: Int): PixelImage {
        val width = entry.info.width.toInt()
        val height = entry.info.height.toInt()
        val scale = min(1f, min(maxWidth.toFloat() / width, maxHeight.toFloat() / height))
        val options = BitmapFactory.Options().apply {
            // the decoder shrinks by powers of two; the rest is done below
            inSampleSize = Integer.highestOneBit(max(1, (1 / scale).toInt()))
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val decoded = BitmapFactory.decodeFile(entry.file.path, options) ?: throw EditorException.Corrupt("not readable")
        val rest = min(1f, scale * max(width, height) / max(decoded.width, decoded.height))
        val matrix = Matrix().apply {
            when (entry.orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
            postScale(rest, rest)
        }
        val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        val image = if (upright.config == Bitmap.Config.ARGB_8888) upright else upright.copy(Bitmap.Config.ARGB_8888, false)
        val rgba = ByteArray(image.width * image.height * 4)
        image.copyPixelsToBuffer(ByteBuffer.wrap(rgba))
        return PixelImage(image.width.toUInt(), image.height.toUInt(), rgba)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val IMAGES = setOf("jpg", "jpeg", "png", "webp")
        private val RAW = setOf("dng", "arw", "cr2", "cr3", "nef", "orf", "pef", "raf", "rw2", "srw")
        private val HEIF = setOf("image/heic", "image/heif", "image/avif")
        private val SIDEWAYS = setOf(
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSVERSE,
            ExifInterface.ORIENTATION_ROTATE_270,
        )

        @Suppress("UNUSED_PARAMETER")
        fun open(filesDir: String, deviceRamBytes: ULong): Editor {
            val library = File(filesDir, "fake-library")
            if (!library.isDirectory && !library.mkdirs()) throw EditorException.Internal("could not create the library")
            return Editor(library)
        }
    }
}
