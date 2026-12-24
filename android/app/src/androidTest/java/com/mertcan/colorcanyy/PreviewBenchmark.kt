package com.mertcan.colorcanyy

import android.app.ActivityManager
import android.graphics.Bitmap
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.PixelImage
import com.mertcan.colorcanyy.engine.PreviewRequest
import java.io.File
import java.nio.ByteBuffer
import java.util.Random
import kotlin.system.measureNanoTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What one move of a slider costs until there is a Bitmap to draw: the edit, the draft preview of 540 x 1200 and its way
 * to Kotlin. Prints to logcat (tag PreviewBenchmark); a slow result does not fail.
 */
@RunWith(AndroidJUnit4::class)
class PreviewBenchmark {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "preview-test")

    @Test
    fun aSliderMoveWithItsDraftPreview() {
        dir.deleteRecursively()
        dir.mkdirs()
        try {
            val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            Editor.open(dir.path, memory.totalMem.toULong()).use { editor ->
                val id = editor.importPhoto(photo().path).photo.id
                measure(editor, id, "exposure only")
                for ((control, value) in listOf(
                    "light.contrast" to 20.0, "light.highlights" to -40.0, "light.shadows" to 35.0, "color.vibrance" to 25.0,
                    "effects.texture" to 20.0, "effects.clarity" to 30.0, "effects.dehaze" to 15.0, "grain.amount" to 25.0,
                    "detail.sharpenAmount" to 60.0, "detail.nrLuminance" to 30.0,
                )) editor.setControl(id, control, value)
                measure(editor, id, "with ten more")
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** 9:20 like the screen, so the draft fills it, and with noise: a flat picture would flatter every filter. */
    private fun photo(): File {
        val (width, height) = 2250 to 5000
        val random = Random(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(width)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val noise = random.nextInt(24)
                row[x] = -0x1000000 or ((x * 200 / width + noise) shl 16) or ((y * 200 / height + noise) shl 8) or (120 + noise)
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
        val file = File(dir, "tall.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bitmap.recycle()
        return file
    }

    private fun measure(editor: Editor, id: ULong, label: String) {
        val (sets, renders, copies, all) = List(4) { mutableListOf<Double>() }
        repeat(60) { round ->
            lateinit var image: PixelImage
            val set = measureNanoTime { editor.setControl(id, "light.exposure", (round + 1) / 50.0) }
            val render = measureNanoTime { image = editor.renderPreview(PreviewRequest(id, 540u, 1200u, true)) }
            val copy = measureNanoTime {
                Bitmap.createBitmap(image.width.toInt(), image.height.toInt(), Bitmap.Config.ARGB_8888)
                    .copyPixelsFromBuffer(ByteBuffer.wrap(image.rgba))
            }
            assertEquals(540u to 1200u, image.width to image.height)
            // the first rounds decode the photo and warm the runtime up
            if (round >= 10) {
                sets += set / 1e6
                renders += render / 1e6
                copies += copy / 1e6
                all += (set + render + copy) / 1e6
            }
        }
        Log.i("PreviewBenchmark", "$label: set ${summary(sets)}; render ${summary(renders)}; bitmap ${summary(copies)}; together ${summary(all)}")
    }

    private fun summary(millis: List<Double>): String {
        val sorted = millis.sorted()
        return "median %.1f ms, worst %.1f ms".format(sorted[sorted.size / 2], sorted.last())
    }
}
