package com.mertcan.colorcanyy

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportMetadata
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportStage
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.engine.engineVersion
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /** The whole path on Android's file system, with the library's copy gone at the end. */
    @Test
    fun aPhotoGoesFromImportToExportAndIsDeleted() {
        val source = File(dir, "picked/holiday.png")
        source.parentFile!!.mkdirs()
        source.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val out = File(dir, "out").apply { mkdirs() }
        val listener = object : ExportListener {
            override fun onStage(stage: ExportStage) = true
        }
        open().use { editor ->
            val id = editor.importPhoto(source.path).photo.id
            val preview = editor.renderPreview(PreviewRequest(id, 32u, 32u, false))
            assertEquals((preview.width * preview.height * 4u).toInt(), preview.rgba.size)
            assertTrue(editor.thumbnail(id, 128u).rgba.isNotEmpty())
            editor.trimMemory()
            for (format in ExportFormat.values()) {
                val settings = ExportSettings(format, 90u, null, ExportMetadata.ALL, true)
                assertTrue(File(editor.exportPhoto(id, settings, out.path, listener).path).length() > 0)
            }
            editor.deletePhotos(listOf(id))
            assertTrue(editor.photos().isEmpty())
        }
        assertFalse(File(dir, "library/Originals").walk().any { it.isFile })
        assertTrue(source.exists())
    }

    /** A Kotlin exception crossing into Rust through the listener: only a device runs that path. */
    @Test
    fun aListenerThatThrowsFailsTheExportAndTheNextOneRuns() {
        val source = File(dir, "picked/holiday.png")
        source.parentFile!!.mkdirs()
        source.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val out = File(dir, "out").apply { mkdirs() }
        val settings = ExportSettings(ExportFormat.JPEG, 90u, null, ExportMetadata.ALL, true)
        open().use { editor ->
            val id = editor.importPhoto(source.path).photo.id
            val throwing = object : ExportListener {
                override fun onStage(stage: ExportStage): Boolean = throw IllegalStateException("listener")
            }
            assertThrows(EditorException.Internal::class.java) { editor.exportPhoto(id, settings, out.path, throwing) }
            assertTrue(out.list()!!.isEmpty())
            val fine = object : ExportListener {
                override fun onStage(stage: ExportStage) = true
            }
            assertTrue(File(editor.exportPhoto(id, settings, out.path, fine).path).length() > 0)
        }
    }

    @Test
    fun aDownloadCommandIsRefused() {
        open().use { editor ->
            assertThrows(EditorException.InvalidRequest::class.java) { editor.execute(null, "lens.downloadDatabase", "{}") }
        }
    }
}
