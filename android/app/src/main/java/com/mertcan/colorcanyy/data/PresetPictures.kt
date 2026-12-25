package com.mertcan.colorcanyy.data

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** What each preset makes of a photo, small: at most [maxBytes] of these pictures in memory, and three being made at a time. */
class PresetPictures(private val editor: EditorHost, private val edits: EditQueue, maxBytes: Int = 8 shl 20) {
    private data class Key(val photoId: ULong, val presetId: String)
    private class Picture(val bitmap: Bitmap, val version: Any)

    private val cache = object : LruCache<Key, Picture>(maxBytes) {
        override fun sizeOf(key: Key, value: Picture) = value.bitmap.allocationByteCount
    }

    /** One preset can take seconds, and a started one cannot be stopped: the others go on beside it. */
    private val slots = Semaphore(3)

    /** Also one from before the photo was last edited: it is shown until there is a new one. */
    fun cached(photoId: ULong, presetId: String): Bitmap? = cache.get(Key(photoId, presetId))?.bitmap

    /**
     * The picture for this [version] of the photo, which is another object after every edit: the photo's revision does not tell
     * whether the settings under the applied preset are the same. The engine keeps those that are.
     */
    suspend fun load(photoId: ULong, presetId: String, version: Any): Bitmap {
        val key = Key(photoId, presetId)
        cache.get(key)?.let { if (it.version === version) return it.bitmap }
        return slots.withPermit {
            // see Thumbnails: the crop can be away for a moment
            edits.awaitEarlier()
            // not kept when nobody waits for it any more: the preset can have been deleted
            editor.call { it.presetThumbnail(photoId, presetId, LONG_EDGE).toBitmap() }.also { cache.put(key, Picture(it, version)) }
        }
    }

    /** Another preset can get this id later. */
    fun forget(presetId: String) = cache.snapshot().keys.filter { it.presetId == presetId }.forEach(cache::remove)

    fun clear() = cache.evictAll()

    private companion object {
        const val LONG_EDGE = 192u
    }
}
