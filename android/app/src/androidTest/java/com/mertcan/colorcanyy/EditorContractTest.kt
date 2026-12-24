package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.fakeengine.Editor
import com.mertcan.colorcanyy.fakeengine.EditorException
import com.mertcan.colorcanyy.fakeengine.ExportFormat
import com.mertcan.colorcanyy.fakeengine.ExportListener
import com.mertcan.colorcanyy.fakeengine.ExportMetadata
import com.mertcan.colorcanyy.fakeengine.ExportSettings
import com.mertcan.colorcanyy.fakeengine.ExportStage
import com.mertcan.colorcanyy.fakeengine.PixelImage
import com.mertcan.colorcanyy.fakeengine.PreviewRequest
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the app relies on in docs/android.md section 6.2. The fake passes it now; the real bridge has to when the imports change. */
@RunWith(AndroidJUnit4::class)
class EditorContractTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "contract-test")
    private val incoming = File(dir, "incoming")

    private val out = File(dir, "out")
    private val goOn = listener { true }

    private fun open(ramBytes: Long = 4L shl 30) = Editor.open(dir.path, ramBytes.toULong())

    private fun listener(answer: (ExportStage) -> Boolean) = object : ExportListener {
        override fun onStage(stage: ExportStage) = answer(stage)
    }

    private fun settings(format: ExportFormat = ExportFormat.JPEG, longEdge: UInt? = null) =
        ExportSettings(format, 90u, longEdge, ExportMetadata.ALL)

    @Before
    fun createFolders() {
        incoming.mkdirs()
        out.mkdirs()
    }

    @After
    fun removeFolders() {
        dir.deleteRecursively()
    }

    /** Red on the left half, blue on the right half. */
    private fun jpeg(name: String, width: Int = 80, height: Int = 40, orientation: Int? = null): String {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) for (x in 0 until width) bitmap.setPixel(x, y, if (x < width / 2) Color.RED else Color.BLUE)
        val file = File(incoming, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        orientation?.let {
            ExifInterface(file.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, it.toString()) }.saveAttributes()
        }
        return file.path
    }

    private fun PixelImage.isRedAt(x: Int, y: Int): Boolean {
        val i = (y * width.toInt() + x) * 4
        return (rgba[i].toInt() and 0xFF) > 150 && (rgba[i + 2].toInt() and 0xFF) < 100
    }

    @Test
    fun theSamePhotoIsKeptOnce() = open().use { editor ->
        val first = editor.importPhoto(jpeg("a.jpg"))
        val again = editor.importPhoto(jpeg("b.jpg"))
        assertFalse(first.alreadyInLibrary)
        assertTrue(again.alreadyInLibrary)
        assertEquals(first.photo.id, again.photo.id)
        assertEquals(1, editor.photos().size)
    }

    @Test
    fun theNewestPhotoIsFirst() = open().use { editor ->
        editor.importPhoto(jpeg("old.jpg"))
        editor.importPhoto(jpeg("new.jpg", width = 90))
        assertEquals(listOf("new.jpg", "old.jpg"), editor.photos().map { it.fileName })
    }

    /** Stored lying down and marked "turn 90° right": the left half of the file is the top of the photo. */
    @Test
    fun aPortraitPhotoStandsUpright() = open().use { editor ->
        val photo = editor.importPhoto(jpeg("portrait.jpg", 800, 400, ExifInterface.ORIENTATION_ROTATE_90)).photo
        assertEquals(400u to 800u, photo.width to photo.height)
        val images = listOf(editor.thumbnail(photo.id, 100u), editor.renderPreview(PreviewRequest(photo.id, 200u, 200u, draft = false)))
        for (image in images) {
            val width = image.width.toInt()
            val height = image.height.toInt()
            assertTrue("$width x $height", height > width)
            assertTrue(image.isRedAt(width / 2, height / 4))
            assertFalse(image.isRedAt(width / 2, height * 3 / 4))
        }
    }

    @Test
    fun aPreviewFitsTheRequestAndIsNotEnlarged() = open().use { editor ->
        val large = editor.importPhoto(jpeg("large.jpg", 1200, 600)).photo
        val fitted = editor.renderPreview(PreviewRequest(large.id, 300u, 300u, draft = false))
        assertTrue("${fitted.width} x ${fitted.height}", fitted.width in 298u..300u && fitted.height in 148u..151u)
        val small = editor.importPhoto(jpeg("small.jpg")).photo
        assertEquals(80u, editor.renderPreview(PreviewRequest(small.id, 300u, 300u, draft = false)).width)
    }

    @Test
    fun unreadableFilesAreRefused() = open().use { editor ->
        val text = File(incoming, "text.jpg").apply { writeText("not a photo") }
        assertThrows(EditorException.Corrupt::class.java) { editor.importPhoto(text.path) }
        val heic = File(incoming, "photo.heic").apply { writeText("not a photo") }
        assertThrows(EditorException.Unsupported::class.java) { editor.importPhoto(heic.path) }
        assertTrue(editor.photos().isEmpty())
    }

    @Test
    fun aDeletedPhotoStaysDeleted() {
        val kept = open().use { editor ->
            val deleted = editor.importPhoto(jpeg("deleted.jpg")).photo
            val kept = editor.importPhoto(jpeg("kept.jpg", width = 90)).photo
            editor.deletePhotos(listOf(deleted.id))
            assertThrows(EditorException.InvalidRequest::class.java) { editor.photo(deleted.id) }
            kept
        }
        open().use { assertEquals(listOf(kept.id), it.photos().map { photo -> photo.id }) }
    }

    @Test
    fun eachFormatIsWrittenAsWhatItClaims() = open().use { editor ->
        val photo = editor.importPhoto(jpeg("trip.jpg", 400, 200)).photo
        val expected = mapOf(
            ExportFormat.JPEG to ("trip_colorcanyy.jpg" to "image/jpeg"),
            ExportFormat.PNG to ("trip_colorcanyy.png" to "image/png"),
            ExportFormat.WEBP to ("trip_colorcanyy.webp" to "image/webp"),
        )
        for ((format, nameAndType) in expected) {
            val stages = mutableListOf<ExportStage>()
            val file = editor.exportPhoto(photo.id, settings(format), out.path, listener { stages += it; true })
            assertEquals(nameAndType, file.fileName to file.mimeType)
            assertEquals(File(out, file.fileName).path, file.path)
            val written = BitmapFactory.Options().also { BitmapFactory.decodeFile(file.path, it) }
            assertEquals(file.mimeType, written.outMimeType)
            assertEquals(400 to 200, written.outWidth to written.outHeight)
            assertEquals(listOf(ExportStage.RENDERING, ExportStage.SAVING), stages)
        }
        assertEquals(3, out.list()?.size)
    }

    @Test
    fun anExportIsScaledDownButNeverUp() = open().use { editor ->
        val photo = editor.importPhoto(jpeg("portrait.jpg", 800, 400, ExifInterface.ORIENTATION_ROTATE_90)).photo
        val small = editor.exportPhoto(photo.id, settings(longEdge = 300u), out.path, goOn)
        assertEquals(150u to 300u, small.width to small.height)
        val large = editor.exportPhoto(photo.id, settings(longEdge = 5000u), out.path, goOn)
        assertEquals(400u to 800u, large.width to large.height)
    }

    @Test
    fun aCancelledExportWritesNothing() = open().use { editor ->
        val photo = editor.importPhoto(jpeg("a.jpg")).photo
        for (stage in ExportStage.entries) {
            assertThrows(EditorException.Cancelled::class.java) { editor.exportPhoto(photo.id, settings(), out.path, listener { it != stage }) }
        }
        assertEquals(0, out.list()?.size)
    }

    /** What maxExportLongEdge promises, exportPhoto keeps; anything larger is refused before it starts. */
    @Test
    fun theSizeLimitIsTheOneExportsUse() {
        val id = open().use { editor ->
            val photo = editor.importPhoto(jpeg("large.jpg", 1200, 600)).photo
            assertNull(editor.maxExportLongEdge(photo.id))
            photo.id
        }
        open(ramBytes = 100L shl 20).use { editor ->
            val limit = checkNotNull(editor.maxExportLongEdge(id))
            assertTrue("$limit", limit in 1u..1199u)
            editor.exportPhoto(id, settings(longEdge = limit), out.path, goOn)
            var started = false
            assertThrows(EditorException.OutOfMemory::class.java) {
                editor.exportPhoto(id, settings(), out.path, listener { started = true; true })
            }
            assertFalse(started)
        }
        assertEquals(1, out.list()?.size)
    }
}
