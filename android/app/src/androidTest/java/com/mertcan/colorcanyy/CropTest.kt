package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.CROP_ANGLE
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.Handle
import com.mertcan.colorcanyy.data.PhotoSize
import com.mertcan.colorcanyy.data.Ratio
import com.mertcan.colorcanyy.data.beginDrag
import com.mertcan.colorcanyy.data.crop
import com.mertcan.colorcanyy.data.editLabel
import com.mertcan.colorcanyy.data.endDrag
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.levelAngle
import com.mertcan.colorcanyy.data.pickNeutral
import com.mertcan.colorcanyy.data.readCropLabel
import com.mertcan.colorcanyy.data.resetCrop
import com.mertcan.colorcanyy.data.restoreStep
import com.mertcan.colorcanyy.data.rotate
import com.mertcan.colorcanyy.data.setControls
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.data.uncropped
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.PreviewRequest
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The app draws the crop itself: what it draws must be what the engine cuts out. */
@RunWith(AndroidJUnit4::class)
class CropTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "crop-test").apply {
        deleteRecursively()
        mkdirs()
    }
    private val engine = Editor.open(dir.path, (4L shl 30).toULong())

    @After
    fun close() {
        engine.close()
        dir.deleteRecursively()
    }

    private fun import(bitmap: Bitmap): ULong {
        val file = File(dir, "photo.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return engine.importPhoto(file.path).photo.id
    }

    /** Redder to the right, greener to the bottom: a color tells where in the photo it is from. */
    private fun importPlaces() = import(
        Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until WIDTH) for (y in 0 until HEIGHT) setPixel(x, y, Color.rgb(40 + 170 * x / WIDTH, 40 + 170 * y / HEIGHT, 90))
        },
    )

    private fun look(id: ULong) = engine.renderPreview(PreviewRequest(id, 480u, 480u, false)).toBitmap()

    /** Checks points near the corners and the middle of the cropped photo against the places they should be from. */
    private fun checkCut(message: String, id: ULong, whole: Bitmap, crop: Crop, toTheRight: Boolean = false) {
        val cut = look(id)
        val size = crop.size(WIDTH, HEIGHT)
        assertEquals(message, crop.rect.width * size.width / (crop.rect.height * size.height), cut.width.toDouble() / cut.height, 0.06)
        for (u in listOf(0.08, 0.5, 0.92)) for (v in listOf(0.08, 0.5, 0.92)) {
            val (px, py) = crop.onPhoto(u, v, size)
            // turned to the left, the photo's right side is on top
            val (ox, oy) = if (!crop.turned) px to py else if (toTheRight) py to 1 - px else 1 - py to px
            val wanted = whole.getPixel((ox * whole.width).toInt().coerceIn(0, whole.width - 1), (oy * whole.height).toInt().coerceIn(0, whole.height - 1))
            val found = cut.getPixel((u * cut.width).toInt(), (v * cut.height).toInt())
            assertTrue(
                "$message at $u, $v: ${Integer.toHexString(found)} instead of ${Integer.toHexString(wanted)}",
                abs(Color.red(wanted) - Color.red(found)) <= 7 && abs(Color.green(wanted) - Color.green(found)) <= 7,
            )
        }
    }

    @Test
    fun theEngineCutsOutWhatTheFrameShows() {
        val id = importPlaces()
        val whole = look(id)
        val random = Random(7)
        repeat(25) { round ->
            var crop = Crop()
            val size = crop.size(WIDTH, HEIGHT)
            repeat(4) {
                crop = when (random.nextInt(4)) {
                    0 -> crop.straightened(random.nextInt(-450, 451) / 10.0, size)
                    1 -> crop.withRatio(listOf(null, Ratio.Original, Ratio(1, 1), Ratio(9, 16)).random(random), size)
                    else -> crop.dragged((Handle.all + Handle.Inside).random(random), random.nextDouble(-0.6, 0.6), random.nextDouble(-0.6, 0.6), size)
                }
            }
            engine.setCrop(id, crop, CropEdit.Frame)
            checkCut("$round: $crop", id, whole, crop)
            assertEquals(crop, engine.crop(id))
        }
    }

    /** The engine counts on the whole photo, a finger is on the cropped one. */
    @Test
    fun theEyedropperMakesGreyWhatItIsPutOn() {
        val tones = listOf(Color.rgb(150, 130, 112), Color.rgb(112, 130, 150), Color.rgb(116, 142, 120), Color.rgb(146, 120, 144))
        val id = import(
            Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).apply {
                for (x in 0 until WIDTH) for (y in 0 until HEIGHT) setPixel(x, y, tones[(if (x < WIDTH / 2) 0 else 1) + (if (y < HEIGHT / 2) 0 else 2)])
            },
        )
        fun grey(color: Int) = listOf(Color.red(color), Color.green(color), Color.blue(color)).let { it.max() - it.min() }
        val size = Crop().size(WIDTH, HEIGHT)
        val tilted = Crop().straightened(9.0, size).dragged(Handle(1, 0), -0.2, 0.0, size)
        for (flips in listOf(emptyList(), listOf(true), listOf(false), listOf(true, false))) for (turned in listOf(false, true)) {
            engine.setCrop(id, tilted, CropEdit.Frame)
            flips.forEach { engine.flip(id, horizontally = it) }
            if (turned) engine.rotate(id, left = true)
            for ((x, y) in listOf(0.15 to 0.15, 0.9 to 0.2, 0.2 to 0.85)) {
                val before = look(id)
                val at = (x * before.width).toInt() to (y * before.height).toInt()
                assertTrue(grey(before.getPixel(at.first, at.second)) > 15)
                engine.pickNeutral(id, x, y)
                val after = look(id).getPixel(at.first, at.second)
                assertTrue("$flips, $turned, $x $y: ${Integer.toHexString(after)}", grey(after) <= 6)
                engine.setControls(id, mapOf("wb.temp" to 0.0, "wb.tint" to 0.0))
            }
            engine.execute(id, "develop.reset", "{}")
            if (turned) engine.rotate(id, left = false)
        }
    }

    @Test
    fun turningAndFlippingLooksTheSameInTheFrame() {
        val id = importPlaces()
        val whole = look(id)
        val start = Crop().let { it.straightened(8.0, it.size(WIDTH, HEIGHT)).dragged(Handle(1, 1), -0.3, -0.2, it.size(WIDTH, HEIGHT)) }
        for (h in listOf(false, true)) for (v in listOf(false, true)) {
            var crop = start
            engine.setCrop(id, crop, CropEdit.Frame)
            if (h) {
                engine.flip(id, horizontally = true)
                crop = crop.copy(flipH = true)
            }
            if (v) {
                engine.flip(id, horizontally = false)
                crop = crop.copy(flipV = true)
            }
            checkCut("$crop", id, whole, crop)
            // what looks like left is right for the photo behind a mirror
            val right = crop.mirrored
            engine.rotate(id, left = !right)
            crop = crop.rotatedLeft()
            checkCut("turned: $crop", id, whole, crop, right)
            engine.setCrop(id, crop, CropEdit.Frame)
            checkCut("set again: $crop", id, whole, crop, right)
            engine.resetCrop(id)
            engine.rotate(id, left = right)
        }
    }

    @Test
    fun theEnginesOwnShapesAreTheOnesShown() {
        val id = importPlaces()
        val whole = look(id)
        for (ratio in listOf(Ratio(1, 1), Ratio(9, 16), Ratio.Original)) {
            engine.resetCrop(id)
            engine.setCrop(id, Crop().straightened(12.0, Crop().size(WIDTH, HEIGHT)), CropEdit.Straighten)
            val aspect: Any = if (ratio == Ratio.Original) "original" else JSONArray(listOf(ratio.width, ratio.height))
            engine.execute(id, "crop.aspect", JSONObject().put("aspect", aspect).toString())
            checkCut("$ratio", id, whole, Crop(angle = 12.0).withRatio(ratio, Crop().size(WIDTH, HEIGHT)))
        }
        // the slider of the engine straightens like the app
        engine.resetCrop(id)
        engine.setControls(id, mapOf(CROP_ANGLE to 20.0))
        checkCut("slider", id, whole, Crop().straightened(20.0, Crop().size(WIDTH, HEIGHT)))
    }

    @Test
    fun theFrameStaysOnThePhotoAndKeepsItsShape() {
        val size = PhotoSize(300.0, 200.0)
        val random = Random(3)
        fun Crop.checkOn(message: String) = assertTrue("$message: $this", copy(ratio = null).dragged(Handle.Inside, 0.0, 0.0, size).rect == rect && isOnPhoto(size))
        repeat(200) {
            val ratio = listOf(null, Ratio(1, 1), Ratio(16, 9), Ratio.Original).random(random)
            var crop = Crop().straightened(random.nextInt(-450, 451) / 10.0, size).withRatio(ratio, size)
            repeat(6) {
                val shape = crop.rect.width / crop.rect.height
                val handle = (Handle.all + Handle.Inside).random(random)
                crop = crop.dragged(handle, random.nextDouble(-1.5, 1.5), random.nextDouble(-1.5, 1.5), size)
                crop.checkOn("$handle")
                if (ratio != null || handle == Handle.Inside) assertEquals("$handle", shape, crop.rect.width / crop.rect.height, 1e-6)
                assertTrue("$crop", min(crop.rect.width * 300, crop.rect.height * 200) >= 10 - 1e-6)
            }
            crop.straightened(random.nextInt(-450, 451) / 10.0, size).let { turned ->
                turned.checkOn("straightened")
                assertEquals(crop.rect.width / crop.rect.height, turned.rect.width / turned.rect.height, 1e-6)
            }
        }
    }

    private fun Crop.isOnPhoto(size: PhotoSize): Boolean {
        val (sin, cos) = sin(angle / 180 * PI) to cos(angle / 180 * PI)
        return listOf(rect.left, rect.right).all { x ->
            listOf(rect.top, rect.bottom).all { y ->
                val (dx, dy) = (x - 0.5) * size.width to (y - 0.5) * size.height
                abs(dx * cos + dy * sin) <= size.width / 2 + 0.01 && abs(dy * cos - dx * sin) <= size.height / 2 + 0.01
            }
        }
    }

    @Test
    fun aSideOrCornerMovesOnlyItself() {
        val size = PhotoSize(300.0, 200.0)
        val crop = Crop(CropRect(0.2, 0.2, 0.8, 0.8))
        assertEquals(CropRect(0.1, 0.2, 0.8, 0.8), crop.dragged(Handle(-1, 0), -0.1, 0.5, size).rect)
        assertEquals(CropRect(0.0, 0.2, 0.8, 0.9), crop.dragged(Handle(-1, 1), -0.9, 0.1, size).rect.rounded())
        assertEquals(CropRect(0.4, 0.1, 1.0, 0.7), crop.dragged(Handle.Inside, 0.7, -0.1, size).rect.rounded())
        // straightened back, a frame that was the largest is all of the photo again
        assertEquals(CropRect.Full, Crop().straightened(17.0, size).straightened(0.0, size).rect.rounded())
    }

    /** Along the slanted edge of a turned photo neither x nor y alone has room, and still both together do. */
    @Test
    fun theFrameGoesWhereTheFingerGoesIfItFits() {
        val size = PhotoSize(300.0, 200.0)
        val slanted = Crop(CropRect(0.098, -0.008, 0.5, 0.394), angle = 10.0)
        assertEquals(CropRect(0.248, 0.292, 0.65, 0.694), slanted.dragged(Handle.Inside, 0.15, 0.30, size).rect.rounded())
    }

    /** With a shape to keep, a side also grows where the frame is at an edge of the photo. */
    @Test
    fun aSideGrowsAtAnEdgeToo() {
        val size = PhotoSize(300.0, 200.0)
        val crop = Crop(CropRect(0.0, 0.0, 0.6, 0.6), ratio = Ratio.Original)
        assertEquals(CropRect(0.0, 0.0, 0.9, 0.9), crop.dragged(Handle(1, 0), 0.3, 0.0, size).rect.rounded())
        assertEquals(CropRect.Full, crop.dragged(Handle(0, 1), 0.0, 2.0, size).rect.rounded())
    }

    /** A small frame in a corner would leave the turned photo: it comes along instead of holding the slider. */
    @Test
    fun aSmallFrameInACornerCanBeStraightened() {
        val size = PhotoSize(300.0, 200.0)
        for ((x, y) in listOf(0.0 to 0.0, 0.9 to 0.0, 0.0 to 0.9, 0.9 to 0.9)) for (side in listOf(0.05, 0.1)) {
            val start = Crop(CropRect(x, y, x + side, y + side))
            var last = start
            for (tenth in 0..450) {
                val turned = start.straightened(tenth / 10.0, size)
                assertEquals(tenth / 10.0, turned.angle, 0.0)
                assertTrue("$turned", turned.isOnPhoto(size) && turned.rect.height * 200 > 9.99)
                // it slides, it does not jump
                assertTrue("$last, $turned", abs(turned.rect.centerX - last.rect.centerX) < 0.02 && abs(turned.rect.centerY - last.rect.centerY) < 0.02)
                last = turned
            }
        }
    }

    /** The crop that is put back after a look at the whole photo is to the last digit the one the engine had. */
    @Test
    fun lookingAtATurnedPhotoIsNoStepEither() {
        val id = importPlaces()
        val random = Random(9)
        repeat(12) {
            val size = Crop().size(WIDTH, HEIGHT)
            var crop = Crop().dragged(Handle(-1, -1), random.nextDouble(0.4), random.nextDouble(0.4), size).dragged(Handle(1, 1), -random.nextDouble(0.4), -random.nextDouble(0.4), size)
            engine.setCrop(id, crop, CropEdit.Frame)
            // after three turns the roundings are the same again
            repeat(4) {
                engine.rotate(id, left = true)
                crop = crop.rotatedLeft()
                val before = engine.history(id)
                assertEquals(crop, engine.crop(id))
                engine.uncropped(id, crop) { }
                assertEquals("$crop", before, engine.history(id))
            }
        }
    }

    private fun CropRect.rounded(): CropRect {
        fun round(value: Double) = Math.round(value * 1e5) / 1e5
        return CropRect(round(left), round(top), round(right), round(bottom))
    }

    @Test
    fun theCropIsReadFromTheEngine() {
        val id = importPlaces()
        fun read() = engine.crop(id)
        assertEquals(Crop(), read())
        val size = Crop().size(WIDTH, HEIGHT)
        val crop = Crop().withRatio(Ratio(4, 5), size).straightened(3.0, size)
        for (named in listOf(crop, crop.copy(ratio = null), crop.copy(ratio = Ratio.Original))) {
            assertEquals(CropEdit.Ratio to named.ratio, readCropLabel(named.label(CropEdit.Ratio)))
        }
        assertNull(readCropLabel(editLabel(setOf("light.exposure"))))
        assertNull(readCropLabel("crop:Other 4 5"))

        engine.setCrop(id, crop, CropEdit.Frame)
        engine.beginDrag(id, editLabel(setOf("light.exposure")))
        engine.setControls(id, mapOf("light.exposure" to 1.0))
        engine.endDrag(id)
        assertEquals(crop, read())
        engine.rotate(id, left = true)
        assertEquals(crop.rotatedLeft(), read())
        val here = engine.history(id).current!!
        engine.flip(id, horizontally = true)
        assertEquals(crop.rotatedLeft().copy(flipH = true), read())
        val other = crop.rotatedLeft().copy(rect = CropRect(0.3, 0.3, 0.6, 0.6), flipH = true, ratio = null)
        engine.setCrop(id, other, CropEdit.Frame)
        assertEquals(other, read())
        engine.resetCrop(id)
        assertEquals(Crop(turned = true), read())
        engine.restoreStep(id, here)
        assertEquals(crop.rotatedLeft(), read())
        // a step without the app's name, as from the settings of another photo: the frame has not kept its ratio
        engine.execute(id, "crop.set", """{"rect": [0.2, 0.2, 0.5, 0.9]}""")
        assertEquals(CropRect(0.2, 0.2, 0.5, 0.9), read().rect)
        assertNull(read().ratio)
        engine.execute(id, "develop.reset", "{}")
        assertEquals(Crop(), read())
    }

    @Test
    fun lookingAtTheWholePhotoIsNoStep() {
        val id = importPlaces()
        val whole = look(id)
        val crop = Crop(CropRect(0.1, 0.1, 0.4, 0.9))
        engine.setCrop(id, crop, CropEdit.Frame)
        val before = engine.history(id)
        val seen = engine.uncropped(id, crop) { look(id) }
        assertTrue(seen.sameAs(whole))
        assertEquals(before, engine.history(id))
        checkCut("after", id, whole, crop)
        // also when what looks goes wrong
        assertThrows(IllegalStateException::class.java) { engine.uncropped(id, crop) { error("no") } }
        assertEquals(before, engine.history(id))
        checkCut("after an error", id, whole, crop)
    }

    @Test
    fun aTiltedPhotoIsLevelled() {
        val sea = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888)
        Canvas(sea).apply {
            drawColor(Color.rgb(200, 210, 230))
            rotate(4f, 450f, 300f)
            drawRect(-200f, 330f, 1100f, 900f, Paint().apply { color = Color.rgb(30, 50, 90) })
        }
        val id = import(sea)
        val before = engine.history(id)
        val angle = engine.levelAngle(id, Crop())
        assertNotNull(angle)
        assertEquals(-4.0, angle!!, 0.5)
        assertEquals(before, engine.history(id))
        assertEquals(0.0, engine.sliders(id).getValue(CROP_ANGLE).value, 0.0)

        val plain = import(Bitmap.createBitmap(90, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) })
        assertNull(engine.levelAngle(plain, Crop()))
    }

    private companion object {
        const val WIDTH = 480
        const val HEIGHT = 320
    }
}
