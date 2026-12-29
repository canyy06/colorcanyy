package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.data.BRUSH_FEATHER
import com.mertcan.colorcanyy.data.BRUSH_FLOW
import com.mertcan.colorcanyy.data.BRUSH_SIZE
import com.mertcan.colorcanyy.data.BrushStroke
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.LinearGradient
import com.mertcan.colorcanyy.data.MASK_FEATHER
import com.mertcan.colorcanyy.data.MaskKind
import com.mertcan.colorcanyy.data.MaskOp
import com.mertcan.colorcanyy.data.MaskShape
import com.mertcan.colorcanyy.data.OtherShape
import com.mertcan.colorcanyy.data.Painted
import com.mertcan.colorcanyy.data.PhotoFrame
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.PhotoSize
import com.mertcan.colorcanyy.data.RadialGradient
import com.mertcan.colorcanyy.data.addMask
import com.mertcan.colorcanyy.data.addPart
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.masks
import com.mertcan.colorcanyy.data.newShape
import com.mertcan.colorcanyy.data.rotate
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ImagePoint
import com.mertcan.colorcanyy.engine.PointSpace
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.FEATHER_HANDLE
import com.mertcan.colorcanyy.ui.editor.PhotoPlace
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.editor.TURN_HANDLE
import com.mertcan.colorcanyy.ui.editor.handles
import com.mertcan.colorcanyy.ui.editor.middle
import com.mertcan.colorcanyy.ui.editor.point
import com.mertcan.colorcanyy.ui.editor.resized
import com.mertcan.colorcanyy.ui.editor.shifted
import com.mertcan.colorcanyy.ui.editor.turnHandle
import com.mertcan.colorcanyy.ui.editor.turned
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.settings.PanelSize
import com.mertcan.colorcanyy.ui.settings.Settings
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val WIDTH = 900
private const val HEIGHT = 600

