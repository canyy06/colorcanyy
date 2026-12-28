package com.mertcan.colorcanyy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.PresetPictures
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorInterface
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
class PresetPicturesTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "preset-pictures-test").apply { mkdirs() }
    private val started = ConcurrentLinkedQueue<String>()
    private val finish = CountDownLatch(1)

    /** Every picture is 10 x 10 pixels, 400 bytes, and waits for [finish]. */
    private val host = EditorHost {
        object : EditorInterface by Editor.open(dir.path, (4L shl 30).toULong()) {
            override fun presetThumbnail(photoId: ULong, presetId: String, longEdge: UInt): PixelImage {
                started += presetId
                finish.await()
                return PixelImage(10u, 10u, ByteArray(400))
            }
        }
    }

    private fun pictures(maxBytes: Int = 1 shl 20) = PresetPictures(host, EditQueue(CoroutineScope(SupervisorJob())), maxBytes)

    @After
    fun removeFolder() {
        finish.countDown()
        dir.deleteRecursively()
    }

    /** Three are being made, and those that left the screen before their turn never are. */
    @Test
    fun picturesThatLeaveTheScreenAreNotMade() = runBlocking {
        val pictures = pictures()
        val version = Any()
        val jobs = List(20) { launch(Dispatchers.Default) { pictures.load(1uL, "$it", version) } }
        withTimeout(5000) { while (started.size < 3) delay(10) }
        delay(200) // time for a fourth to start, if it could
        assertEquals(3, started.size)
        jobs.forEach { it.cancel() }
        finish.countDown()
        jobs.joinAll()
        assertEquals(3, started.size)
        assertTrue("nobody waited for these", (0 until 20).all { pictures.cached(1uL, "$it") == null })
    }

    @Test
    fun aPictureIsMadeOnceForEachVersionOfAPhoto() = runBlocking {
        finish.countDown()
        val pictures = pictures()
        val (before, after) = Any() to Any()
        val old = pictures.load(1uL, "a", before)
        assertTrue(old === pictures.load(1uL, "a", before))
        assertEquals(1, started.size)
        assertTrue("shown until there is a new one", old === pictures.cached(1uL, "a"))
        assertNull(pictures.cached(2uL, "a"))
        pictures.load(1uL, "a", after)
        assertEquals(2, started.size)
        pictures.forget("a")
        assertNull(pictures.cached(1uL, "a"))
    }

    @Test
    fun memoryIsBoundedAndCanBeEmptied() = runBlocking {
        finish.countDown()
        val pictures = pictures(maxBytes = 1000)
        val version = Any()
        for (id in listOf("a", "b", "c")) pictures.load(1uL, id, version)
        assertNull(pictures.cached(1uL, "a"))
        assertNotNull(pictures.cached(1uL, "c"))
        pictures.clear()
        assertNull(pictures.cached(1uL, "c"))
    }
}
