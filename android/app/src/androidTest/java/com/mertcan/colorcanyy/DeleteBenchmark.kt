package com.mertcan.colorcanyy

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.PreviewRequest
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.system.measureNanoTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Deleting from a full library: how long it takes, that nothing of the deleted photos stays and that the other photos keep
 * their pictures. Prints to logcat (tag DeleteBenchmark); a slow result does not fail. `-e photos 500` for another size.
 */
@RunWith(AndroidJUnit4::class)
class DeleteBenchmark {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "delete-test")
    private val library = File(dir, "library")
    private val count = InstrumentationRegistry.getArguments().getString("photos")?.toInt() ?: 300

    @Test
    fun deletingFromAFullLibrary() {
        dir.deleteRecursively()
        dir.mkdirs()
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val ram = memory.totalMem.toULong()
        try {
            val jpeg = jpeg()
            val editor = Editor.open(dir.path, ram)
            val ids = (0 until count).map { at ->
                val source = File(dir, "Qzx${at}x.jpg").apply { writeBytes(numbered(jpeg, at)) }
                val id = editor.importPhoto(source.path).photo.id
                source.delete()
                editor.thumbnail(id, THUMBNAIL)
                // every second photo was opened and edited, as in a used library
                if (at % 2 == 0) {
                    editor.execute(id, "develop.set", """{"control": "light.exposure", "value": ${1 + at % 3}}""")
                    editor.renderPreview(PreviewRequest(id, 1080u, 2100u, false))
                    editor.thumbnail(id, THUMBNAIL)
                }
                id
            }
            Thread.sleep(2000) // the engine writes some pictures on a thread of its own
            log("library of $count photos: ${pictures().size} pictures, log ${File(library, "catalog.log").length() / 1024} KiB")

            val names = ids.indices.associateBy { ids[it] }
            var left = ids
            for (batch in listOf(1, 1, 1, 20, 100).filter { it < left.size }) {
                val gone = left.take(batch)
                val stay = left.drop(batch)
                val sample = stay.take(5) + stay.takeLast(5)
                val before = sample.map { editor.thumbnail(it, THUMBNAIL).rgba }
                val millis = measureNanoTime { editor.deletePhotos(gone) } / 1e6
                val after = pictures()
                log("delete $batch of ${left.size}: %.0f ms, ${after.size} pictures left".format(millis))
                sample.forEachIndexed { at, id -> assertSamePicture(before[at], editor.thumbnail(id, THUMBNAIL).rgba) }
                // each remaining photo is asked for: a picture that had been deleted would be written again
                val again = measureNanoTime { stay.forEach { editor.thumbnail(it, THUMBNAIL) } } / 1e6
                Thread.sleep(500)
                assertEquals("the other photos keep their pictures", after, pictures())
                log("  all ${stay.size} remaining thumbnails: %.0f ms, none drawn again".format(again))
                for (id in gone) assertFalse("Qzx${names[id]}x still in the library", held("Qzx${names[id]}x.jpg"))
                assertTrue("the test looks for the wrong thing", held("Qzx${names[stay.last()]}x.jpg"))
                assertEquals(stay.size, editor.photos().size)
                left = stay
            }
            editor.close()
            lateinit var opened: Editor
            log("next start: %.0f ms".format(measureNanoTime { opened = Editor.open(dir.path, ram) } / 1e6))
            opened.use { assertEquals(left.toSet(), it.photos().map { photo -> photo.id }.toSet()) }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun pictures() = File(library, "thumbs").walk().filter { it.extension == "lcthumb" }.map { it.name }.toSortedSet()

    /** Whether a record of the library or a file name in it holds `name`. */
    private fun held(name: String) = library.walk().any { file ->
        file.name == name || (file.isFile && file.name.startsWith("catalog.") && name in file.readText(Charsets.ISO_8859_1))
    }

    /** The delete empties the memory, and the disk holds JPEGs: the same picture comes back with slightly other pixels. */
    private fun assertSamePicture(before: ByteArray, after: ByteArray) {
        assertEquals(before.size, after.size)
        val difference = before.indices.sumOf { abs((before[it].toInt() and 0xff) - (after[it].toInt() and 0xff)) }.toDouble() / before.size
        assertTrue("another picture: $difference on average", difference < 3)
    }

    private fun jpeg(): ByteArray {
        val bitmap = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, 4000f, 3000f, -0x10000, -0xffff01, Shader.TileMode.CLAMP) }
        Canvas(bitmap).drawPaint(paint)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray().also { bitmap.recycle() }
    }

    /** The same picture as another file: a comment after the start marker, so that the library does not take it for a copy. */
    private fun numbered(jpeg: ByteArray, at: Int): ByteArray {
        val text = "%08d".format(at).toByteArray()
        return jpeg.copyOf(2) + byteArrayOf(-1, 0xfe.toByte(), 0, (text.size + 2).toByte()) + text + jpeg.copyOfRange(2, jpeg.size)
    }

    private fun log(line: String) = Log.i("DeleteBenchmark", line)

    private companion object {
        const val THUMBNAIL = 512u
    }
}
