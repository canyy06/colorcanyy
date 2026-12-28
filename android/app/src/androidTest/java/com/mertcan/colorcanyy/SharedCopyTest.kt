package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.ExportResult
import com.mertcan.colorcanyy.data.ExportState
import com.mertcan.colorcanyy.data.ExportTarget
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportMetadata
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportedFile
import com.mertcan.colorcanyy.ui.library.LibraryViewModel
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What was shared of a photo goes with it when it is removed: the privacy policy says that the app's copy is deleted. */
@RunWith(AndroidJUnit4::class)
class SharedCopyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "shared-copy-test").apply {
        deleteRecursively() // a crashed run leaves it
        mkdirs()
    }
    private val shared = File(dir, "shared")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val edits = EditQueue(scope)
    private var opened: Editor? = null
    private lateinit var host: EditorHost
    private lateinit var exporter: Exporter
    private lateinit var library: LibraryViewModel

    /** A library with as many photos as there are colors. */
    private fun open(wrap: (EditorInterface) -> EditorInterface = { it }): List<ULong> {
        host = EditorHost { wrap(Editor.open(dir.path, (4L shl 30).toULong()).also { opened = it }) }
        exporter = Exporter(scope, host, edits, Gallery(context.contentResolver), File(dir, "work"), shared, Uri::fromFile)
        library = LibraryViewModel(host, PhotoImporter(PickedFiles(context.contentResolver, File(dir, "cache")), host), edits, exporter::photosRemoved)
        return listOf("red" to Color.RED, "green" to Color.GREEN, "blue" to Color.BLUE).map { (name, color) ->
            val file = File(dir, "$name.png")
            val bitmap = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            runBlocking { host.call { it.importPhoto(file.path) } }.photo.id
        }
    }

    @After
    fun close() {
        opened?.close()
        dir.deleteRecursively()
    }

    private fun start(id: ULong) = assertTrue(exporter.start(id, ExportSettings(ExportFormat.JPEG, 90u, null, ExportMetadata.ALL), ExportTarget.Share))

    private fun awaitShared() = runBlocking {
        withTimeout(10_000) {
            val done = exporter.state.first { it is ExportState.Done } as ExportState.Done
            assertTrue("${done.result}", done.result is ExportResult.ReadyToShare)
            exporter.resultShown(done.result)
        }
    }

    private fun share(id: ULong) {
        start(id)
        awaitShared()
    }

    /** As in the library: returns when the list is read again. */
    private fun remove(ids: List<ULong>) {
        library.refresh()
        Screen.awaitThat("the library") { library.state.value.photos }
        ids.forEach(library::toggle)
        library.removeSelected()
        Screen.awaitThat("the photos removed") { true.takeIf { library.state.value.photos.orEmpty().none { it.id in ids } } }
    }

    private fun shared() = shared.list().orEmpty().toList()

    @Test
    fun aRemovedPhotoTakesItsSharedCopyAlong() {
        val (red, green, blue) = open()
        share(green)
        remove(listOf(red))
        assertEquals("it is of another photo", listOf("green_colorcanyy.jpg"), shared())
        remove(listOf(blue, green))
        assertEquals(emptyList<String>(), shared())
    }

    /** They have left the library, and the user was told so. The engine has two errors for it. */
    @Test
    fun aRemovalThatIsNotSavedTakesTheCopyToo() {
        val errors = mutableListOf(EditorException.NotSaved("full"), EditorException.Internal("full"))
        val (red, green) = open {
            object : EditorInterface by it {
                override fun deletePhotos(photoIds: List<ULong>) = it.deletePhotos(photoIds).also { throw errors.removeAt(0) }
            }
        }
        for (id in listOf(red, green)) {
            share(id)
            remove(listOf(id))
            assertEquals(emptyList<String>(), shared())
        }
    }

    @Test
    fun aPhotoThatCannotBeRemovedKeepsItsCopy() {
        val (red) = open {
            object : EditorInterface by it {
                override fun deletePhotos(photoIds: List<ULong>) = throw EditorException.Internal("no")
            }
        }
        share(red)
        library.toggle(red)
        library.removeSelected()
        Screen.awaitThat("the error") { library.state.value.notice }
        assertEquals(listOf("red_colorcanyy.jpg"), shared())
    }

    /** An export stands still between the engine's part and the app's. */
    private fun whileExporting(photo: (List<ULong>) -> ULong, before: (List<ULong>) -> Unit, during: (List<ULong>) -> Unit) {
        val exported = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        var held: ULong? = null
        val ids = open {
            object : EditorInterface by it {
                override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile =
                    it.exportPhoto(photoId, settings, outputDir, listener).also {
                        if (photoId == held) {
                            exported.countDown()
                            goOn.await()
                        }
                    }
            }
        }
        before(ids)
        held = photo(ids)
        start(photo(ids))
        try {
            assertTrue(exported.await(10, TimeUnit.SECONDS))
            during(ids)
        } finally {
            goOn.countDown()
        }
    }

    @Test
    fun anotherPhotoGoesOnBeingShared() {
        whileExporting(photo = { it[1] }, before = { share(it[0]) }) {
            remove(it.take(1))
            assertEquals(emptyList<String>(), shared())
        }
        awaitShared()
        assertEquals(listOf("green_colorcanyy.jpg"), shared())
    }

    /** It would come back into the folder after it was removed. */
    @Test
    fun aPhotoRemovedWhileItIsExportedIsNotShared() {
        whileExporting(photo = { it[0] }, before = {}) { remove(it.take(1)) }
        Screen.awaitThat("the end of the export") { true.takeIf { exporter.state.value == ExportState.Idle } }
        assertEquals(emptyList<String>(), shared())
    }
}
