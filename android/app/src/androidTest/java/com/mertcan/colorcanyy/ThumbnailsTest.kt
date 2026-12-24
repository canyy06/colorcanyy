package com.mertcan.colorcanyy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.engine.PixelImage
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThumbnailsTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "thumbnails-test").apply { mkdirs() }
    private val started = ConcurrentLinkedQueue<ULong>()
    private val finish = CountDownLatch(1)

    /** Every picture is 10 x 10 pixels, 400 bytes, and waits for [finish]. */
    private val host = EditorHost {
        object : EditorInterface by Editor.open(dir.path, (4L shl 30).toULong()) {
            override fun photo(photoId: ULong) = photo(photoId.toInt())

            override fun thumbnail(photoId: ULong, longEdge: UInt): PixelImage {
                started += photoId
                finish.await()
                return PixelImage(10u, 10u, ByteArray(400))
            }
        }
    }

    private fun photo(id: Int, revision: Int = 0) = PhotoInfo(id.toULong(), "$id.jpg", 10u, 10u, false, false, false, revision.toULong())

    @After
    fun removeFolder() {
        finish.countDown()
        dir.deleteRecursively()
    }

    /** Scrolling past many photos: three are being made, and those that left the screen before their turn never are. */
    @Test
    fun requestsThatLeaveTheScreenAreNotMade() = runBlocking {
        val thumbnails = Thumbnails(host, EditQueue(CoroutineScope(SupervisorJob())))
        val jobs = List(20) { id -> launch(Dispatchers.Default) { thumbnails.load(photo(id)) } }
        withTimeout(5000) { while (started.size < 3) delay(10) }
        delay(200) // time for a fourth to start, if it could
        assertEquals(3, started.size)
        jobs.forEach { it.cancel() }
        finish.countDown()
        jobs.joinAll()
        assertEquals(3, started.size)
    }

    @Test
    fun memoryIsBoundedAndCanBeEmptied() = runBlocking {
        finish.countDown()
        val thumbnails = Thumbnails(host, EditQueue(CoroutineScope(SupervisorJob())), maxBytes = 1000)
        val photos = List(5) { photo(it) }
        photos.forEach { thumbnails.load(it) }
        assertTrue(photos.count { thumbnails.cached(it) != null } in 1..2)
        assertNotNull(thumbnails.cached(photos.last()))
        assertNull("an edited photo needs a new picture", thumbnails.cached(photo(4, revision = 1)))
        thumbnails.clear()
        assertTrue(photos.all { thumbnails.cached(it) == null })
    }
}
