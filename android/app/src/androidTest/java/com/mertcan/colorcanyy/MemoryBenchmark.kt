package com.mertcan.colorcanyy

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.ExifInterface
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportMetadata
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportStage
import com.mertcan.colorcanyy.engine.PixelImage
import com.mertcan.colorcanyy.engine.PreviewRequest
import java.io.File
import java.nio.ByteBuffer
import kotlin.system.measureNanoTime
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Peak memory and preview time for large photos, to choose the limits in the bridge. Prints to logcat (tag MemoryBenchmark);
 * nothing fails on a high number. A raw file is measured too when its path is passed: `-e dng /path/in/the/app/storage`.
 */
@RunWith(AndroidJUnit4::class)
class MemoryBenchmark {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "memory-test")
    private val listener = object : ExportListener {
        override fun onStage(stage: ExportStage) = true
    }

    @Test
    fun peakMemoryOfLargePhotos() {
        try {
            for ((width, height) in listOf(4000 to 3000, 6000 to 4000, 8192 to 6144)) {
                measure("${width * height / 1_000_000} MP JPEG", jpeg(width, height))
            }
            measure("24 MP JPEG taken upright", jpeg(6000, 4000, ExifInterface.ORIENTATION_ROTATE_90))
            InstrumentationRegistry.getArguments().getString("dng")?.let { measure("DNG", File(it)) }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun jpeg(width: Int, height: Int, orientation: Int = ExifInterface.ORIENTATION_NORMAL): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), -0x10000, -0xffff01, Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawPaint(paint)
        dir.mkdirs()
        val file = File(dir, "${width}x$height-$orientation.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        ExifInterface(file.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString()) }.saveAttributes()
        return file
    }

    private fun measure(name: String, photo: File) {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val library = File(dir, "library-${photo.name}")
        val out = File(dir, "out").apply { mkdirs() }
        Editor.open(library.apply { mkdirs() }.path, memory.totalMem.toULong()).use { editor ->
            val id = try {
                peak("$name import") { editor.importPhoto(photo.path) }.photo.id
            } catch (e: EditorException.TooLarge) {
                Log.i(TAG, "$name skipped, this device refuses it: ${e.message}")
                return@use
            }
            for ((label, width, height, draft) in listOf(Preview("full", 1080u, 2400u, false), Preview("draft", 540u, 1200u, true))) {
                // a new exposure each time, as when a slider is dragged; the time includes handing the pixels to Kotlin
                val millis = peak("$name $label preview") {
                    (1..12).map { round ->
                        editor.execute(id, "develop.set", """{"control": "light.exposure", "value": ${round / 20.0}}""")
                        lateinit var image: PixelImage
                        val render = measureNanoTime { image = editor.renderPreview(PreviewRequest(id, width, height, draft)) }
                        // up to pixels a view can draw: the copy into a Bitmap counts too
                        val bitmap = Bitmap.createBitmap(image.width.toInt(), image.height.toInt(), Bitmap.Config.ARGB_8888)
                        val copy = measureNanoTime { bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(image.rgba)) }
                        bitmap.recycle()
                        (render + copy) / 1e6
                    }
                }
                // the first round decodes the photo
                val rest = millis.drop(1).sorted()
                Log.i(TAG, "$name $label preview: first %.0f ms, then median %.0f ms, worst %.0f ms".format(millis[0], rest[rest.size / 2], rest.last()))
            }
            // the three costs the bridge tells apart (limits.rs, bytes_per_output_pixel)
            for ((edits, control) in listOf("light edits" to null, "shadows" to "light.shadows", "noise reduction" to "detail.nrColor")) {
                control?.let { editor.execute(id, "develop.set", """{"control": "$it", "value": 50}""") }
                val edge = editor.maxExportLongEdge(id)
                val settings = ExportSettings(ExportFormat.JPEG, 90u, edge, ExportMetadata.ALL, true)
                peak("$name export with $edits at ${edge ?: "full size"} (RAM ${memory.totalMem shr 20} MiB)") {
                    editor.exportPhoto(id, settings, out.path, listener)
                }
            }
        }
        library.deleteRecursively()
    }

    /** Runs `work` and logs the most memory the process held during it. */
    private fun <T> peak(label: String, work: () -> T): T {
        // resets the peak the kernel keeps for this process; where it cannot, the numbers are running peaks
        val reset = runCatching { File("/proc/self/clear_refs").writeText("5") }.isSuccess
        val before = highWaterMark()
        val result = work()
        Log.i(TAG, "$label: ${highWaterMark()} (before: $before, reset ${if (reset) "ok" else "FAILED"})")
        return result
    }

    private fun highWaterMark() = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmHWM") }

    private data class Preview(val label: String, val width: UInt, val height: UInt, val draft: Boolean)

    private companion object {
        const val TAG = "MemoryBenchmark"
    }
}
