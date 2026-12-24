package com.mertcan.colorcanyy.data

import android.graphics.Bitmap
import android.util.LruCache
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.engine.PixelImage
import java.nio.ByteBuffer
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The library's small pictures: at most [maxBytes] of them in memory, and three being made at a time. */
class Thumbnails(private val editor: EditorHost, private val edits: EditQueue, maxBytes: Int = 48 shl 20) {
    private data class Key(val id: ULong, val revision: ULong)

    private val cache = object : LruCache<Key, Bitmap>(maxBytes) {
        override fun sizeOf(key: Key, value: Bitmap) = value.allocationByteCount
    }
    private val slots = Semaphore(3)

    fun cached(photo: PhotoInfo): Bitmap? = cache.get(Key(photo.id, photo.revision))

    /** Cancelling a request that still waits for its turn takes it out of the queue. */
    suspend fun load(photo: PhotoInfo): Bitmap = cached(photo) ?: slots.withPermit {
        // an edit on its way is not in the picture yet, and the Crop tool can have taken the crop away for a moment
        edits.awaitEarlier()
        cached(photo) ?: editor.call { editor ->
            // stored inside the call: a picture finished after its request was cancelled is still worth keeping
            editor.thumbnail(photo.id, LONG_EDGE).toBitmap().also {
                // unless the photo was edited since the caller read it: the engine draws what it has now
                if (editor.photo(photo.id).revision == photo.revision) cache.put(Key(photo.id, photo.revision), it)
            }
        }
    }

    fun clear() = cache.evictAll()

    private companion object {
        /** Fills a grid cell of about 360 px with a 3:2 photo. */
        const val LONG_EDGE = 512u
    }
}

fun PixelImage.toBitmap(): Bitmap =
    Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888).also { it.copyPixelsFromBuffer(ByteBuffer.wrap(rgba)) }