/** A mask lies where its marks on the screen say, whatever was done to the photo before. */
@RunWith(AndroidJUnit4::class)
class MaskTest : EditorOnScreen() {
    private fun grey(width: Int = WIDTH, height: Int = HEIGHT) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(110, 110, 110)) }

    private val masks get() = viewModel.state.value.masks
    private fun engineMasks() = engine.masks(id).all
    private inline fun <reified T : MaskShape> shape() = masks.shape as T

    /** What shows is what the engine has. */
    private fun awaitMasks(count: Int) = Screen.awaitThat("$count masks, there are ${engineMasks()}, shown $masks") { masks.all.takeIf { it.size == count && engineMasks() == it } }

    private fun awaitPlaced() = Screen.awaitThat("masks that can be changed") { true.takeIf { masks.placed } }

    /** The button, then the kind in its list. */
    private fun add(kind: String) {
        val count = masks.all.size
        Screen.click("Add mask")
        choose(kind)
        awaitMasks(count + 1)
        awaitPlaced()
    }

    /** In the open menu: the panel can have the same words. */
    private fun choose(kind: String) = Screen.awaitThat("$kind in the menu") { if (Screen.find("Back") == null) Screen.find(kind)?.click()?.takeIf { it } else null }

    private fun change(action: () -> Unit) = instrumentation.runOnMainSync(action)

    /** The photo is on the screen as it is now, with nothing on its way. */
    private fun awaitImage(what: String, condition: (Bitmap) -> Boolean) =
        Screen.awaitThat(what) { viewModel.state.value.run { image?.takeIf { !loading && condition(it) } } }

    /** How light the photo shows at this part of its width and height. */
    private fun Bitmap.light(x: Double, y: Double) = Color.green(getPixel((x * (width - 1)).toInt(), (y * (height - 1)).toInt()))

    private fun canvas(help: String) = Screen.await(help)

    private fun act(help: String, action: String) = Screen.awaitThat(action) { Screen.find(help)?.act(action)?.takeIf { it } }

    /** On the screen, where this point of the whole photo shows. */
    private fun onScreen(point: PhotoPoint, help: String): PointF {
        val photo = photoIn(help)
        val at = masks.frame.onShown(point)!!
        return PointF(photo.left + at.x.toFloat() * photo.width(), photo.top + at.y.toFloat() * photo.height())
    }

    private fun drag(from: PointF, dx: Float, dy: Float) = Screen.Finger(from.x, from.y).apply { move(dx, dy) }.lift()

    private val linearHelp = context.getString(R.string.mask_linear_help)
    private val radialHelp = context.getString(R.string.mask_radial_help)
    private val brushHelp = context.getString(R.string.mask_brush_help)

    @Test
    fun theEngineKeepsAShapeAsItWasMade() {
        open(Section.MaskShape, grey())
        // the last stroke has what only another app could have given it
        val strokes = listOf(
            BrushStroke(listOf(PhotoPoint(0.2, 0.3), PhotoPoint(-0.1, 0.4)), 0.05, 40.0, 80.0),
            BrushStroke(listOf(PhotoPoint(0.5, 0.5)), 0.1, 0.0, 100.0, erase = true, density = 70.0, autoMask = true, pressure = listOf(0.5)),
        )
        for (shape in listOf(LinearGradient(PhotoPoint(0.2, 0.3), PhotoPoint(1.2, 0.7)), RadialGradient(PhotoPoint(0.3, 0.6), 0.2, 0.1, 33.0, 70.0, invert = true), Painted(strokes))) {
            engine.addMask(id, shape.kind!!, shape)
            assertEquals(shape, engineMasks().last().parts.single().shape)
            assertNull("the engine's own name", engineMasks().last().name)
        }
        assertEquals("each is one step", engineMasks().size, steps())
    }

    @Test
    fun aShapeIsMovedMadeLargerAndTurnedAroundItsMiddle() {
        val size = PhotoSize(900.0, 600.0)
        for (shape in listOf(LinearGradient(PhotoPoint(0.4, 0.2), PhotoPoint(0.6, 0.6)), RadialGradient(PhotoPoint(0.4, 0.4), 0.2, 0.1, 10.0, 50.0))) {
            val middle = shape.middle(size)
            for (other in listOf(shape.resized(1.5f, size)!!, shape.turned(40f, size)!!)) assertTrue("$other", (other.middle(size) - middle).getDistance() < 1e-5f)
            val back = shape.turned(40f, size)!!.turned(-40f, size)!!.resized(2f, size)!!.resized(0.5f, size)!!
            assertTrue("$back", (back.middle(size) - middle).getDistance() < 1e-5f)
            // the photo ends at 1 and at two thirds of that
            val moved = shape.shifted(Offset(5f, 5f), size).middle(size)
            assertTrue("$moved", (moved - Offset(1f, 2 / 3f)).getDistance() < 1e-5f)
            assertNull("too small to be held", shape.resized(0.001f, size))
        }
    }

    @Test
    fun aGradientIsThereAtOnceAndIsOneStep() {
        open(Section.MaskShape, grey())
        Screen.await("No masks yet. Add one to adjust part of the photo.")
        assertNull("nothing to adjust yet", Screen.find("Adjust"))
        add("Linear gradient")
        awaitSteps(1)
        Screen.awaitThat("the new one chosen") { true.takeIf { Screen.find("Mask 1, Linear gradient")?.control()?.run { checked || selected } == true } }
        canvas(linearHelp)
        awaitButton("Undo").click()
        awaitMasks(0)
        Screen.await("No masks yet. Add one to adjust part of the photo.")
    }

    @Test
    fun itsSlidersChangeOnlyItsPart() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        val before = awaitImage("the photo") { true }.light(0.5, 0.1)
        Screen.click("Adjust")
        Screen.await("Exposure, Light")
        change { for (step in 1..40) viewModel.drag("mask.exposure", step * 0.05) }
        change { viewModel.endDrag("mask.exposure") }
        awaitImage("a lighter upper part") { it.light(0.5, 0.05) > before + 40 && it.light(0.5, 0.95) in before - 3..before + 3 }
        Screen.awaitThat("the value in the engine") { true.takeIf { engineMasks().single().adjust == mapOf("mask.exposure" to 2.0) && steps() == 2 } }
        awaitButton("Undo").click()
        awaitImage("the photo as it was") { it.light(0.5, 0.05) in before - 3..before + 3 }
        assertEquals(0.0, viewModel.state.value.controls.getValue("mask.exposure").value, 0.0)
        // the photo's own sliders are others
        assertEquals(0.0, value("light.exposure"), 0.0)
    }

    /** How much redder than the grey it is the photo shows here. */
    private fun Bitmap.red(x: Double, y: Double) = getPixel((x * (width - 1)).toInt(), (y * (height - 1)).toInt()).let { Color.red(it) - Color.green(it) }

    @Test
    fun theChosenMaskShowsInRedUntilTheToolIsLeft() {
        open(Section.MaskShape, grey(2400, 1600)) {
            engine.addMask(id, MaskKind.Radial, RadialGradient(PhotoPoint(0.25, 0.5), 0.1, 0.1, 0.0, 0.0))
            engine.addMask(id, MaskKind.Radial, RadialGradient(PhotoPoint(0.75, 0.5), 0.1, 0.1, 0.0, 0.0))
        }
        fun awaitRed(left: Boolean, right: Boolean) = awaitImage("red on the left: $left, on the right: $right") {
            (it.red(0.25, 0.5) > 60) == left && (it.red(0.75, 0.5) > 60) == right && it.red(0.5, 0.5) < 10
        }
        // Android can have it as it was for a moment
        fun awaitButton(on: Boolean) = Screen.awaitThat("the button, on: $on") { Screen.find("Show mask")?.control()?.takeIf { it.checked == on } }
        awaitMasks(2)
        awaitButton(on = false)
        awaitRed(left = false, right = false)
        val steps = steps()
        Screen.click("Show mask")
        awaitRed(left = false, right = true)
        awaitButton(on = true)
        Screen.click("Mask 1, Radial gradient")
        awaitRed(left = true, right = false)

        // it goes with the slider, and with what is done to it
        change { assertTrue(viewModel.moveShape(shape<RadialGradient>().copy(center = PhotoPoint(0.75, 0.5)))) }
        awaitRed(left = false, right = true)
        change { viewModel.endShape() }
        awaitButton("Undo").click()
        awaitRed(left = true, right = false)
        change { viewModel.deleteMask() }
        awaitRed(left = false, right = true)
        awaitButton("Undo").click()
        awaitMasks(2)

        // closer, and never on the photo before its edits
        Screen.click("Mask 1, Radial gradient")
        awaitRed(left = true, right = false)
        zoom(radialHelp, closer = true)
        val detail = Screen.awaitThat("its detail") { viewModel.state.value.detail }
        val at = (0.42 - detail.left) / (detail.right - detail.left) // five times closer it can begin just after 0.4
        assertTrue("${detail.left}..${detail.right}", at in 0.0..1.0)
        change { viewModel.moveShape(shape<RadialGradient>().copy(center = PhotoPoint(0.4, 0.5))) }
        change { viewModel.endShape() }
        Screen.awaitThat("red in the detail") { viewModel.state.value.detail?.image?.takeIf { it.red(at, 0.5) > 60 && it.red(1.0, 0.5) < 10 } }
        change { viewModel.compare(true) }
        val before = Screen.awaitThat("the photo before") { viewModel.state.value.run { detailBefore?.takeIf { before != null } } }
        assertTrue(before.image.red(at, 0.5) < 10 && viewModel.state.value.before!!.image.red(0.42, 0.5) < 10)
        change { viewModel.compare(false) }

        change { sections = listOf(Section.Light) }
        awaitImage("no red without the tool") { it.red(0.4, 0.5) < 10 }
        change { sections = listOf(Section.MaskShape) }
        awaitButton(on = false)
        awaitImage("and nothing red") { it.red(0.4, 0.5) < 10 }
        assertEquals("to look is no edit", steps + 1, steps())
    }

    @Test
    fun itsLinesGoWithTheFinger() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        val (start, end) = shape<LinearGradient>()
        val height = photoIn(linearHelp).height()
        // on the line, far from its dot
        drag(onScreen(PhotoPoint(0.2, end.y), linearHelp), 0f, height * 0.2f)
        Screen.awaitThat("the end lower: ${engineMasks()}") { true.takeIf { steps() == 2 } }
        awaitMasks(1)
        shape<LinearGradient>().let {
            assertEquals(start, it.start)
            assertEquals(end.y + 0.2, it.end.y, 0.01)
        }
        // beside the lines all of it goes along
        drag(onScreen(PhotoPoint(0.7, 0.95), linearHelp), 0f, -height * 0.1f)
        Screen.awaitThat("all of it higher") { true.takeIf { steps() == 3 } }
        awaitMasks(1)
        shape<LinearGradient>().let {
            assertEquals(start.y - 0.1, it.start.y, 0.01)
            assertEquals(end.y + 0.1, it.end.y, 0.01)
        }
    }

    @Test
    fun itLiesAsItLooksOnACroppedTurnedAndMirroredPhoto() {
        open(Section.MaskShape, grey()) {
            engine.rotate(id, left = true)
            engine.setCrop(id, Crop(CropRect(0.15, 0.2, 0.9, 0.85), angle = 14.0, turned = true), CropEdit.Frame)
            engine.flip(id, horizontally = true)
        }
        add("Linear gradient")
        val before = awaitImage("the photo") { true }.light(0.5, 0.5)
        change { viewModel.set("mask.exposure", 2.0) }
        awaitImage("it is light above and as it was below") { it.light(0.5, 0.1) > before + 40 && it.light(0.5, 0.9) in before - 3..before + 3 }
        val (_, end) = shape<LinearGradient>()
        val photo = photoIn(linearHelp)
        val at = onScreen(end, linearHelp)
        assertEquals("the end shows in the middle, ${at.x} in $photo", photo.centerX(), at.x, 3f)
        drag(at, photo.width() * 0.2f, photo.height() * 0.1f)
        Screen.awaitThat("another end") { true.takeIf { steps() == 6 } }
        awaitMasks(1)
        onScreen(shape<LinearGradient>().end, linearHelp).let {
            assertEquals(at.x + photo.width() * 0.2f, it.x, 3f)
            assertEquals(at.y + photo.height() * 0.1f, it.y, 3f)
        }
    }

    /** On the screen, in the order of its handles, the one that turns it last. */
    private fun radialHandles(): List<PointF> {
        val density = context.resources.displayMetrics.density
        val size = masks.frame.size
        val place = photoIn(radialHelp).let { PhotoPlace(Rect(it.left, it.top, it.right, it.bottom), masks.frame, Size(it.width(), it.height())) }
        val shape = shape<RadialGradient>()
        // all of the photo is on the screen, and with it this side
        return shape.handles(size, shape.turnHandle(0, 40 * density / place.scale, size)).map { handle -> place.onScreen(handle.at)!!.let { PointF(it.x, it.y) } }
    }

    @Test
    fun anEllipseIsWhereItsEdgeShows() {
        open(Section.MaskShape, grey()) {
            engine.rotate(id, left = false)
            engine.setCrop(id, Crop(CropRect(0.1, 0.2, 0.9, 0.8), angle = -11.0, turned = true), CropEdit.Frame)
            engine.flip(id, horizontally = true)
        }
        add("Radial gradient")
        val before = awaitImage("the photo") { true }.light(0.5, 0.5)
        shape<RadialGradient>().let { shape ->
            val photo = photoIn(radialHelp)
            val (right, below, left) = radialHandles()
            assertEquals("it is upright: $right, $left", right.y, left.y, 2f)
            assertEquals("and in the middle", photo.centerX(), (right.x + left.x) / 2, 2f)
            assertEquals("as large on both ways", (below.y - photo.centerY()) / photo.height(), abs(right.x - photo.centerX()) / photo.width(), 0.01f)
            change { assertTrue(viewModel.moveShape(shape.copy(angle = shape.angle + 30, rx = shape.rx * 1.3, feather = 0.0))) }
            change { viewModel.endShape() }
        }
        change { viewModel.set("mask.exposure", 2.0) }
        Screen.awaitThat("the engine") { true.takeIf { engineMasks() == masks.all && engineMasks()[0].adjust.isNotEmpty() } }
        val photo = photoIn(radialHelp)
        val edge = radialHandles().take(4)
        awaitImage("it is light within each point of the edge, and not outside of it") { image ->
            edge.all { at ->
                fun light(part: Float) = image.light(0.5 + (at.x - photo.centerX()) * part / photo.width(), 0.5 + (at.y - photo.centerY()) * part / photo.height())
                light(0.94f) > before + 40 && light(1.06f) in before - 3..before + 3
            }
        }
    }

    @Test
    fun thePointsOfAnEllipseGoWithTheFinger() {
        open(Section.MaskShape, grey()) { engine.setCrop(id, Crop(CropRect(0.1, 0.1, 0.9, 0.9), angle = 9.0), CropEdit.Frame) }
        add("Radial gradient")
        val first = shape<RadialGradient>()
        var steps = steps()
        fun pull(index: Int, dx: Float, dy: Float): RadialGradient {
            val at = radialHandles()[index]
            drag(at, dx, dy)
            steps++
            Screen.awaitThat("step $steps") { true.takeIf { steps() == steps } }
            awaitMasks(1)
            val now = radialHandles()[index]
            assertEquals("handle $index went with the finger", at.x + dx, now.x, 4f)
            assertEquals("handle $index went with the finger", at.y + dy, now.y, 4f)
            return shape()
        }
        val wider = pull(0, 60f, 0f)
        assertEquals(first.copy(rx = wider.rx), wider)
        assertTrue(wider.rx > first.rx)
        val taller = pull(3, 0f, -40f)
        assertEquals(wider.copy(ry = taller.ry), taller)
        // on a circle around the middle, by a sixth of it
        val (at, middle) = radialHandles()[TURN_HANDLE] to photoIn(radialHelp).run { PointF(centerX(), centerY()) }
        val distance = at.x - middle.x
        val turned = pull(TURN_HANDLE, distance * (0.5f - 1), distance * sqrt(0.75f))
        assertEquals(taller.copy(angle = turned.angle), turned)
        assertEquals(60.0, turned.angle - taller.angle, 1.0)
        val softer = radialHandles()[FEATHER_HANDLE].let { from ->
            drag(from, (middle.x - from.x) / 2, (middle.y - from.y) / 2)
            Screen.awaitThat("a softer edge") { shape<RadialGradient>().takeIf { steps() == steps + 1 } }
        }
        assertEquals("half way to the middle from 50", 75.0, softer.feather, 1.0)
        assertEquals(turned.copy(feather = softer.feather), softer)
        awaitMasks(1)
        steps++
        // beside its points all of it goes along
        val center = onScreen(softer.center, radialHelp)
        drag(PointF(center.x, center.y), 50f, 30f)
        Screen.awaitThat("all of it") { true.takeIf { steps() == steps + 1 } }
        awaitMasks(1)
        onScreen(shape<RadialGradient>().center, radialHelp).let {
            assertEquals(center.x + 50, it.x, 3f)
            assertEquals(center.y + 30, it.y, 3f)
        }
    }

    @Test
    fun theFeatherOfAnEllipseIsASliderToo() {
        open(Section.MaskShape, grey())
        add("Radial gradient")
        Screen.await("Feather")
        val before = shape<RadialGradient>()
        change { for (value in 51..80) viewModel.drag(MASK_FEATHER, value.toDouble()) }
        change { viewModel.endDrag(MASK_FEATHER) }
        Screen.awaitThat("one step") { true.takeIf { steps() == 2 && engineMasks().single().parts.single().shape == before.copy(feather = 80.0) } }
        awaitMasks(1)
        assertEquals(before.copy(feather = 80.0), shape<RadialGradient>())
        change { viewModel.reset(MASK_FEATHER) }
        Screen.awaitThat("as it came") { true.takeIf { engineMasks().single().parts.single().shape == before } }
        add("Linear gradient")
        Screen.awaitThat("no slider for lines") { true.takeIf { Screen.find("Feather") == null } }
    }

    private fun strokes() = shape<Painted>().strokes

    private fun awaitSteps(count: Int) = Screen.awaitThat("$count steps") { true.takeIf { steps() == count } }.also { awaitMasks(1) }

    @Test
    fun aBrushPaintsUnderTheFingerAndErases() {
        open(Section.MaskShape, grey()) {
            engine.rotate(id, left = true)
            engine.setCrop(id, Crop(CropRect(0.1, 0.15, 0.95, 0.9), angle = 12.0, turned = true), CropEdit.Frame)
            engine.flip(id, horizontally = false)
        }
        val start = steps()
        add("Brush")
        val before = awaitImage("the photo") { true }.light(0.5, 0.5)
        change { viewModel.set("mask.exposure", 2.0) }
        awaitSteps(start + 2)
        val photo = photoIn(brushHelp)
        fun at(x: Float, y: Float) = PointF(photo.left + photo.width() * x, photo.top + photo.height() * y)
        assertNull("nothing to erase yet", Screen.find("Eraser"))
        // from the upper left down
        drag(at(0.3f, 0.2f), 0f, photo.height() * 0.5f)
        awaitSteps(start + 3)
        assertEquals(1, strokes().size)
        val same = before - 3..before + 3
        awaitImage("it is light where the finger was, and nowhere else") { image ->
            listOf(0.2, 0.45, 0.7).all { image.light(0.3, it) > before + 40 } && listOf(0.7 to 0.2, 0.7 to 0.45, 0.3 to 0.93, 0.03 to 0.45).all { (x, y) -> image.light(x, y) in same }
        }
        // a tap is a dab
        at(0.75f, 0.75f).let { Screen.tap(it.x.toInt(), it.y.toInt()) }
        awaitSteps(start + 4)
        awaitImage("a dab") { it.light(0.75, 0.75) > before + 40 && it.light(0.3, 0.45) > before + 40 }
        Screen.click("Eraser")
        Screen.awaitThat("the eraser") { true.takeIf { masks.erases } }
        drag(at(0.1f, 0.45f), photo.width() * 0.4f, 0f)
        awaitSteps(start + 5)
        assertEquals(listOf(false, false, true), strokes().map { it.erase })
        awaitImage("only the middle is gone") { it.light(0.3, 0.45) in same && it.light(0.3, 0.2) > before + 40 && it.light(0.75, 0.75) > before + 40 }
        Screen.click("More options")
        Screen.click("History")
        for (name in listOf("Brush", "Brush stroke", "Eraser")) Screen.await(name)
    }

    @Test
    fun aSecondFingerZoomsAndPaintsNothing() {
        open(Section.MaskShape, grey())
        add("Brush")
        val photo = photoIn(brushHelp)
        val at = PointF(photo.left + photo.width() * 0.3f, photo.centerY())
        // the first one had begun to paint already
        change { assertTrue(viewModel.moveShape(Painted(listOf(masks.stroke(PhotoPoint(0.5, 0.5)))))) }
        change { viewModel.moveShape(Painted()) }
        change { viewModel.endShape() }
        SystemClock.sleep(300)
        assertEquals("a stroke that was taken back is no step", 1, steps())
        // around this place: it stays where it is
        Screen.TwoFingers(at.x - 40 to at.y, at.x + 40 to at.y).run {
            move(-200f, 200f)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
        assertEquals(emptyList<BrushStroke>(), strokes())
        assertEquals(1, steps())
        Screen.tap(at.x.toInt(), at.y.toInt())
        awaitSteps(2)
        strokes().single().points.single().let {
            assertEquals(0.3, it.x, 0.005)
            assertEquals(0.5, it.y, 0.005)
        }
    }

    @Test
    fun theBrushSlidersAreForTheNextStroke() {
        open(Section.MaskShape, grey())
        add("Brush")
        val photo = photoIn(brushHelp)
        fun dab(x: Float) = Screen.tap((photo.left + photo.width() * x).toInt(), photo.centerY().toInt())
        dab(0.3f)
        awaitSteps(2)
        for (name in listOf("Size", "Feather", "Flow")) Screen.awaitThat(name) { Screen.find(name) ?: null.also { Screen.scroll(forward = true); Screen.lookAgain() } }
        change { for (value in 50..90) viewModel.drag(BRUSH_SIZE, value.toDouble()) }
        change { viewModel.endDrag(BRUSH_SIZE) }
        change { viewModel.set(BRUSH_FEATHER, 10.0) }
        change { viewModel.set(BRUSH_FLOW, 60.0) }
        SystemClock.sleep(300)
        assertEquals("they change nothing that was painted", 2, steps())
        dab(0.7f)
        awaitSteps(3)
        val (first, second) = strokes()
        assertTrue("${first.size}, ${second.size}", second.size > 2 * first.size)
        assertEquals(10.0 to 60.0, second.feather to second.flow)
        assertEquals(50.0 to 100.0, first.feather to first.flow)
    }

    @Test
    fun theKeyboardAndAScreenReaderPaintAtTheCross() {
        open(Section.MaskShape, grey())
        add("Brush")
        act(brushHelp, "Move left")
        Screen.awaitThat("the action") { Screen.nodes().firstOrNull { it.clickLabel == "Paint here" } }.click()
        awaitSteps(2)
        assertEquals(0.45, strokes().single().points.single().x, 0.001)
        instrumentation.setInTouchMode(false)
        Screen.awaitThat("the photo has the focus") {
            true.takeIf { canvas(brushHelp).focused } ?: null.also { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
        }
        repeat(10) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN) }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        awaitSteps(3)
        assertEquals(0.6, strokes()[1].points.single().y, 0.001)
    }

    /** The button of a further shape, then the kind in its list. */
    private fun combine(op: String, kind: String) {
        val count = masks.mask!!.parts.size
        Screen.awaitThat("the button $op") { Screen.find(op) ?: null.also { Screen.scroll(forward = true); Screen.lookAgain() } }
        Screen.click(op)
        choose(kind)
        Screen.awaitThat("another part") { true.takeIf { masks.mask!!.parts.size == count + 1 } }
        awaitMasks(1)
    }

    @Test
    fun aFurtherShapeAddsSubtractsOrIntersects() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        // all of the photo but its lower edge
        change { viewModel.moveShape(LinearGradient(PhotoPoint(0.5, 0.8), PhotoPoint(0.5, 0.9))) }
        change { viewModel.endShape() }
        change { viewModel.set("mask.exposure", 2.0) }
        awaitSteps(3)
        val before = awaitImage("light down to the edge") { it.light(0.5, 0.5) > it.light(0.5, 0.97) + 40 }.light(0.5, 0.97)
        val same = before - 3..before + 3
        combine("Subtract", "Radial gradient")
        awaitSteps(4)
        assertEquals(1, masks.partIndex)
        awaitImage("a hole in the middle") { it.light(0.5, 0.5) in same && it.light(0.1, 0.5) > before + 40 }
        combine("Add", "Brush")
        awaitSteps(5)
        val photo = photoIn(brushHelp)
        Screen.tap(photo.centerX().toInt(), photo.centerY().toInt())
        awaitSteps(6)
        awaitImage("painted in the hole") { it.light(0.5, 0.5) > before + 40 && it.light(0.4, 0.5) in same }
        combine("Intersect", "Linear gradient")
        awaitImage("only the upper half is left") { it.light(0.1, 0.1) > before + 40 && it.light(0.1, 0.7) in same }
        assertEquals(listOf(MaskOp.Add, MaskOp.Subtract, MaskOp.Add, MaskOp.Intersect), engineMasks().single().parts.map { it.op })
        awaitButton("Undo").click()
        Screen.awaitThat("three parts") { true.takeIf { masks.mask?.parts?.size == 3 && masks.partIndex == 2 } }
        Screen.click("More options")
        Screen.click("History")
        for (name in listOf("Masks · Subtract", "Masks · Add")) Screen.await(name)
    }

    @Test
    fun theChosenPartIsTheOneThatChanges() {
        open(Section.MaskShape, grey())
        add("Radial gradient")
        combine("Subtract", "Linear gradient")
        combine("Add", "Radial gradient")
        val before = engineMasks().single().parts
        assertNotNull(Screen.await("Subtract: Linear gradient"))
        // on a narrow screen the first one is out of sight by now
        Screen.awaitThat("the first part") { Screen.find("Radial gradient") ?: null.also { Screen.scrollBack(); Screen.lookAgain() } }
        Screen.click("Radial gradient")
        Screen.awaitThat("the first part") { true.takeIf { masks.partIndex == 0 } }
        change { viewModel.set(MASK_FEATHER, 90.0) }
        awaitSteps(4)
        val first = (before[0].shape as RadialGradient).copy(feather = 90.0)
        assertEquals(listOf(first, before[1].shape, before[2].shape), engineMasks().single().parts.map { it.shape })
        assertEquals(90.0, viewModel.state.value.controls.getValue(MASK_FEATHER).value, 0.0)
        Screen.click("Subtract: Linear gradient")
        Screen.awaitThat("the lines") { Screen.find(linearHelp) }
        act(linearHelp, "Move up")
        awaitSteps(5)
        assertEquals(listOf(true, false, true), engineMasks().single().parts.zip(listOf(first, before[1].shape, before[2].shape)).map { (part, shape) -> part.shape == shape })
    }

    /** A blue sky over a dark ground, and before both of them something bright and colorful in the middle. */
    private fun outside() = grey().apply {
        val canvas = Canvas(this)
        val paint = Paint()
        for (y in 0 until HEIGHT / 2) canvas.drawRect(0f, y.toFloat(), WIDTH.toFloat(), y + 1f, paint.apply { color = Color.rgb(90 + y / 4, 140 + y / 5, 225) })
        canvas.drawRect(0f, HEIGHT / 2f, WIDTH.toFloat(), HEIGHT.toFloat(), paint.apply { color = Color.rgb(70, 75, 60) })
        canvas.drawCircle(WIDTH / 2f, HEIGHT * 0.6f, 110f, paint.apply { color = Color.rgb(210, 60, 40) })
    }

    @Test
    fun theSkyAndTheSubjectAreFound() {
        open(Section.MaskShape, outside())
        fun light(image: Bitmap) = listOf(0.1 to 0.1, 0.9 to 0.1, 0.5 to 0.6, 0.1 to 0.95).map { (x, y) -> image.getPixel((x * (image.width - 1)).toInt(), (y * (image.height - 1)).toInt()) }.map { Color.red(it) + Color.green(it) + Color.blue(it) }
        val before = light(awaitImage("the photo") { true })
        fun darker(image: Bitmap) = light(image).zip(before).map { (now, before) -> now < before - 60 }
        add("Sky")
        // there is nothing to do on the photo: its sliders are open at once
        Screen.await("Exposure, Light")
        change { viewModel.set("mask.exposure", -2.0) }
        awaitImage("a darker sky only") { darker(it) == listOf(true, true, false, false) }
        Screen.click("Shape")
        Screen.await(context.getString(R.string.mask_found_help))
        Screen.click("Delete mask")
        awaitMasks(0)
        add("Subject")
        change { viewModel.set("mask.exposure", -2.0) }
        awaitImage("a darker subject only") { darker(it) == listOf(false, false, true, false) }
        assertEquals(listOf(MaskKind.Subject), engineMasks().single().parts.map { it.shape.kind })
    }

    /** From a preset or another app: it stays as it is, and its sliders work. */
    @Test
    fun aShapeThisAppDoesNotKnowIsKept() {
        open(Section.MaskShape, grey()) { engine.execute(id, "mask.add", """{"kind": "luminanceRange", "lo": 0.0, "hi": 1.0, "name": "Shadows of mine"}""") }
        awaitMasks(1)
        Screen.await("Shadows of mine, Other")
        combine("Subtract", "Radial gradient")
        change { viewModel.set("mask.exposure", 1.0) }
        Screen.awaitThat("the engine") { true.takeIf { engineMasks().single().adjust["mask.exposure"] == 1.0 } }
        assertEquals(listOf(null, MaskKind.Radial), engineMasks().single().parts.map { it.shape.kind })
        val kinds = JSONObject(engine.execute(id, "develop.get", "{}")).getJSONArray("masks").getJSONObject(0).getJSONArray("components")
        assertEquals("luminanceRange", kinds.getJSONObject(0).getJSONObject("shape").getString("kind"))
    }

    /** It rests there while something else takes the shape away that it came down on. */
    @Test
    fun aFingerThatRestsDoesNotGiveItsShapeToAnotherMask() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        add("Radial gradient")
        val before = engineMasks()
        val at = onScreen(PhotoPoint(0.2, 0.9), radialHelp)
        val finger = Screen.Finger(at.x, at.y)
        change { viewModel.selectMask(1) }
        Screen.await(linearHelp)
        finger.move(0f, -80f)
        finger.lift()
        Screen.awaitStill()
        assertEquals(before, engineMasks())
        assertEquals(2, steps())
        drag(at, 0f, -80f)
        Screen.awaitThat("the next finger does") { true.takeIf { steps() == 3 } }
    }

    private fun undoTheStroke() {
        change { viewModel.undo() }
        Screen.awaitThat("no stroke") { true.takeIf { strokes().isEmpty() && masks.placed && viewModel.state.value.canRedo } }
    }

    @Test
    fun aFingerThatRestsDoesNotBringAnUndoneStrokeBack() {
        open(Section.MaskShape, grey())
        add("Brush")
        val from = onScreen(PhotoPoint(0.3, 0.2), brushHelp)
        drag(from, 0f, 200f)
        awaitSteps(2)
        awaitPlaced()
        val finger = Screen.Finger(from.x + 200, from.y)
        undoTheStroke()
        finger.move(0f, 200f)
        finger.lift()
        Screen.awaitStill()
        assertEquals(emptyList<BrushStroke>(), (engineMasks().single().parts.single().shape as Painted).strokes)
        awaitButton("Redo")
    }

    @Test
    fun theEraserIsOffOnceNothingIsLeftToErase() {
        open(Section.MaskShape, grey())
        add("Brush")
        val from = onScreen(PhotoPoint(0.3, 0.2), brushHelp)
        drag(from, 0f, 200f)
        awaitSteps(2)
        Screen.click("Eraser")
        Screen.awaitThat("the eraser") { true.takeIf { masks.erases } }
        undoTheStroke()
        for (count in 1..2) {
            drag(from, 0f, 200f)
            Screen.awaitThat("$count strokes") { true.takeIf { strokes().size == count } }
            awaitPlaced()
        }
        assertEquals(listOf(false, false), strokes().map { it.erase })
    }

    /** The point that makes its edge softer is there too. */
    @Test
    fun aSoftEllipseIsMovedByItsMiddle() {
        open(Section.MaskShape, grey())
        add("Radial gradient")
        change { viewModel.set(MASK_FEATHER, 100.0) }
        awaitSteps(2)
        awaitPlaced()
        val from = onScreen(shape<RadialGradient>().center, radialHelp)
        drag(from, -60f, -40f)
        awaitSteps(3)
        val now = shape<RadialGradient>()
        assertEquals(100.0, now.feather, 0.0)
        onScreen(now.center, radialHelp).let {
            assertEquals(from.x - 60, it.x, 3f)
            assertEquals(from.y - 40, it.y, 3f)
        }
    }

    /** The tool can be open again before the masks have been read: an edit in between would be of the old ones. */
    @Test
    fun aSliderWaitsUntilTheMasksHaveBeenRead() {
        open(Section.MaskAdjust, grey())
        add("Linear gradient")
        change { sections = listOf(Section.Light) }
        Screen.awaitThat("the tool is closed") { true.takeIf { !masks.placed && Screen.find("Add mask") == null } }
        val gate = CompletableDeferred<Unit>()
        edits.add { gate.await() }
        change { sections = listOf(Section.MaskAdjust) }
        Screen.await("Add mask")
        Screen.awaitStill()
        change { viewModel.set("mask.exposure", 2.0) }
        gate.complete(Unit)
        awaitPlaced()
        SystemClock.sleep(500)
        assertEquals(engineMasks().single().adjust["mask.exposure"] ?: 0.0, viewModel.state.value.controls.getValue("mask.exposure").value, 0.0)
    }

    /** Above the buttons for its sections the tool has the list of the masks. */
    @Test
    fun theLowestPanelHasRoomForTwoSliders() {
        open(Section.MaskAdjust, grey())
        add("Linear gradient")
        val exports = ExportViewModel(id, exporter)
        scenario!!.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalSettings provides Settings(panel = PanelSize.Compact)) {
                    ColorCanyyTheme { EditorScreen(viewModel, exports, presets, listOf(Section.MaskAdjust), onSections = {}, onBack = {}) }
                }
            }
        }
        Screen.awaitStill()
        val (first, second) = listOf("Exposure, Light", "Contrast, Light").map { Screen.await(it).bounds }
        // on a low screen the photo keeps its half
        assertTrue("$first, $second", second.height() >= first.height() / 2)
    }

    /** As on the photo without a tool. */
    @Test
    fun anArrowGoesOnToTheNextButtonAtTheEdge() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        Screen.awaitThat("focus") { true.takeIf { canvas(linearHelp).focused } ?: null.also { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) } }
        repeat(14) { canvas(linearHelp).act("Move down") }
        Screen.awaitThat("the edge") { true.takeIf { ", 100% from the top" in canvas(linearHelp).state.orEmpty() } }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        Screen.awaitThat("another focus") { true.takeIf { !canvas(linearHelp).focused } }
    }

    /** What a screen reader did can be heard. */
    @Test
    fun theStateTellsWhatWasDone() {
        open(Section.MaskShape, grey())
        fun state(help: String) = canvas(help).state
        fun changes(help: String, action: () -> Unit) {
            val before = state(help)
            action()
            Screen.awaitThat("another state than $before") { true.takeIf { state(help) != before } }
        }
        add("Radial gradient")
        changes(radialHelp) { act(radialHelp, "Larger") }
        changes(radialHelp) { act(radialHelp, "Turn right") }
        add("Brush")
        changes(brushHelp) { canvas(brushHelp).click() }
    }

    /** It was to zoom, and the first one was only there earlier. */
    @Test
    fun aSecondFingerTakesTheDragOfAShapeBack() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        val before = shape<LinearGradient>()
        val at = onScreen(before.end, linearHelp)
        Screen.TwoFingers(at.x to at.y, at.x + 200 to at.y, nudge = 80f).run {
            move(0f, 200f)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
        assertEquals(before, awaitMasks(1).single().parts.single().shape)
        assertEquals(1, steps())
    }

    /** Smaller than it can be made by hand, it could not be made larger either. */
    @Test
    fun aNewOneOnASmallPieceOfThePhotoIsNotTooSmall() {
        val (crop, seen) = Crop(CropRect(0.35, 0.35, 0.65, 0.65)) to CropRect(0.4375, 0.4375, 0.5625, 0.5625)
        for (kind in listOf(MaskKind.Linear, MaskKind.Radial)) for (size in listOf(PhotoSize(4000.0, 3000.0), PhotoSize(1000.0, 4000.0))) {
            val shape = newShape(kind, PhotoFrame(crop, size), seen)
            assertNotNull("$shape", shape.resized(1.05f, size))
            assertNotNull("$shape", shape.turned(3f, size))
        }
    }

    /** The place at the very edge is on the photo. */
    @Test
    fun aScreenReaderPaintsAtTheEdgeToo() {
        open(Section.MaskShape, grey())
        add("Brush")
        repeat(11) { canvas(brushHelp).act("Move right") }
        repeat(11) { canvas(brushHelp).act("Move down") }
        Screen.awaitThat("the corner") { Screen.nodes().firstOrNull { node -> node.texts.any { it.startsWith("100% from the left, 100% from the top") } } }
        canvas(brushHelp).click()
        awaitSteps(2)
        strokes().single().points.single().let { assertTrue("$it", it.x > 0.99 && it.y > 0.99) }
    }

    /** A line across a photo that is close is so long that Android 9 did not draw it, and neither one of the thickest brush. */
    @Test
    fun theShapesAreDrawnOnAPhotoThatIsClose() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        val photo = photoIn(linearHelp)
        // as close as it comes
        repeat(4) {
            Screen.TwoFingers(photo.centerX() - 60 to photo.centerY(), photo.centerX() + 60 to photo.centerY()).run {
                move(-200f, 200f)
                liftFirst()
                liftSecond()
            }
            SystemClock.sleep(400)
        }
        /** Each has a part of its edge that is level and goes through the middle of the photo, which is in the middle of the screen. */
        fun awaitLine(shape: MaskShape, beside: Float, expected: Boolean = true) {
            change { assertTrue(viewModel.moveShape(shape)) }
            change { viewModel.endShape() }
            awaitMasks(masks.all.size)
            Screen.awaitThat("a white line of $shape: $expected") {
                val screen = instrumentation.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false) ?: return@awaitThat null
                true.takeIf { expected == (-8..8).any { Color.blue(screen.getPixel((photo.centerX() + beside).toInt(), photo.centerY().toInt() + it)) > 230 } }
            }
        }
        val ratio = WIDTH.toDouble() / HEIGHT
        // each is first out of sight: the one before it goes through the same place
        awaitLine(LinearGradient(PhotoPoint(0.5, 0.1), PhotoPoint(0.5, 0.2)), 150f, expected = false)
        awaitLine(LinearGradient(PhotoPoint(0.5, 0.5), PhotoPoint(0.5, 0.9)), 150f)
        add("Radial gradient")
        awaitLine(RadialGradient(PhotoPoint(0.1, 0.1), 0.02, 0.02, 0.0, 50.0), 60f, expected = false)
        awaitLine(RadialGradient(PhotoPoint(0.5, 0.5 + 1.5 * ratio), 1.5, 1.5, 0.0, 50.0), 60f)
        add("Brush")
        for (size in listOf(0.03, 0.25)) {
            awaitLine(Painted(listOf(BrushStroke(listOf(PhotoPoint(0.1, 0.1)), 0.02, 50.0, 100.0))), 150f, expected = false)
            awaitLine(Painted(listOf(BrushStroke(listOf(PhotoPoint(0.01, 0.5 + size * ratio), PhotoPoint(0.99, 0.5 + size * ratio)), size, 50.0, 100.0))), 150f)
        }
    }

    /** The photo comes closer around its middle, or goes away again. */
    private fun zoom(help: String, closer: Boolean) {
        val photo = photoIn(help)
        val (from, by) = if (closer) 60 to 240f else 400 to -360f
        Screen.TwoFingers(photo.centerX() - from to photo.centerY(), photo.centerX() + from to photo.centerY()).run {
            move(-by, by)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
    }

    /** How far the brush reaches is seen before anything is painted. */
    @Test
    fun theBrushShowsHowLargeItIsWhileItsSliderIsHeld() {
        open(Section.MaskShape, grey())
        add("Brush")
        val photo = photoIn(brushHelp)
        val slider = Screen.awaitThat("the slider") { Screen.find("Size") ?: null.also { Screen.scroll(forward = true); Screen.lookAgain() } }
        /** From the middle of the photo to the ring around it. Null when there is none. */
        fun ring(): Float? {
            val screen = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
            val row = (photo.centerX().toInt() until photo.right.toInt()).map { Color.blue(screen.getPixel(it, photo.centerY().toInt())) }
            return row.indices.filter { row[it] > 230 }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        }
        fun awaitRing() = Screen.awaitThat("a ring as large as the brush, ${masks.brush.size}, not ${ring()}") {
            ring()?.takeIf { abs(it - masks.brush.size.toFloat() * photo.width()) < 4 }
        }
        assertNull(ring())
        val finger = Screen.Finger(slider.bounds.centerX().toFloat(), slider.bounds.centerY().toFloat())
        finger.move(80f)
        val small = awaitRing()
        SystemClock.sleep(1500)
        assertNotNull("as long as the finger is there", ring())
        finger.move(60f)
        val large = awaitRing()
        assertTrue("$small, $large", large > small + 10)
        finger.lift()
        Screen.awaitThat("the photo without it") { true.takeIf { ring() == null } }
        assertEquals("nothing was painted", 1, steps())
        // also when no finger does it
        change { viewModel.set(BRUSH_SIZE, 30.0) }
        val far = awaitRing()
        Screen.awaitThat("the photo without it") { true.takeIf { ring() == null } }
        zoom(brushHelp, closer = true)
        change { viewModel.set(BRUSH_SIZE, 29.0) }
        Screen.awaitThat("a larger one on a photo that is closer, than $far") { true.takeIf { (ring() ?: 0f) > 1.5f * far } }
        assertFalse(viewModel.state.value.sizing)
    }

    /** Where a tap paints is known to be right; the photo was somewhere else when the brush was opened. */
    @Test
    fun aStrokeStaysUnderTheFingerAfterAZoom() {
        open(Section.MaskShape, grey())
        add("Brush")
        zoom(brushHelp, closer = true)
        val photo = photoIn(brushHelp)
        val (from, to) = PointF(photo.centerX() - 200, photo.centerY()) to PointF(photo.centerX() + 200, photo.centerY() + 60)
        for (at in listOf(from, to)) Screen.tap(at.x.toInt(), at.y.toInt())
        awaitSteps(3)
        drag(from, to.x - from.x, to.y - from.y)
        awaitSteps(4)
        val (first, last, stroke) = strokes()
        assertTrue("the photo is closer: $first, $last", last.points[0].x - first.points[0].x < 0.25)
        for ((dab, end) in listOf(first to stroke.points.first(), last to stroke.points.last())) {
            assertEquals("${stroke.points}", dab.points[0].x, end.x, 0.01)
            assertEquals("${stroke.points}", dab.points[0].y, end.y, 0.01)
        }
    }

    /** The correction of its lens moves the photo: under the finger is another place of the one the engine paints on. */
    @Test
    fun aStrokeStaysUnderTheFingerOnABentPhoto() {
        openRaw(Section.MaskShape, dng(WIDTH, HEIGHT, bend = -0.12))
        add("Brush")
        assertTrue("nothing is bent", masks.frame.isBent)
        val photo = photoIn(brushHelp)
        fun at(x: Float, y: Float) = PointF(photo.left + photo.width() * x, photo.top + photo.height() * y)
        val (from, to) = (0.1f to 0.15f) to (0.85f to 0.2f)
        drag(at(from.first, from.second), photo.width() * (to.first - from.first), photo.height() * (to.second - from.second))
        awaitSteps(2)
        val points = strokes().single().points
        val shown = engine.toScreen(id, listOf(points.first(), points.last()).map { ImagePoint(it.x, it.y) }, PointSpace.MASK)
        for ((finger, end) in listOf(from, to).zip(shown)) {
            assertEquals("$shown", finger.first.toDouble(), end!!.x, 0.005)
            assertEquals("$shown", finger.second.toDouble(), end.y, 0.005)
        }
    }

    @Test
    fun aGradientGoesWithTheFingerAfterAZoom() {
        open(Section.MaskShape, grey())
        add("Brush")
        zoom(brushHelp, closer = true)
        // its marks are opened while the photo is close
        add("Linear gradient")
        zoom(linearHelp, closer = false)
        change { assertTrue(viewModel.moveShape(LinearGradient(PhotoPoint(0.5, 0.3), PhotoPoint(0.5, 0.6)))) }
        change { viewModel.endShape() }
        awaitMasks(2)
        val steps = steps()
        drag(onScreen(PhotoPoint(0.2, 0.6), linearHelp), 0f, photoIn(linearHelp).height() * 0.2f)
        Screen.awaitThat("the end lower") { true.takeIf { steps() == steps + 1 } }
        awaitMasks(2)
        shape<LinearGradient>().let {
            assertEquals(0.3, it.start.y, 0.001)
            assertEquals(0.8, it.end.y, 0.01)
        }
    }

    @Test
    fun aNewOneIsMadeWhereThePhotoIsZoomedTo() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        val before = shape<LinearGradient>()
        val photo = photoIn(linearHelp)
        // the lower right is what shows then
        Screen.TwoFingers(photo.left + photo.width() * 0.85f to photo.bottom - 20, photo.left + photo.width() * 0.95f to photo.bottom - 20).run {
            move(-300f, 300f)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
        assertEquals("two fingers do not move it", before, engineMasks().single().parts.single().shape)
        add("Linear gradient")
        val (start, end) = shape<LinearGradient>()
        assertTrue("$start, $end", start.y > 0.5 && end.y < 1 && end.y - start.y < 0.2 && start.x > 0.6)
    }

    @Test
    fun theChosenMaskIsTheOneThatChanges() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        add("Linear gradient")
        assertEquals(2L, masks.mask?.id)
        Screen.click("Mask 1, Linear gradient")
        Screen.awaitThat("the first one") { true.takeIf { masks.mask?.id == 1L } }
        change { viewModel.set("mask.contrast", 30.0) }
        Screen.awaitThat("its contrast") { true.takeIf { engineMasks().map { it.adjust["mask.contrast"] } == listOf(30.0, null) } }
        Screen.click("Delete mask")
        assertEquals(2L, awaitMasks(1).single().id)
        assertEquals("the other one is selected now", 2L, masks.mask?.id)
        assertEquals(0.0, viewModel.state.value.controls.getValue("mask.contrast").value, 0.0)
        awaitButton("Undo").click()
        assertEquals(30.0, awaitMasks(2)[0].adjust["mask.contrast"])
    }

    /** A second finger has chosen another mask: the first must not go on with that. */
    @Test
    fun aFingerOnOneMaskDoesNotMoveTheNext() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        add("Linear gradient")
        val shape = shape<LinearGradient>()
        val moved = shape.copy(end = PhotoPoint(0.5, 0.9))
        change {
            assertTrue(viewModel.moveShape(moved))
            viewModel.selectMask(1)
            assertFalse(viewModel.moveShape(moved))
            viewModel.endShape()
        }
        Screen.awaitThat("the second one moved, the first did not") { true.takeIf { engineMasks().map { it.parts.single().shape } == listOf(shape, moved) } }
        awaitMasks(2)
        change { assertTrue("the next finger does", viewModel.moveShape(moved)) }
        change { viewModel.endShape() }
        Screen.awaitThat("the first one moved") { true.takeIf { engineMasks()[0].parts.single().shape == moved } }
    }

    /** The engine gives a new mask the number of the last one that was deleted. */
    @Test
    fun aMaskWithTheNumberOfADeletedOneIsANewOne() {
        open(Section.MaskShape, grey())
        add("Radial gradient")
        change { viewModel.set(MASK_FEATHER, 0.0) }
        change { viewModel.set("mask.exposure", 2.0) }
        awaitSteps(3)
        val before = awaitImage("it is light in the middle") { it.light(0.5, 0.5) > it.light(0.02, 0.02) + 40 }.light(0.02, 0.02)
        Screen.awaitThat("the button below") { Screen.find("Delete mask")?.click()?.takeIf { it } ?: null.also { Screen.scroll(forward = true) } }
        awaitMasks(0)
        add("Linear gradient")
        assertEquals(1L, masks.mask?.id)
        awaitImage("it changes nothing yet") { it.light(0.5, 0.5) in before - 3..before + 3 }
        assertEquals(0.0, viewModel.state.value.controls.getValue("mask.exposure").value, 0.0)
        assertNull(viewModel.state.value.controls[MASK_FEATHER])
        Screen.await("Mask 1, Linear gradient")
        repeat(2) { awaitButton("Undo").click().also { SystemClock.sleep(300) } }
        Screen.awaitThat("the first one again") { true.takeIf { (masks.shape as? RadialGradient)?.feather == 0.0 && engineMasks() == masks.all } }
        assertEquals(2.0, viewModel.state.value.controls.getValue("mask.exposure").value, 0.0)
        Screen.await("Mask 1, Radial gradient")
    }

    /** With the number of the one it came down on. */
    @Test
    fun aFingerOnADeletedMaskDoesNotMoveTheNewOne() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        change { assertTrue(viewModel.moveShape(LinearGradient(PhotoPoint(0.5, 0.6), PhotoPoint(0.5, 0.9)))) }
        change { viewModel.endShape() }
        awaitSteps(2)
        val at = onScreen(PhotoPoint(0.3, 0.9), linearHelp)
        val finger = Screen.Finger(at.x, at.y)
        change { viewModel.deleteMask() }
        change { viewModel.addMask(MaskKind.Linear, CropRect.Full) }
        awaitSteps(4)
        awaitPlaced()
        val new = shape<LinearGradient>()
        finger.move(0f, -80f)
        finger.lift()
        SystemClock.sleep(300)
        assertEquals(new, awaitMasks(1).single().parts.single().shape)
        assertEquals(4, steps())
        drag(onScreen(PhotoPoint(0.3, new.end.y), linearHelp), 0f, 60f)
        awaitSteps(5)
    }

    @Test
    fun theKeyboardAndAScreenReaderMoveItToo() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        val before = shape<LinearGradient>()
        act(linearHelp, "Move down")
        Screen.awaitThat("lower, one step") { true.takeIf { steps() == 2 } }
        awaitMasks(1)
        assertEquals(before.start.y + 0.05 * WIDTH / HEIGHT, shape<LinearGradient>().start.y, 0.001)
        act(linearHelp, "Turn right")
        Screen.awaitThat("turned, one step") { true.takeIf { steps() == 3 } }
        awaitMasks(1)
        // the top goes to the right
        assertTrue("${shape<LinearGradient>()}", shape<LinearGradient>().run { start.x > 0.51 && end.x < 0.49 })
        instrumentation.setInTouchMode(false)
        Screen.awaitThat("the photo has the focus") {
            true.takeIf { canvas(linearHelp).focused } ?: null.also { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
        }
        val middle = shape<LinearGradient>().run { (start.x + end.x) / 2 }
        repeat(3) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT) }
        Screen.awaitThat("three steps more") { true.takeIf { steps() == 6 } }
        awaitMasks(1)
        assertEquals(middle - 0.03, shape<LinearGradient>().run { (start.x + end.x) / 2 }, 0.001)
    }

    @Test
    fun aMaskThatCannotBeAddedGoesAgain() {
        open(Section.MaskShape, grey())
        beforeCommand = { if (it == "mask.add") throw EditorException.StorageFull("full") }
        Screen.click("Add mask")
        Screen.click("Linear gradient")
        Screen.awaitThat("it was told") { true.takeIf { viewModel.state.value.notice != null || Screen.find("Not enough space. Free up some space and try again.") != null } }
        awaitMasks(0)
        beforeCommand = {}
        add("Linear gradient")
    }

    /** What the photo still shows is from before the undo: the shape would come to lie at another place. */
    @Test
    fun aFingerOnThePhotoBeforeAnUndoneTurnMovesNothing() {
        open(Section.MaskShape, grey()) {
            engine.addMask(id, MaskKind.Linear, LinearGradient(PhotoPoint(0.5, 0.3), PhotoPoint(0.5, 0.6)))
            engine.rotate(id, left = true)
        }
        awaitMasks(1)
        awaitPlaced()
        val goesOn = java.util.concurrent.CountDownLatch(1)
        beforePreview = { goesOn.await() }
        change { viewModel.undo() }
        Screen.awaitThat("the undo in the engine") { true.takeIf { viewModel.state.value.canRedo } }
        change { assertFalse(viewModel.moveShape(LinearGradient(PhotoPoint(0.1, 0.1), PhotoPoint(0.9, 0.9)))) }
        goesOn.countDown()
        SystemClock.sleep(100)
        awaitPlaced()
        change { assertTrue(viewModel.moveShape(LinearGradient(PhotoPoint(0.1, 0.1), PhotoPoint(0.9, 0.9)))) }
        change { viewModel.endShape() }
        awaitMasks(1)
    }

    /** The engine takes the first shape as it is: "all but this" would become "only this". */
    @Test
    fun oneShapeCanBeDeletedButNotWhatTheNextTakesAwayFrom() {
        open(Section.MaskShape, grey())
        add("Radial gradient")
        assertNull("with one shape there is the mask to delete", Screen.find("Delete shape"))
        combine("Subtract", "Linear gradient")
        combine("Add", "Brush")
        val (ellipse, lines, brush) = engineMasks().single().parts
        fun parts() = awaitMasks(1).single().parts
        val kept = context.getString(R.string.mask_part_kept)
        /** Down to the end of the panel, below the sliders. */
        fun awaitDelete(enabled: Boolean) = Screen.awaitThat("the button, enabled: $enabled") {
            if (Screen.scroll(forward = true)) Screen.lookAgain()
            Screen.find("Delete shape")?.control()?.takeIf { it.enabled == enabled }
        }

        change { viewModel.selectMaskPart(0) }
        awaitDelete(enabled = false)
        // it can be further down than the button
        Screen.awaitThat("the reason") {
            if (Screen.scroll(forward = true)) Screen.lookAgain()
            Screen.find(kept)
        }
        change { viewModel.deleteMaskPart() }
        assertEquals("nothing on its way", listOf(ellipse, lines, brush), masks.mask!!.parts)

        change { viewModel.selectMaskPart(1) }
        awaitDelete(enabled = true).click()
        awaitSteps(4)
        assertEquals(listOf(ellipse, brush), parts())
        assertEquals("the one after it is chosen", brush.shape, masks.shape)
        Screen.awaitGone(kept)
        awaitButton("Undo").click()
        Screen.awaitThat("all three") { true.takeIf { masks.mask?.parts == listOf(ellipse, lines, brush) } }
        awaitButton("Redo").click()
        Screen.awaitThat("two") { true.takeIf { masks.mask?.parts?.size == 2 } }
        awaitPlaced()

        // what comes next only adds: now the first one can go
        change { viewModel.selectMaskPart(0) }
        awaitDelete(enabled = true).click()
        Screen.awaitThat("the brush alone") { true.takeIf { engineMasks().single().parts == listOf(brush) && masks.mask?.parts == listOf(brush) } }
        Screen.awaitThat("no button for the last one") { true.takeIf { Screen.find("Delete shape") == null } }
        Screen.click("More options")
        Screen.click("History")
        Screen.await("Delete shape")
        assertFalse("each step has a name: ${engine.history(id).labels}", Screen.nodes().any { "Edit" in it.texts })
    }

    /** Its button is gone only once the screen has been drawn again. */
    @Test
    fun aSecondQuickTapDoesNotDeleteTheMaskWithItsLastShape() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        combine("Add", "Brush")
        change { repeat(2) { viewModel.deleteMaskPart() } }
        awaitSteps(3)
        Screen.awaitStill()
        assertTrue(awaitMasks(1).single().parts.single().shape is LinearGradient)
        assertEquals(3, steps())
    }

    /** The undo puts the deleted one back in front of the chosen one. */
    @Test
    fun theChosenShapeStaysTheChosenOneWhenAnotherComesBack() {
        fun painted(x: Double) = Painted(listOf(BrushStroke(listOf(PhotoPoint(x, 0.5)), 0.05, 0.0, 100.0)))
        open(Section.MaskShape, grey()) {
            engine.addMask(id, MaskKind.Brush, painted(0.2))
            for ((count, x) in listOf(1 to 0.4, 2 to 0.6)) engine.addPart(id, 1, count, MaskOp.Add, MaskKind.Brush, painted(x))
            engine.addMask(id, MaskKind.Brush, painted(0.8))
        }
        fun awaitParts(count: Int) = Screen.awaitThat("$count parts") { true.takeIf { masks.mask?.parts?.size == count && masks.placed && engineMasks()[0].parts.size == count } }
        awaitMasks(2)
        change { viewModel.selectMask(1) }
        awaitParts(3)
        change { viewModel.selectMaskPart(0) }
        change { viewModel.deleteMaskPart() }
        awaitParts(2)
        change { viewModel.selectMaskPart(0) }
        change { viewModel.setErasing(true) }
        change { viewModel.undo() }
        awaitParts(3)
        assertEquals(painted(0.4), masks.shape)
        assertTrue("it is still the one to erase from", masks.erases)

        // another mask starts with its last one
        change { viewModel.selectMask(2) }
        change { viewModel.selectMaskPart(0) }
        change { viewModel.deleteMask() }
        awaitParts(3)
        assertEquals(painted(0.6), masks.shape)
        assertFalse(masks.erasing)
    }

    @Test
    fun aNameIsOnlyForTheMaskItWasTypedFor() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        val goesOn = CountDownLatch(1)
        beforeCommand = { if (it == "history.previous") goesOn.await() }
        change { viewModel.undo() }
        Screen.click("Rename mask")
        fun field() = Screen.nodes().firstOrNull { it.editable }
        Screen.awaitThat("the field for the name") { field() }.type("Above")
        Screen.click("OK")
        SystemClock.sleep(300)
        assertNotNull("not taken, and not lost", field())
        goesOn.countDown()
        awaitMasks(0)
        Screen.awaitThat("no mask to name") { true.takeIf { field() == null } }
        // it gets the number of the one that is gone
        add("Radial gradient")
        Screen.awaitStill()
        assertNull(field())
    }

    /** The photo is the same with it. */
    @Test
    fun aNameDoesNotMakeThePhotoAgain() {
        open(Section.MaskShape, grey(2400, 1600))
        add("Radial gradient")
        zoom(radialHelp, closer = true)
        val detail = Screen.awaitThat("the detail") { viewModel.state.value.detail?.takeIf { !viewModel.state.value.detailing } }
        change { viewModel.renameMask(1, "Above") }
        Screen.awaitThat("the name") { true.takeIf { engineMasks().single().name == "Above" } }
        Screen.awaitStill()
        assertSame(detail, viewModel.state.value.detail)
        assertEquals("Above", masks.mask?.name)
    }

    @Test
    fun aMaskCanBeGivenAName() {
        open(Section.MaskShape, grey()) { repeat(2) { engine.addMask(id, MaskKind.Sky, OtherShape(MaskKind.Sky)) } }
        val steps = steps()
        Screen.click("Mask 1, Sky")
        fun field() = Screen.awaitThat("the field for the name") { Screen.nodes().firstOrNull { it.editable } }
        fun awaitOk(enabled: Boolean) = Screen.awaitThat("OK, enabled: $enabled") { Screen.find("OK")?.control()?.takeIf { it.enabled == enabled } }
        fun rename(to: String) {
            Screen.click("Rename mask")
            field().type(to)
        }

        Screen.click("Rename mask")
        assertTrue("it has the name it is called by", "Mask 1" in field().texts)
        for (name in listOf("", "   ", "a".repeat(101))) {
            field().type(name)
            awaitOk(enabled = false)
        }
        // a hundred, though each takes two of Java's characters
        val longest = "\uD83C\uDF05".repeat(100)
        field().type(longest)
        awaitOk(enabled = true)
        field().type("  G\u00F6ky\u00FCz\u00FC \"\u0130\" ")
        awaitOk(enabled = true).click()
        Screen.await("G\u00F6ky\u00FCz\u00FC \"\u0130\", Sky")
        assertEquals(listOf("G\u00F6ky\u00FCz\u00FC \"\u0130\"", null), awaitMasks(2).map { it.name })
        assertEquals("one step", steps + 1, steps())

        rename(longest)
        awaitOk(enabled = true).click()
        Screen.awaitThat("the long name in the engine") { true.takeIf { engineMasks()[0].name == longest } }

        // left as it is, or given up
        Screen.click("Rename mask")
        awaitOk(enabled = true).click()
        rename("Another")
        Screen.click("Cancel")
        Screen.awaitThat("the dialog closed") { true.takeIf { Screen.find("Cancel") == null } }
        assertEquals(steps + 2, steps())
        awaitButton("Undo").click()
        awaitButton("Undo").click()
        Screen.await("Mask 1, Sky")
        assertNull(awaitMasks(2)[0].name)
    }

    @Test
    fun theHistoryNamesWhatWasDoneWithMasks() {
        open(Section.MaskShape, grey())
        add("Linear gradient")
        act(linearHelp, "Larger")
        Screen.awaitThat("a second step") { true.takeIf { steps() == 2 } }
        change { viewModel.set("mask.noise", 40.0) }
        Screen.awaitThat("a third step") { true.takeIf { steps() == 3 } }
        change { viewModel.renameMask(1, "Above") }
        Screen.awaitThat("a fourth step") { true.takeIf { steps() == 4 } }
        Screen.click("Delete mask")
        awaitMasks(0)
        Screen.click("More options")
        Screen.click("History")
        for (name in listOf("Linear gradient", "Shape", "Noise, Detail", "Masks · Adjust", "Rename mask", "Delete mask")) assertNotNull(Screen.await(name))
        assertFalse("each step has a name: ${engine.history(id).labels}", Screen.nodes().any { "Edit" in it.texts })
    }
}
