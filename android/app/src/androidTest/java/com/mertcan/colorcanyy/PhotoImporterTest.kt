package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.system.ErrnoException
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.ImportSummary
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.data.safeFileName
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ImportResult
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoImporterTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "importer-test")
    private val cache = File(dir, "cache")

    @Before
    fun createFolders() {
        cache.mkdirs()
    }

    @After
    fun removeFolders() {
        dir.deleteRecursively()
    }

    private fun importer(write: (File) -> OutputStream = ::FileOutputStream, wrap: (EditorInterface) -> EditorInterface = { it }) =
        PhotoImporter(PickedFiles(context.contentResolver, cache, write = write), EditorHost { wrap(Editor.open(dir.path, (4L shl 30).toULong())) })

    private fun photo(name: String, color: Int): Uri {
        val file = File(dir, name)
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    private fun text(name: String) = Uri.fromFile(File(dir, name).apply { writeText("not a photo") })

    private fun assertNothingCached() = assertEquals(emptyList<File>(), cache.listFiles().orEmpty().toList())

    /** The photo was read to its end by then: nothing is wrong with the copy. */
    @Test
    fun aPhotoWhoseAppFailsToCloseItIsStillAdded() = runBlocking {
        val host = EditorHost { Editor.open(dir.path, (4L shl 30).toULong()) }
        for ((color, error) in listOf(Color.RED to IOException("close"), Color.BLUE to IllegalStateException("close"))) {
            val importer = PhotoImporter(PickedFiles(context.contentResolver, cache, read = { uri ->
                object : FilterInputStream(context.contentResolver.openInputStream(uri)) {
                    override fun close() {
                        super.close()
                        throw error
                    }
                }
            }), host)
            assertEquals(1, importer.import(listOf(photo("$color.png", color))) {}.added)
        }
        assertNothingCached()
    }

    @Test
    fun eachPhotoIsReportedAndNoCopyIsLeft() = runBlocking {
        val uris = listOf(
            photo("red.png", Color.RED),
            text("broken.jpg"),
            Uri.fromFile(File(dir, "gone.png")),
            photo("same.png", Color.RED),
            text("phone.heic"),
            text("notes.txt"),
            photo("blue.png", Color.BLUE),
        )
        val summary = importer().import(uris) {}
        assertEquals(2, summary.added)
        assertEquals(1, summary.alreadyThere)
        assertEquals(
            listOf(
                "broken.jpg" to FailureReason.Corrupt,
                "gone.png" to FailureReason.SourceUnavailable,
                "phone.heic" to FailureReason.Heic,
                "notes.txt" to FailureReason.Unsupported,
            ),
            summary.failures.map { it.fileName to it.reason },
        )
        assertNothingCached()
    }

    /** Each is drawn on its own: with a thousand of them the photo would never be shown. */
    @Test
    fun aRawWithTooManySpotsIsReported() = runBlocking {
        fun raw(name: String, spots: Int): Uri {
            val spot = """<rdf:li><rdf:Description crs:SpotType="heal"><crs:Masks><rdf:Seq><rdf:li crs:What="Mask/Ellipse" crs:X="0.5" crs:Y="0.5" crs:SizeX="0.01"/></rdf:Seq></crs:Masks></rdf:Description></rdf:li>"""
            val xmp = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"><crs:RetouchAreas><rdf:Seq>${spot.repeat(spots)}</rdf:Seq></crs:RetouchAreas></rdf:Description></rdf:RDF></x:xmpmeta>"""
            return Uri.fromFile(File(dir, name).apply { writeBytes(dng(64, 48, xmp = xmp)) })
        }
        val uris = listOf(raw("some.dng", 3), raw("many.dng", 1000), photo("red.png", Color.RED))
        val before = File(dir, "many.dng").readBytes()
        val importer = importer()
        assertEquals(ImportSummary(added = 3, alreadyThere = 0, failures = emptyList(), withoutMarks = listOf("many.dng")), importer.import(uris) {})
        assertArrayEquals("the message says so", before, File(dir, "many.dng").readBytes())
        // it is there now, and that is all there is to say
        assertEquals(ImportSummary(added = 0, alreadyThere = 3, failures = emptyList()), importer.import(uris) {})
    }

    /** The disk fills up while the second photo is copied: the third is not even tried. */
    @Test
    fun aFullDiskWhileCopyingEndsTheImport() = runBlocking {
        var copies = 0
        val write = { file: File ->
            if (++copies == 1) FileOutputStream(file) else object : FileOutputStream(file) {
                override fun write(b: ByteArray, off: Int, len: Int) =
                    throw IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))
            }
        }
        val uris = listOf(photo("1.png", Color.RED), photo("2.png", Color.GREEN), photo("3.png", Color.BLUE))
        val summary = importer(write).import(uris) {}
        assertEquals(1, summary.added)
        assertEquals(listOf("2.png", "3.png"), summary.failures.map { it.fileName })
        assertTrue(summary.failures.all { it.reason == FailureReason.StorageFull })
        assertEquals(2, copies)
        assertNothingCached()
    }

    @Test
    fun aFullDiskInTheEngineEndsTheImport() = runBlocking {
        val full = importer { editor ->
            object : EditorInterface by editor {
                override fun importPhoto(path: String): ImportResult = throw EditorException.StorageFull("full")
            }
        }
        val summary = full.import(listOf(photo("1.png", Color.RED), photo("2.png", Color.GREEN))) {}
        assertEquals(List(2) { FailureReason.StorageFull }, summary.failures.map { it.reason })
        assertNothingCached()
    }

    @Test
    fun aCancelledImportLeavesNoCopy() = runBlocking {
        val importing = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val importer = importer { editor ->
            object : EditorInterface by editor {
                override fun importPhoto(path: String): ImportResult {
                    importing.countDown()
                    finish.await()
                    return editor.importPhoto(path)
                }
            }
        }
        val uri = photo("1.png", Color.RED)
        val job = launch(Dispatchers.Default) { importer.import(listOf(uri)) {} }
        importing.await()
        job.cancel()
        finish.countDown()
        job.cancelAndJoin()
        assertNothingCached()
    }

    @Test
    fun namesAreSafeAndKeepOrGainAnExtension() {
        assertEquals("b.jpg", safeFileName("../a/b.jpg", "image/jpeg"))
        assertEquals("b.jpg", safeFileName("""..\a\b.jpg""", "image/jpeg"))
        assertEquals("a.b.jpg", safeFileName("a..b.jpg", "image/jpeg"))
        assertEquals("photo.png", safeFileName("photo", "image/png"))
        assertEquals("trip 2024.12.jpg", safeFileName("trip 2024.12", "image/jpeg"))
        assertEquals("IMG_1.CR3", safeFileName("IMG_1.CR3", null))
        assertEquals("shot.dng", safeFileName("shot", "image/x-adobe-dng"))
        assertEquals("photo.jpg", safeFileName("..", "image/jpeg"))
        assertEquals("photo", safeFileName(null, null))
        val long = safeFileName("ğ".repeat(300) + ".jpg", "image/jpeg")
        assertTrue(long, long.endsWith(".jpg") && long.toByteArray().size < 240)
        assertFalse('/' in safeFileName("a/", "image/png"))
    }
}
