package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.fakeengine.Editor
import com.mertcan.colorcanyy.fakeengine.EditorException
import com.mertcan.colorcanyy.fakeengine.PixelImage
import com.mertcan.colorcanyy.fakeengine.PreviewRequest
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun open() = Editor.open(dir.path, (4L shl 30).toULong())

    @Before
    fun createFolders() {
        incoming.mkdirs()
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
}
