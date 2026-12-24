package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.fakeengine.EditorException
import com.mertcan.colorcanyy.fakeengine.EditorInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The app's only editor. It opens on the first call, and every call runs off the UI thread. */
class EditorHost(private val open: () -> EditorInterface) {
    private val opening = Mutex()

    @Volatile
    private var editor: EditorInterface? = null

    /** Runs [block] in the background. Whatever goes wrong in it arrives as an [EditorException]; after a failed open the next call tries again. */
    suspend fun <T> call(block: (EditorInterface) -> T): T = withContext(Dispatchers.IO) {
        val editor = editor ?: opening.withLock { editor ?: guarded(open).also { editor = it } }
        guarded { block(editor) }
    }

    /** Lets the engine drop its caches; does nothing while no library is open. A failure is not reported: nobody asked for this. */
    suspend fun trimMemory() {
        try {
            withContext(Dispatchers.IO) { guarded { editor?.trimMemory() } }
        } catch (_: EditorException) {
        }
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: EditorException) {
        throw e
    } catch (e: OutOfMemoryError) {
        throw EditorException.OutOfMemory(e.toString())
    } catch (e: Exception) {
        // a panic in Rust arrives as an exception of the bindings, not as an EditorException
        throw EditorException.Internal(e.toString())
    }
}
