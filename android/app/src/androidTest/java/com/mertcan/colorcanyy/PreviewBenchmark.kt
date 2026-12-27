package com.mertcan.colorcanyy

import android.app.ActivityManager
import android.graphics.Bitmap
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.ControlSpec
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.DateStamp
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.PixelImage
import com.mertcan.colorcanyy.engine.PresetAmount
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.engine.StampCorner
import com.mertcan.colorcanyy.engine.StampFont
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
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
    fun aSliderMoveWithItsDraftPreview() = withPhoto { editor, id ->
        measure(editor, id, "exposure only")
        for ((control, value) in listOf(
            "light.contrast" to 20.0, "light.highlights" to -40.0, "light.shadows" to 35.0, "color.vibrance" to 25.0,
            "effects.texture" to 20.0, "effects.clarity" to 30.0, "effects.dehaze" to 15.0, "grain.amount" to 25.0,
            "detail.sharpenAmount" to 60.0, "detail.nrLuminance" to 30.0,
        )) editor.setControl(id, control, value)
        measure(editor, id, "with ten more")
    }

    /**
     * What each adjustment costs by itself: it moves around the middle of its upper half, on a photo that has nothing else but
     * what the adjustment needs to show at all. Everything is measured twice, the second time in reverse, so that a phone that
     * gets warm or fast on the way does not decide the order. Of the bands and regions, which all work alike, one is measured.
     */
    @Test
    fun eachAdjustmentByItself() = withPhoto { editor, id ->
        val controls = editor.sliders(id).mapValues { it.value.spec }
        val shown = listOf("light.", "curve.", "color.", "mixer.red.", "grading.shadows.", "grading.b", "effects.", "vignette.", "grain.", "detail.")
        val needs = mapOf(
            "vignette." to "vignette.amount", "grain." to "grain.amount", "detail.sharpen" to "detail.sharpenAmount",
            "detail.nrColor" to "detail.nrColor", "detail.nr" to "detail.nrLuminance", "grading." to "grading.shadows.sat",
        )
        fun ControlSpec.at(share: Double) = snap(default + (max - default) * share)
        fun set(control: String, share: Double) = editor.setControl(id, control, controls.getValue(control).at(share))
        fun reset(control: String) = editor.setControl(id, control, controls.getValue(control).default)
        fun curve(points: String) = editor.execute(id, "develop.curve", """{"channel":"master","points":$points}""")
        fun treatment(bw: Boolean) = editor.execute(id, "develop.treatment", """{"bw":$bw}""")

        class Case(val label: String, val before: () -> Unit = {}, val after: () -> Unit = {}, val move: (Int) -> Unit)
        val exposure = { round: Int -> set("light.exposure", (round + 1) / 50.0) }
        val cases = controls.keys.filter { control -> shown.any(control::startsWith) }.map { control ->
            val needed = needs.entries.firstOrNull { control.startsWith(it.key) }?.value?.takeIf { it != control }
            Case(control, { needed?.let { set(it, 0.5) } }, { listOfNotNull(control, needed).forEach { reset(it) } }) {
                set(control, 0.4 + it % 5 * 0.05)
            }
        } + listOf(
            Case("nothing but a little exposure", after = { reset("light.exposure") }, move = exposure),
            Case("black and white", { treatment(true) }, { treatment(false) }, exposure),
            Case("point curve", { curve("[[0,0],[0.25,0.2],[0.75,0.8],[1,1]]") }, { curve("[[0,0],[1,1]]") }, exposure),
        )
        val times = cases.associate { it.label to mutableListOf<Double>() }
        fun run(case: Case, rounds: Int) {
            case.before()
            repeat(rounds) { round ->
                val time = measureNanoTime {
                    case.move(round)
                    val image = editor.renderPreview(PreviewRequest(id, 540u, 1200u, true))
                    Bitmap.createBitmap(image.width.toInt(), image.height.toInt(), Bitmap.Config.ARGB_8888).copyPixelsFromBuffer(ByteBuffer.wrap(image.rgba))
                }
                if (round >= 2) times.getValue(case.label) += time / 1e6
            }
            case.after()
            reset("light.exposure")
        }

        run(cases.first(), 40) // decodes the photo and warms the runtime up
        times.values.forEach { it.clear() }
        cases.forEach { run(it, 9) }
        cases.asReversed().forEach { run(it, 9) }
        times.forEach { (label, all) ->
            Log.i("PreviewBenchmark", "each;%s;%.1f;%.1f;%.1f".format(Locale.ROOT, label, all.sorted()[all.size / 2], all.take(7).sorted()[3], all.drop(7).sorted()[3]))
        }
    }

    /** The app's own presets beside one of the engine's, and what a stamp adds to a draft and to a full preview. */
    @Test
    fun digitalPresetsAndTheStamp() = withPhoto { editor, id ->
        fun time(label: String, render: () -> PixelImage) {
            repeat(3) { render() }
            Log.i("PreviewBenchmark", "$label: ${summary(List(12) { measureNanoTime { render() } / 1e6 })}")
        }
        val stamp = DateStamp("26.12.2026 14:30", StampFont.SEGMENT, 0xFF7A1Au, 0.05, StampCorner.BOTTOM_RIGHT)
        for (preset in editor.presets().filter { it.group == "Digital" || it.id == "lc.warm-glow" }) {
            time("${preset.name} thumbnail") { editor.presetThumbnail(id, preset.id, 160u) }
            time("${preset.name} draft") { editor.renderPreview(PreviewRequest(id, 540u, 1200u, true, preset = PresetAmount(preset.id, 100u))) }
        }
        for (draft in listOf(true, false)) {
            time("no stamp, draft $draft") { editor.renderPreview(PreviewRequest(id, 1080u, 2400u, draft)) }
            time("stamp, draft $draft") { editor.renderPreview(PreviewRequest(id, 1080u, 2400u, draft, stamp = stamp)) }
        }
    }

    private fun withPhoto(test: (Editor, ULong) -> Unit) {
        dir.deleteRecursively()
        dir.mkdirs()
        try {
            val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            Editor.open(dir.path, memory.totalMem.toULong()).use { editor -> test(editor, editor.importPhoto(photo().path).photo.id) }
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
