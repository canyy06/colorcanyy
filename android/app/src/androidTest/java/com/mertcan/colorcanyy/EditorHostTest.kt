package com.mertcan.colorcanyy

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorHostTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "host-test").apply { mkdirs() }
    private val opened = AtomicInteger()

    private fun open(): EditorInterface {
        opened.incrementAndGet()
        return Editor.open(dir.path, (4L shl 30).toULong())
    }

    @After
    fun removeFolder() {
        dir.deleteRecursively()
    }

    @Test
    fun theEditorOpensOnceAndOffTheUiThread() = runBlocking {
        val host = EditorHost(::open)
        val loopers = List(8) { async { host.call { Looper.myLooper() } } }.awaitAll()
        assertEquals(1, opened.get())
        loopers.forEach { assertNotEquals(Looper.getMainLooper(), it) }
    }

    @Test
    fun aFailedOpenIsTriedAgain() = runBlocking {
        var fail = true
        val host = EditorHost { if (fail) throw EditorException.LibraryInUse("busy") else open() }
        assertThrows(EditorException.LibraryInUse::class.java) { runBlocking { host.call { it.photos() } } }
        fail = false
        assertEquals(0, host.call { it.photos() }.size)
    }

    /** Android asks for memory while the app is in the background: nobody is there to catch it. */
    @Test
    fun aFailureWhileGivingMemoryBackIsNotPassedOn() = runBlocking<Unit> {
        val host = EditorHost {
            object : EditorInterface by open() {
                override fun trimMemory() = error("a panic")
            }
        }
        host.call { }
        host.trimMemory()
    }

    @Test
    fun anUnexpectedErrorBecomesAnEditorException() {
        val host = EditorHost(::open)
        assertThrows(EditorException.Internal::class.java) { runBlocking { host.call { error("a panic") } } }
        assertThrows(EditorException.OutOfMemory::class.java) { runBlocking { host.call { throw OutOfMemoryError() } } }
    }
}
