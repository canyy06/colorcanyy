package com.mertcan.colorcanyy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.engineVersion
import java.io.File
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The engine on a real device: it loads, writes a library into the app's storage and reports errors as exceptions. */
@RunWith(AndroidJUnit4::class)
class BridgeTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "bridge-test")

    private fun open() = Editor.open(dir.path, (256L shl 20).toULong())

    @After
    fun removeLibrary() {
        dir.deleteRecursively()
    }

    @Test
    fun engineVersionIsRead() {
        assertTrue(engineVersion(), Regex("""\d+\.\d+\.\d+""").matches(engineVersion()))
    }

    @Test
    fun aLibraryCanBeClosedAndOpenedAgain() {
        open().use { it.execute(null, "album.create", """{"name": "Holiday"}""") }
        open().use { assertTrue("light.exposure" in it.execute(null, "develop.controls", "{}")) }
    }

    /** Rust's file lock is platform code: without it two editors could overwrite each other's edits. */
    @Test
    fun aLibraryThatIsAlreadyOpenIsRefused() {
        open().use { assertThrows(EditorException.LibraryInUse::class.java) { open() } }
    }

    @Test
    fun aDownloadCommandIsRefused() {
        open().use { editor ->
            assertThrows(EditorException.InvalidRequest::class.java) { editor.execute(null, "lens.downloadDatabase", "{}") }
        }
    }
}
