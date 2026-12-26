package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidPath
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.BrushStroke
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.MaskKind
import com.mertcan.colorcanyy.data.Painted
import com.mertcan.colorcanyy.data.PhotoFrame
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.RadialGradient
import com.mertcan.colorcanyy.data.addMask
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.frame
import com.mertcan.colorcanyy.data.pickNeutral
import com.mertcan.colorcanyy.data.rotate
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.ImagePoint
import com.mertcan.colorcanyy.engine.PointSpace
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.PhotoPlace
import com.mertcan.colorcanyy.ui.editor.ellipse
import com.mertcan.colorcanyy.ui.editor.line
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val WIDTH = 600
private const val HEIGHT = 400

/** A finger and a drawing cannot wait for the engine: what the app reckons for them must be what the engine says. */
@RunWith(AndroidJUnit4::class)
class PhotoFrameTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "frame-test").apply {
        deleteRecursively()
        mkdirs()
    }
    private val engine = Editor.open(dir.path, (4L shl 30).toULong())
    private val random = Random(5)

    @After
    fun close() {
        engine.close()
        dir.deleteRecursively()
    }

    private fun import(name: String, bytes: ByteArray) = File(dir, name).apply { writeBytes(bytes) }.let { engine.importPhoto(it.path).photo.id }

    private fun png(width: Int = WIDTH, height: Int = HEIGHT, color: (x: Int, y: Int) -> Int) = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { for (x in 0 until width) for (y in 0 until height) setPixel(x, y, color(x, y)) }
            .compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    /** Photos that are not where their crop alone says, each with what a finger can do to them. */
    private fun bent() = sequence {
        val raw = import("lens.dng", dng(WIDTH, HEIGHT, bend = -0.12))
        // what is straightened here would end beside the photo: the engine shows a little less of it
        val narrower = import("narrower.dng", dng(WIDTH, HEIGHT, bend = 0.1))
        val barrel = import("barrel.png", png { _, _ -> Color.GRAY })
        engine.execute(barrel, "develop.set", """{"control": "optics.distortion", "value": 50}""")
        for ((name, id) in listOf("raw" to raw, "narrower" to narrower, "barrel" to barrel)) {
            yield(name to id)
            engine.setCrop(id, Crop(CropRect(0.1, 0.05, 0.55, 0.6), angle = 7.0), CropEdit.Frame)
            engine.rotate(id, left = false)
            engine.flip(id, horizontally = true)
            yield("$name, cropped" to id)
        }
    }

    private fun points(from: Double, to: Double) = List(200) { ImagePoint(random.nextDouble(from, to), random.nextDouble(from, to)) }

    private fun assertNear(message: String, expected: ImagePoint, actual: PhotoPoint?, by: Double) =
        assertTrue("$message: $expected came as $actual", actual != null && abs(expected.x - actual.x) < by && abs(expected.y - actual.y) < by)

    private fun check(message: String, id: ULong, space: PointSpace, frame: PhotoFrame, shown: List<ImagePoint>, by: Double) {
        val onPhoto = engine.toPhoto(id, shown, space)
        for ((at, point) in shown.zip(onPhoto)) assertNear("$message, to the photo", point, frame.onPhoto(at.x, at.y), by)
        for ((point, at) in onPhoto.zip(engine.toScreen(id, onPhoto, space))) assertNear("$message, to the screen", at!!, frame.onShown(PhotoPoint(point.x, point.y)), by)
    }

    @Test
    fun withoutALensTheCropSaysWhatTheEngineSays() {
        val id = import("photo.png", png { _, _ -> Color.GRAY })
        for (round in 0 until 12) {
            val angle = random.nextInt(-300, 301) / 10.0
            val rect = random.nextDouble(0.3, 0.45).let { CropRect(it, it + 0.02, it + 0.17, it + 0.1) }
            engine.setCrop(id, Crop(rect, angle, turned = engine.frame(id, PointSpace.MASK).crop.turned), CropEdit.Frame)
            if (round % 2 == 1) engine.flip(id, horizontally = round % 4 == 1)
            if (round % 3 == 2) engine.rotate(id, left = round % 2 == 0)
            for (space in PointSpace.entries) {
                val frame = engine.frame(id, space)
                assertFalse("$round: ${frame.crop}", frame.isBent)
                check("$round, $space: ${frame.crop}", id, space, frame, points(-1.0, 2.0), 1e-6)
            }
        }
    }

    @Test
    fun aBentPhotoIsWhereTheEngineSaysToo() {
        for ((name, id) in bent()) for (space in PointSpace.entries) {
            val frame = engine.frame(id, space)
            assertTrue(name, space == PointSpace.MASK || !frame.isBent)
            if (space == PointSpace.MASK) {
                assertTrue(name, frame.isBent)
                val wrong = points(0.0, 1.0).maxOf { at -> frame.crop.onPhoto(at.x, at.y, frame.size).first.let { abs(it - engine.toPhoto(id, listOf(at), space)[0].x) } }
                assertTrue("$name: it is bent too little to be seen, $wrong", wrong > 0.01)
            }
            // a third of a pixel on a phone
            check("$name, $space", id, space, frame, points(0.0, 1.0), 3e-4)
            // a finger that has left the photo does not have to be that exact
            check("$name, $space, beside", id, space, frame, points(-0.12, 1.12), 2e-3)
        }
    }

    /** A photo from another program can come with this. Its empty edges reach far away: the table is not for them. */
    @Test
    fun aPhotoInAStrongPerspectiveIsWhereTheEngineSaysToo() {
        val id = import("tall.png", png(HEIGHT, WIDTH) { _, _ -> Color.GRAY })
        for ((control, value) in listOf("vertical" to -80, "horizontal" to -80, "scale" to 50)) engine.execute(id, "develop.set", """{"control": "geometry.$control", "value": $value}""")
        val frame = engine.frame(id, PointSpace.MASK)
        assertTrue(frame.isBent)
        val shown = points(0.0, 1.0)
        val onPhoto = engine.toPhoto(id, shown, PointSpace.MASK)
        val seen = shown.zip(onPhoto).filter { (_, point) -> point.x in 0.0..1.0 && point.y in 0.0..1.0 }
        assertTrue("${seen.size}", seen.size > 20)
        for ((at, point) in seen) assertNear("$point, to the screen", at, frame.onShown(PhotoPoint(point.x, point.y)), 1e-3)
    }

    /** The engine takes a place that the correction does not reach for another one, which can be across the photo. */
    @Test
    fun aStrokeThatLeavesABentPhotoDoesNotComeBackAcrossIt() {
        for (bend in listOf(-0.12, -0.2)) {
            val id = import("far$bend.dng", dng(WIDTH, HEIGHT, bend))
            val frame = engine.frame(id, PointSpace.MASK)
            val image = look(id)
            val screen = Size(image.width.toFloat(), image.height.toFloat())
            val place = PhotoPlace(Rect(Offset.Zero, screen), frame, screen)
            for (x in listOf(-3, -1, 1, 2, 3, 5, 8, 9, 11, 14)) {
                val across = x / 10f * image.width
                // down over the panel, as far as a finger can go, and back
                val strokes = listOf(1.2f, 1.5f, 1.7f, 1.9f, 2.2f).map { y ->
                    BrushStroke(listOf(0.5f, 0.9f, y, 0.9f).map { place.inReach(Offset(across, it * image.height)) }, 0.02, 0.0, 100.0)
                }
                engine.addMask(id, MaskKind.Brush, Painted(strokes))
                val red = red(id, 1u)
                val columns = (0 until image.width).filter { column -> (0 until image.height step 3).any { red(column, it) } }
                // beside the photo the way back can be a little askew
                val radius = 0.02 * place.scale + 20
                val wrong = columns.filter { abs(it - across.coerceIn(0f, image.width - 1f)) > radius }
                assertTrue("$bend, $x: $across, red from ${wrong.firstOrNull()} to ${wrong.lastOrNull()}", wrong.isEmpty())
                assertTrue("$bend, $x: nothing painted", x !in 0..10 || columns.isNotEmpty())
                engine.execute(id, "mask.delete", """{"id": 1}""")
            }
        }
    }

    /** With a correction as strong as this the corners of the photo are nowhere on the screen. */
    @Test
    fun whatHasNoPlaceOnTheScreenHasNoneInTheTable() {
        val id = import("strong.dng", dng(WIDTH, HEIGHT, bend = -0.45))
        val frame = engine.frame(id, PointSpace.MASK)
        for (corner in listOf(ImagePoint(0.0, 0.0), ImagePoint(1.0, 1.0))) {
            assertNull("the engine has a place for it: this checks nothing", engine.toScreen(id, listOf(corner), PointSpace.MASK).single())
            assertNull(frame.onShown(PhotoPoint(corner.x, corner.y)))
        }
        val screen = Size(900f, 600f)
        val place = PhotoPlace(Rect(Offset.Zero, screen), frame, screen)
        val across = listOf(PhotoPoint(0.0, 0.0), PhotoPoint(1.0, 1.0))
        assertNotNull(place.toScreen(PhotoPoint(0.5, 0.5)))
        assertTrue("what has a place is drawn", place.onScreen(across).getBounds().width > 500)
        assertTrue(place.distance(across, Offset(450f, 300f)) < 2)
        assertEquals("nowhere near", Float.MAX_VALUE, place.distance(listOf(across[0]), Offset(450f, 300f)))
        assertFalse(place.onScreen(ellipse(across[0], 0.5, 0.3, 20.0, frame.size)).isEmpty)
    }

    private fun look(id: ULong, overlay: UInt? = null) = engine.renderPreview(PreviewRequest(id, 600u, 600u, false, maskOverlay = overlay)).toBitmap()

    /** Where the overlay is: the mask with this number, on the photo as it is shown. */
    private fun red(id: ULong, mask: UInt): (Int, Int) -> Boolean {
        val (without, with) = look(id) to look(id, mask)
        return { x, y -> x in 0 until with.width && y in 0 until with.height && Color.red(with.getPixel(x, y)) - Color.red(without.getPixel(x, y)) > 25 }
    }

    /** What is drawn on the photo and what the engine makes of it lie on each other. */
    @Test
    fun theMarksOfAMaskLieOnABentPhotoWhereTheMaskDoes() {
        for ((name, id) in bent()) {
            val frame = engine.frame(id, PointSpace.MASK)
            val image = look(id)
            val screen = Size(image.width.toFloat(), image.height.toFloat())
            val place = PhotoPlace(Rect(Offset.Zero, screen), frame, screen)

            val mask = RadialGradient(frame.onPhoto(0.25, 0.72), 0.06, 0.04, 30.0, 0.0)
            engine.addMask(id, MaskKind.Radial, mask)
            val inside = red(id, 1u)
            val drawn = RectF().also { place.onScreen(ellipse(mask.center, mask.rx, mask.ry, mask.angle, frame.size)).asAndroidPath().computeBounds(it, true) }
            val (across, down) = (0 until image.width).filter { x -> (0 until image.height).any { inside(x, it) } } to (0 until image.height).filter { y -> (0 until image.width).any { inside(it, y) } }
            for ((edge, at) in listOf(drawn.left to across.first(), drawn.right to across.last() + 1, drawn.top to down.first(), drawn.bottom to down.last() + 1)) {
                assertEquals("$name: $drawn, ${across.first()}..${across.last()} ${down.first()}..${down.last()}", at.toFloat(), edge, 2.5f)
            }

            // from side to side
            val stroke = BrushStroke(listOf(frame.onPhoto(0.04, 0.06), frame.onPhoto(0.96, 0.1)), 0.015, 0.0, 100.0)
            engine.addMask(id, MaskKind.Brush, Painted(listOf(stroke)))
            val painted = red(id, 2u)
            val radius = stroke.size.toFloat() * place.scale
            val path = PathMeasure(place.onScreen(line(stroke.points, frame), stroke.points, radius).asAndroidPath(), false)
            assertTrue("$name: ${path.length}", path.length > image.width * 0.85)
            val (at, way) = FloatArray(2) to FloatArray(2)
            for (part in 1..19) {
                path.getPosTan(path.length * part / 20, at, way)
                fun beside(by: Float) = painted((at[0] - way[1] * by).toInt(), (at[1] + way[0] * by).toInt())
                assertTrue("$name, $part: ${at.toList()}, $radius", beside(0f) && beside(radius * 0.6f) && beside(-radius * 0.6f))
                assertFalse("$name, $part: ${at.toList()}, $radius", beside(radius * 1.6f) || beside(-radius * 1.6f))
            }
            engine.execute(id, "mask.delete", """{"id": 2}""")
            engine.execute(id, "mask.delete", """{"id": 1}""")
        }
    }

    @Test
    fun theEyedropperIsWhereItIsPutOnABentPhoto() {
        // narrow stripes: a place beside the right one is of the other color
        fun warm(x: Int) = x / 12 % 2 == 0
        val barrel = import("stripes.png", png { x, _ -> if (warm(x)) Color.rgb(150, 130, 112) else Color.rgb(112, 130, 150) })
        engine.execute(barrel, "develop.set", """{"control": "optics.distortion", "value": 60}""")
        // by what its file says about the lens, with nothing set
        val raw = import("stripes.dng", dng(WIDTH, HEIGHT, bend = -0.12) { x, _ -> if (warm(x)) listOf(1.3, 1.0, 0.75) else listOf(0.75, 1.0, 1.3) })
        assertTrue("nothing is bent", engine.frame(raw, PointSpace.MASK).isBent)
        fun grey(color: Int) = listOf(Color.red(color), Color.green(color), Color.blue(color)).let { it.max() - it.min() }
        fun check(name: String, id: ULong) {
            val before = look(id)
            val y = before.height / 5
            // the middle of the widest run of one color near each side
            fun isWarm(x: Int) = before.getPixel(x, y).let { Color.red(it) > Color.blue(it) + 20 }
            for (side in listOf(20..100, before.width - 100..before.width - 20)) {
                val x = side.filter { (it - 4..it + 4).all(::isWarm) }.let { it[it.size / 2] }
                engine.pickNeutral(id, (x + 0.5) / before.width, (y + 0.5) / before.height)
                assertTrue("$name, $x: ${Integer.toHexString(look(id).getPixel(x, y))}", grey(look(id).getPixel(x, y)) <= 8)
                engine.execute(id, "history.previous", "{}")
            }
        }
        check("barrel", barrel)
        check("raw", raw)
        engine.setCrop(raw, Crop(CropRect(0.03, 0.1, 0.9, 0.95)), CropEdit.Frame)
        engine.flip(raw, horizontally = true)
        check("raw, cropped", raw)
    }
}
