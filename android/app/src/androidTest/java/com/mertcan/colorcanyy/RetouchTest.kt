package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.data.Brush
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.EYE_DARKEN
import com.mertcan.colorcanyy.data.EYE_PUPIL
import com.mertcan.colorcanyy.data.PhotoPoint
import com.mertcan.colorcanyy.data.PhotoSize
import com.mertcan.colorcanyy.data.RedEye
import com.mertcan.colorcanyy.data.RetouchMode
import com.mertcan.colorcanyy.data.SPOT_OPACITY
import com.mertcan.colorcanyy.data.SPOT_SIZE
import com.mertcan.colorcanyy.data.Spot
import com.mertcan.colorcanyy.data.addEye
import com.mertcan.colorcanyy.data.addSpot
import com.mertcan.colorcanyy.data.deleteSpot
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.radiusOf
import com.mertcan.colorcanyy.data.refreshSource
import com.mertcan.colorcanyy.data.retouch
import com.mertcan.colorcanyy.data.rotate
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.sizeOf
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ImagePoint
import com.mertcan.colorcanyy.engine.PointSpace
import com.mertcan.colorcanyy.ui.editor.Section
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val WIDTH = 900
private const val HEIGHT = 600

/** What shows where the finger was is what gets repaired, whatever was done to the photo before. */
@RunWith(AndroidJUnit4::class)
class RetouchTest : EditorOnScreen() {
    /** Dark dots on a wall that is not quite the same everywhere, at these parts of its width and height. */
    private fun wall(vararg dots: Pair<Double, Double>, color: Int = Color.rgb(20, 20, 20), radius: Int = 9) = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).apply {
        val pixels = IntArray(WIDTH * HEIGHT) { Color.rgb(170 + it % WIDTH / 30, 165 + it / WIDTH / 30, 150) }
        for ((x, y) in dots) for (dx in -radius..radius) for (dy in -radius..radius) {
            if (dx * dx + dy * dy <= radius * radius) pixels[((y * HEIGHT).toInt() + dy) * WIDTH + (x * WIDTH).toInt() + dx] = color
        }
        setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
    }

    private fun canvas() = Screen.awaitThat("the photo to repair") { Screen.nodes().firstOrNull { it.clickLabel == "Fix this place" } }
    private val retouch get() = viewModel.state.value.retouch
    private fun engineSpots() = engine.retouch(id).spots
    private fun awaitPlaced() = Screen.awaitThat("spots that can be made") { true.takeIf { retouch.placed } }
    private fun awaitSpots(count: Int) = Screen.awaitThat("$count spots, there are ${engineSpots().size}") { retouch.spots.takeIf { it.size == count && engineSpots() == it } }

    /** The photo is on the screen as it is now, with nothing on its way. */
    private fun awaitImage(what: String, condition: (Bitmap) -> Boolean) =
        Screen.awaitThat(what) { viewModel.state.value.run { image?.takeIf { !loading && condition(it) } } }

    private fun light(color: Int) = Color.red(color) + Color.green(color) + Color.blue(color)

    /** Where the darkest thing in the [image] is, from 0 to 1, and how light that is. */
    private fun darkest(image: Bitmap): Pair<PointF, Int> {
        val pixels = IntArray(image.width * image.height).also { image.getPixels(it, 0, image.width, 0, 0, image.width, image.height) }
        val least = pixels.minOf(::light)
        val at = pixels.indices.filter { light(pixels[it]) <= least + 12 }
        return PointF((at.map { it % image.width }.average().toFloat() + 0.5f) / image.width, (at.map { it / image.width }.average().toFloat() + 0.5f) / image.height) to least
    }

    private fun hasDot(image: Bitmap) = darkest(image).second < 300

    /** On the screen, where the dot shows. */
    private fun dot(): PointF {
        awaitPlaced()
        val at = darkest(awaitImage("a dot", ::hasDot)).first
        canvas()
        Screen.awaitStill()
        val area = canvas().bounds
        val place = placeOf(area)
        return PointF(area.left + place.left + at.x * place.width, area.top + place.top + at.y * place.height)
    }

    private fun placeOf(area: android.graphics.Rect): androidx.compose.ui.geometry.Rect {
        val image = viewModel.state.value.image!!
        val scale = minOf(area.width().toFloat() / image.width, area.height().toFloat() / image.height)
        val (width, height) = image.width * scale to image.height * scale
        return androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset((area.width() - width) / 2, (area.height() - height) / 2), androidx.compose.ui.geometry.Size(width, height))
    }

    private fun tap(at: PointF) = Screen.tap(at.x.roundToInt(), at.y.roundToInt())

    @Test
    fun theEngineKeepsARepairAsItWasMade() {
        open(Section.Retouch, wall(0.3 to 0.4))
        val spot = Spot(RetouchMode.Clone, listOf(PhotoPoint(0.3, 0.4)), 0.03, 20.0, 70.0, PhotoPoint(0.2, 0.1))
        engine.addSpot(id, spot)
        assertEquals(listOf(spot), engineSpots())
        for (size in listOf(1.0, 28.0, 60.0, 100.0)) assertEquals(size, sizeOf(radiusOf(size)), 1e-6)
        assertEquals("the slider starts where the engine does", 0.02, radiusOf(28.0), 0.001)
    }

    @Test
    fun theWayFromThePhotoToTheScreenIsTheWayBack() {
        val size = PhotoSize(900.0, 600.0)
        for (crop in listOf(Crop(), Crop(CropRect(0.2, 0.1, 0.7, 0.8), angle = 12.0), Crop(CropRect(0.3, 0.3, 0.9, 0.7), angle = -31.0, flipH = true), Crop(angle = 5.0, flipV = true))) {
            for (x in listOf(0.0, 0.3, 1.0)) for (y in listOf(0.0, 0.8)) {
                val (px, py) = crop.onPhoto(x, y, size)
                val (u, v) = crop.onShown(px, py, size)
                assertEquals("$crop", x, u, 1e-9)
                assertEquals("$crop", y, v, 1e-9)
            }
        }
    }

    @Test
    fun aTapRepairsWhatIsThereAndIsOneStep() {
        open(Section.Retouch, wall(0.3 to 0.4))
        tap(dot())
        awaitImage("the dot is gone") { !hasDot(it) }
        val spot = awaitSpots(1).single()
        assertEquals(RetouchMode.Remove, spot.mode)
        assertNotNull(spot.source)
        assertEquals(1, steps())
        assertEquals("retouch remove", engine.history(id).labels.last())
        // it is selected, and what can be done to it is there
        assertEquals(0, retouch.selected)
        Screen.await("Find new source")
        awaitButton("Undo").click()
        awaitImage("the dot again", ::hasDot)
        awaitSpots(0)
        assertNull(retouch.selected)
    }

    @Test
    fun itFindsThePlaceOnACroppedTurnedAndMirroredPhoto() {
        open(Section.Retouch, wall(0.4 to 0.55)) {
            engine.rotate(id, left = true)
            engine.setCrop(id, Crop(CropRect(0.15, 0.2, 0.9, 0.85), angle = 14.0, turned = true), CropEdit.Frame)
            engine.flip(id, horizontally = true)
        }
        tap(dot())
        awaitImage("the dot is gone") { !hasDot(it) }
        awaitSpots(1)
    }

    @Test
    fun itFindsThePlaceOnAZoomedPhoto() {
        open(Section.Retouch, wall(0.3 to 0.4))
        val at = dot()
        val area = canvas().bounds
        // around the dot, so that it stays between the fingers
        Screen.TwoFingers(at.x - 60 to at.y, at.x + 60 to at.y).run {
            move(-130f, 130f)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
        assertEquals("two fingers repair nothing", 0, engineSpots().size)
        assertEquals(0, retouch.spots.size)
        val shot = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        val photo = Bitmap.createBitmap(shot, area.left, area.top, area.width(), area.height())
        // it need not be where it was: a photo that is lower than the screen stays in the middle of it
        val (now, light) = darkest(photo)
        assertTrue("the dot shows: $light", light < 200)
        fun isDark(x: Float) = light(photo.getPixel((now.x * photo.width + x).toInt(), (now.y * photo.height).toInt())) < 300
        assertTrue("the dot is larger now", isDark(-25f) && isDark(25f))
        tap(PointF(area.left + now.x * photo.width, area.top + now.y * photo.height))
        awaitImage("the dot is gone") { !hasDot(it) }
        awaitSpots(1)
    }

    /** With a spot selected that one shows it. */
    @Test
    fun theSizeOfTheNextSpotIsSeenWhileItIsChanged() {
        open(Section.Retouch, wall(0.3 to 0.4))
        val at = dot()
        val photo = photoIn(context.getString(R.string.retouch_tap))
        /** How much lighter it is in the middle of the photo than beside the ring. */
        fun isRingSeen(): Boolean {
            val screen = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
            fun light(x: Float) = light(screen.getPixel((photo.centerX() + x).toInt(), photo.centerY().toInt()))
            val radius = retouch.brush.size.toFloat() * photo.width()
            return light(0f) > light(radius + 20) + 40 && abs(light(radius * 1.2f + 20) - light(radius + 20)) < 15
        }
        fun drag(value: Double) = instrumentation.runOnMainSync { assertTrue(viewModel.drag(SPOT_SIZE, value)) }
        assertFalse(isRingSeen())
        for (value in listOf(40.0, 60.0)) {
            drag(value)
            Screen.awaitThat("the size $value") { true.takeIf { isRingSeen() } }
        }
        instrumentation.runOnMainSync { viewModel.endDrag(SPOT_SIZE) }
        Screen.awaitThat("the photo without it") { true.takeIf { !isRingSeen() } }
        assertEquals(0, steps())
        tap(at)
        awaitSpots(1)
        drag(50.0)
        Screen.awaitStill()
        assertFalse("the spot shows its own", isRingSeen())
        instrumentation.runOnMainSync { viewModel.endDrag(SPOT_SIZE) }
    }

    @Test
    fun aStrokeRepairsAllOfItsWay() {
        open(Section.Retouch, wall(0.3 to 0.4, 0.35 to 0.4, 0.4 to 0.4))
        val at = dot()
        val step = placeOf(canvas().bounds).width * 0.05f
        Screen.Finger(at.x - 1.5f * step, at.y).apply { move(3f * step, steps = 25) }.lift()
        awaitImage("the dots are gone") { !hasDot(it) }
        val spot = awaitSpots(1).single()
        assertTrue("${spot.points}", spot.points.size > 2)
        assertEquals(1, steps())
    }

    /** Where a tap repairs is known to be right; the photo was somewhere else when the tool was opened. */
    @Test
    fun aStrokeStaysUnderTheFingerAfterAZoom() {
        open(Section.Retouch, wall())
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        Screen.TwoFingers(area.exactCenterX() - 60 to area.exactCenterY(), area.exactCenterX() + 60 to area.exactCenterY()).run {
            move(-240f, 240f)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
        val (from, to) = PointF(area.exactCenterX() - 200, area.exactCenterY()) to PointF(area.exactCenterX() + 200, area.exactCenterY() + 60)
        instrumentation.runOnMainSync { viewModel.set("spot.size", 5.0) }
        for ((count, at) in listOf(from, to).withIndex()) {
            tap(at)
            awaitSpots(count + 1)
        }
        // no source to be taken along instead
        instrumentation.runOnMainSync { viewModel.select(null) }
        Screen.Finger(from.x, from.y).apply { move(to.x - from.x, to.y - from.y) }.lift()
        val (first, last, stroke) = awaitSpots(3)
        assertTrue("the photo is closer: $first, $last", last.points[0].x - first.points[0].x < 0.25)
        for ((dab, end) in listOf(first to stroke.points.first(), last to stroke.points.last())) {
            assertEquals("${stroke.points}", dab.points[0].x, end.x, 0.01)
            assertEquals("${stroke.points}", dab.points[0].y, end.y, 0.01)
        }
    }

    @Test
    fun theSourceGoesWithTheFingerAfterAZoom() {
        open(Section.Retouch, wall()) { engine.addSpot(id, Spot(RetouchMode.Clone, listOf(PhotoPoint(0.5, 0.45)), 0.01, 50.0, 100.0, PhotoPoint(0.0, 0.05))) }
        awaitSpots(1)
        awaitPlaced()
        instrumentation.runOnMainSync { viewModel.select(0) }
        Screen.awaitStill()
        val area = canvas().bounds
        // around the source, which stays in the middle
        Screen.TwoFingers(area.exactCenterX() - 60 to area.exactCenterY(), area.exactCenterX() + 60 to area.exactCenterY()).run {
            move(-240f, 240f)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
        Screen.Finger(area.exactCenterX(), area.exactCenterY()).apply { move(200f, 60f) }.lift()
        // the spot was one already
        Screen.awaitThat("a step") { true.takeIf { steps() == 2 } }
        val source = awaitSpots(1).single().run { PhotoPoint(points[0].x + source!!.x, points[0].y + source.y) }
        // what a tap repairs there
        instrumentation.runOnMainSync { viewModel.select(null) }
        tap(PointF(area.exactCenterX() + 200, area.exactCenterY() + 60))
        val there = awaitSpots(2)[1].points[0]
        assertTrue("the photo is closer: $there", there.x - 0.5 < 0.125)
        assertEquals(there.x, source.x, 0.01)
        assertEquals(there.y, source.y, 0.01)
    }

    /** The correction of its lens moves and enlarges the photo: under the finger is another place of the one the engine repairs. */
    @Test
    fun aSpotAndItsSourceStayUnderTheFingerOnABentPhoto() {
        openRaw(Section.Retouch, dng(900, 600, bend = 0.1))
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area).translate(area.left.toFloat(), area.top.toFloat())
        fun at(x: Float, y: Float) = PointF(photo.left + photo.width * x, photo.top + photo.height * y)
        fun shown(point: PhotoPoint) = engine.toScreen(id, listOf(ImagePoint(point.x, point.y)), PointSpace.RETOUCH).single()!!
        assertTrue("nothing is moved", engine.toPhoto(id, listOf(ImagePoint(0.1, 0.2)), PointSpace.RETOUCH).single().x > 0.11)
        instrumentation.runOnMainSync { viewModel.setRetouchMode(RetouchMode.Clone) }
        tap(at(0.1f, 0.2f))
        val target = awaitSpots(1).single().points[0]
        assertEquals(0.1, shown(target).x, 0.005)
        assertEquals(0.2, shown(target).y, 0.005)

        val source = shown(awaitSpots(1).single().sourcePoint!!)
        at(source.x.toFloat(), source.y.toFloat()).let { from ->
            at(0.88f, 0.8f).let { to -> Screen.Finger(from.x, from.y).apply { move(to.x - from.x, to.y - from.y) }.lift() }
        }
        Screen.awaitThat("a step") { true.takeIf { steps() == 2 } }
        val moved = shown(awaitSpots(1).single().sourcePoint!!)
        assertEquals("$moved", 0.88, moved.x, 0.005)
        assertEquals("$moved", 0.8, moved.y, 0.005)
    }

    @Test
    fun quickTapsAreAllKept() {
        open(Section.Retouch, wall())
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        for (x in listOf(0.2f, 0.5f, 0.8f)) tap(PointF(area.left + photo.left + photo.width * x, area.top + photo.center.y))
        val spots = awaitSpots(3)
        for ((spot, x) in spots.zip(listOf(0.2, 0.5, 0.8))) assertEquals(x, spot.points[0].x, 0.01)
        assertEquals(2, retouch.selected)
        assertEquals(3, steps())
        assertTrue("each has a source: $spots", spots.all { it.source != null })
    }

    @Test
    fun theSlidersChangeTheSelectedSpotInOneStep() {
        open(Section.Retouch, wall(0.3 to 0.4))
        tap(dot())
        awaitSpots(1)
        instrumentation.runOnMainSync { for (size in 30..60) viewModel.drag(SPOT_SIZE, size.toDouble()) }
        instrumentation.runOnMainSync { viewModel.endDrag(SPOT_SIZE) }
        Screen.awaitThat("the size") { true.takeIf { engineSpots().single().size == radiusOf(60.0) && steps() == 2 } }
        assertEquals(radiusOf(60.0), retouch.spots.single().size, 1e-9)
        // the next one is made like it
        assertEquals(radiusOf(60.0), retouch.brush.size, 1e-9)
        instrumentation.runOnMainSync { viewModel.undo() }
        Screen.awaitThat("the size before") { true.takeIf { retouch.spots.single().size == Brush().size && retouch.selected == 0 } }
    }

    @Test
    fun withNothingSelectedTheyAreForTheNextSpot() {
        open(Section.Retouch, wall(0.3 to 0.4))
        val at = dot()
        instrumentation.runOnMainSync {
            viewModel.drag(SPOT_SIZE, 50.0)
            viewModel.endDrag(SPOT_SIZE)
            viewModel.set(SPOT_OPACITY, 80.0)
            viewModel.setRetouchMode(RetouchMode.Clone)
        }
        assertEquals(0, steps())
        tap(at)
        val spot = awaitSpots(1).single()
        assertEquals(radiusOf(50.0), spot.size, 1e-9)
        assertEquals(80.0, spot.opacity, 0.0)
        assertEquals(RetouchMode.Clone, spot.mode)
    }

    /** The add is still on its way when the slider moves: the engine finds the source meanwhile. */
    @Test
    fun aSliderHeldWhileTheSpotIsMadeDoesNotLoseItsSource() {
        open(Section.Retouch, wall(0.3 to 0.4))
        val at = dot()
        val goesOn = CountDownLatch(1)
        beforeCommand = { if (it == "spot.add") goesOn.await() }
        tap(at)
        Screen.awaitThat("the spot on the screen") { true.takeIf { retouch.spots.size == 1 } }
        instrumentation.runOnMainSync { viewModel.drag(SPOT_SIZE, 40.0) }
        goesOn.countDown()
        Screen.awaitThat("the size in the engine") { true.takeIf { engineSpots().singleOrNull()?.size == radiusOf(40.0) } }
        instrumentation.runOnMainSync { viewModel.endDrag(SPOT_SIZE) }
        assertNotNull(awaitSpots(1).single().source)
    }

    @Test
    fun theSourceIsDraggedAndAnotherIsFound() {
        open(Section.Retouch, wall(0.3 to 0.4))
        tap(dot())
        val before = awaitSpots(1).single()
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        val source = before.source!!
        val at = PointF(area.left + photo.left + photo.width * (before.points[0].x + source.x).toFloat(), area.top + photo.top + photo.height * (before.points[0].y + source.y).toFloat())
        val by = photo.width * 0.15f
        Screen.Finger(at.x, at.y).apply { move(by, 40f) }.lift()
        val moved = Screen.awaitThat("the source elsewhere") { engineSpots().single().source?.takeIf { steps() == 2 } }
        assertEquals(source.x + 0.15, moved.x, 0.01)
        assertEquals(source.y + 40 / photo.height, moved.y, 0.01)
        awaitSpots(1)
        Screen.await("Find new source").click()
        Screen.awaitThat("a third source") { true.takeIf { engineSpots().single().source.let { it != moved && it != null } && steps() == 3 } }
        awaitSpots(1)
    }

    /** It was to zoom. */
    @Test
    fun aSecondFingerTakesTheDragOfTheSourceBack() {
        open(Section.Retouch, wall(0.3 to 0.4))
        tap(dot())
        val before = awaitSpots(1).single()
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        val source = before.source!!
        val at = PointF(area.left + photo.left + photo.width * (before.points[0].x + source.x).toFloat(), area.top + photo.top + photo.height * (before.points[0].y + source.y).toFloat())
        Screen.TwoFingers(at.x to at.y, at.x + 200 to at.y, nudge = 80f).run {
            move(0f, 200f)
            liftFirst()
            liftSecond()
        }
        Screen.awaitStill()
        assertEquals(before, awaitSpots(1).single())
        assertEquals(1, steps())
    }

    /** It rests there while the next spot is selected. */
    @Test
    fun aFingerThatRestsOnASourceDoesNotMoveThatOfTheNextSpot() {
        open(Section.Retouch, wall()) { for (x in listOf(0.3, 0.7)) engine.addSpot(id, Spot(RetouchMode.Clone, listOf(PhotoPoint(x, 0.3)), 0.02, 50.0, 100.0, PhotoPoint(0.0, 0.3))) }
        val before = awaitSpots(2)
        awaitPlaced()
        instrumentation.runOnMainSync { viewModel.select(0) }
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        val finger = Screen.Finger(area.left + photo.left + photo.width * 0.3f, area.top + photo.top + photo.height * 0.6f)
        instrumentation.runOnMainSync { viewModel.select(1) }
        finger.move(0f, 80f)
        finger.lift()
        Screen.awaitStill()
        assertEquals(before, engineSpots())
    }

    /** Two fingers: one holds the slider, the other one taps on the next spot. */
    @Test
    fun aSliderThatIsHeldDoesNotChangeTheNextSpot() {
        open(Section.Retouch, wall()) { for (x in listOf(0.3, 0.7)) engine.execute(id, "spot.add", """{"mode": "heal", "points": [[$x, 0.5]], "size": 0.02}""") }
        val before = awaitSpots(2)
        awaitPlaced()
        instrumentation.runOnMainSync {
            viewModel.select(0)
            assertTrue(viewModel.drag(SPOT_SIZE, 60.0))
            viewModel.select(1)
            assertFalse(viewModel.drag(SPOT_SIZE, 61.0))
            viewModel.endDrag(SPOT_SIZE)
        }
        Screen.awaitThat("the first one is larger") { true.takeIf { steps() == 3 } }
        assertEquals(before[1], awaitSpots(2)[1])
        instrumentation.runOnMainSync { assertTrue("the next finger does", viewModel.drag(SPOT_SIZE, 61.0)) }
        instrumentation.runOnMainSync { viewModel.endDrag(SPOT_SIZE) }
        Screen.awaitThat("the second one is larger") { true.takeIf { steps() == 4 } }
    }

    /** The tool was open the last time, and what it has of its own is there before the photo is. */
    @Test
    fun tryingAgainReadsEverythingThatWasMissed() {
        open(Section.Retouch, wall(), thumbnail = true) { beforeCommand = { if (it == "develop.get" || it == "history.list") throw EditorException.Internal("no") } }
        Screen.awaitThat("an error") { viewModel.state.value.error }
        beforeCommand = {}
        instrumentation.runOnMainSync { viewModel.retry() }
        Screen.awaitThat("the photo") { true.takeIf { viewModel.state.value.opened } }
        assertTrue("${viewModel.state.value.controls.keys}", "light.exposure" in viewModel.state.value.controls)
        awaitPlaced()
    }

    /** The place that is read is that of the spot, not where the cross was before. */
    @Test
    fun theNextSpotIsWhereAScreenReaderSays() {
        open(Section.Retouch, wall()) { for (x in listOf(0.3, 0.7)) engine.execute(id, "spot.add", """{"mode": "heal", "points": [[$x, 0.4]], "size": 0.02}""") }
        awaitSpots(2)
        awaitPlaced()
        for ((number, x) in listOf(30, 70).withIndex()) {
            canvas().act("Select the next spot")
            Screen.awaitThat("spot $number, ${canvas().state}") { true.takeIf { canvas().state == "$x% from the left, 40% from the top. Selected spot: ${number + 1} of 2" } }
        }
    }

    /** As on the photo without a tool. */
    @Test
    fun anArrowGoesOnToTheNextButtonAtTheEdge() {
        open(Section.Retouch, wall())
        awaitPlaced()
        Screen.awaitThat("focus") { true.takeIf { canvas().focused } ?: null.also { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) } }
        repeat(11) { canvas().act("Move down") }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        Screen.awaitThat("another focus") { true.takeIf { !canvas().focused } }
    }

    /** A fast finger leaves only a few points, far from each other. */
    @Test
    fun aStrokeIsSelectedBetweenItsPointsToo() {
        open(Section.Retouch, wall()) { engine.execute(id, "spot.add", """{"mode": "heal", "points": [[0.2, 0.5], [0.8, 0.5]], "size": 0.02}""") }
        awaitSpots(1)
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        tap(PointF(area.left + photo.left + photo.width * 0.5f, area.top + photo.top + photo.height * 0.5f))
        Screen.awaitThat("the stroke, selected") { true.takeIf { retouch.selected == 0 } }
        assertEquals(1, awaitSpots(1).size)
    }

    /** The place at the very edge is on the photo. */
    @Test
    fun aScreenReaderRepairsAtTheEdgeToo() {
        open(Section.Retouch, wall())
        awaitPlaced()
        repeat(11) { canvas().act("Move right") }
        repeat(11) { canvas().act("Move down") }
        Screen.awaitThat("the corner") { Screen.nodes().firstOrNull { node -> node.texts.any { it.startsWith("100% from the left, 100% from the top") } } }
        canvas().click()
        awaitSpots(1).single().points.single().let { assertTrue("$it", it.x > 0.99 && it.y > 0.99) }
    }

    @Test
    fun aSpotIsSelectedChangedAndDeleted() {
        open(Section.Retouch, wall(0.3 to 0.4, 0.7 to 0.6)) {
            for (x in listOf(0.3 to 0.4, 0.7 to 0.6)) engine.addSpot(id, Spot(RetouchMode.Remove, listOf(PhotoPoint(x.first, x.second)), 0.02, 50.0, 100.0))
        }
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        fun spot(x: Float, y: Float) = PointF(area.left + photo.left + photo.width * x, area.top + photo.top + photo.height * y)
        tap(spot(0.7f, 0.6f))
        Screen.awaitThat("the second one") { true.takeIf { retouch.selected == 1 } }
        Screen.await("Heal").click()
        Screen.awaitThat("it heals") { true.takeIf { engineSpots()[1].mode == RetouchMode.Heal && engineSpots()[0].mode == RetouchMode.Remove } }
        awaitSpots(2)
        // again lets go of it, and nothing is added there
        tap(spot(0.7f, 0.6f))
        Screen.awaitThat("none") { true.takeIf { retouch.selected == null } }
        tap(spot(0.3f, 0.4f))
        Screen.awaitThat("the first one, and its mode") { true.takeIf { retouch.selected == 0 && retouch.mode == RetouchMode.Remove } }
        Screen.click("Delete")
        assertEquals(RetouchMode.Heal, awaitSpots(1).single().mode)
        assertNull(retouch.selected)
        // the spot is gone a moment before its step is in the history
        Screen.awaitThat("the step") { true.takeIf { engine.history(id).labels.last() == "retouch delete" } }
        // back lets go of a spot before it leaves the photo
        tap(spot(0.7f, 0.6f))
        Screen.awaitThat("selected") { true.takeIf { retouch.selected == 0 } }
        Screen.back()
        Screen.awaitThat("none again") { true.takeIf { retouch.selected == null } }
        assertFalse(left)
    }

    /** The finger is faster than the screen is drawn: the list it still shows has the deleted spot. */
    @Test
    fun aTapRightAfterADeleteSelectsWhatItIsOn() {
        open(Section.Retouch, wall()) {
            for (x in listOf(0.3, 0.7)) engine.addSpot(id, Spot(RetouchMode.Remove, listOf(PhotoPoint(x, 0.5)), 0.02, 50.0, 100.0))
        }
        awaitPlaced()
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        instrumentation.runOnMainSync { viewModel.select(0) }
        Screen.await("Delete")
        scenario!!.onActivity { activity ->
            viewModel.deleteSelected()
            val now = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(now, now, action, area.left + photo.left + photo.width * 0.7f, area.exactCenterY(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                activity.window.decorView.dispatchTouchEvent(event)
                event.recycle()
            }
        }
        awaitSpots(1)
        assertEquals(0, retouch.selected)
    }

    @Test
    fun aRedEyeIsDarkenedAndItsSlidersAreOneStep() {
        open(Section.Retouch, wall(0.3 to 0.4, color = Color.rgb(200, 30, 30), radius = 8))
        awaitPlaced()
        Screen.await("Red eye").click()
        Screen.awaitThat("the mode") { true.takeIf { retouch.mode == RetouchMode.RedEye } }
        fun redness(image: Bitmap) = image.getPixel((image.width * 0.3).toInt(), (image.height * 0.4).toInt()).let { Color.red(it) - Color.green(it) }
        awaitImage("a red eye") { redness(it) > 80 }
        Screen.awaitStill()
        val area = canvas().bounds
        val photo = placeOf(area)
        tap(PointF(area.left + photo.left + photo.width * 0.3f, area.top + photo.top + photo.height * 0.4f))
        awaitImage("no red eye") { redness(it) < 30 }
        assertEquals(1, steps())
        instrumentation.runOnMainSync { for (value in 51..90) viewModel.drag(EYE_DARKEN, value.toDouble()) }
        instrumentation.runOnMainSync { viewModel.endDrag(EYE_DARKEN) }
        val eye: RedEye = Screen.awaitThat("darker") { engine.retouch(id).eyes.singleOrNull()?.takeIf { it.darken == 90.0 && steps() == 2 } }
        assertEquals(50.0, eye.pupil, 0.0)
        set(EYE_PUPIL)
        Screen.await("Delete").click()
        awaitImage("the red eye again") { redness(it) > 80 }
        assertEquals(0, engine.retouch(id).eyes.size)
    }

    /** The first of two: the engine has it last afterwards, and it stays the selected one. */
    private fun set(control: String) {
        val first = retouch.eyes.single()
        val area = canvas().bounds
        val photo = placeOf(area)
        instrumentation.runOnMainSync { viewModel.select(null) }
        Screen.awaitStill()
        tap(PointF(area.left + photo.left + photo.width * 0.7f, area.top + photo.top + photo.height * 0.4f))
        Screen.awaitThat("two eyes") { true.takeIf { engine.retouch(id).eyes.size == 2 && retouch.eyes.size == 2 } }
        instrumentation.runOnMainSync { viewModel.select(0) }
        instrumentation.runOnMainSync { viewModel.set(control, 20.0) }
        Screen.awaitThat("the eye that was changed") { true.takeIf { engine.retouch(id).eyes.map { it.pupil } == listOf(50.0, 20.0) && retouch.eye?.center == first.center } }
        Screen.awaitThat("the engine's eyes") { true.takeIf { retouch.eyes == engine.retouch(id).eyes } }
        instrumentation.runOnMainSync { viewModel.setRetouchMode(RetouchMode.RedEye) }
        instrumentation.runOnMainSync { viewModel.select(0).also { viewModel.deleteSelected() } }
        Screen.awaitThat("one eye") { true.takeIf { engine.retouch(id).eyes == retouch.eyes && retouch.eyes.size == 1 } }
        instrumentation.runOnMainSync { viewModel.select(0) }
    }

    @Test
    fun theHistoryNamesEveryKindOfRepair() {
        open(Section.Retouch, wall())
        engine.addSpot(id, Spot(RetouchMode.Heal, listOf(PhotoPoint(0.3, 0.4)), 0.02, 50.0, 100.0))
        engine.addSpot(id, Spot(RetouchMode.Clone, listOf(PhotoPoint(0.7, 0.4)), 0.02, 50.0, 100.0))
        engine.addEye(id, RedEye(PhotoPoint(0.5, 0.5), 0.02, 0.02))
        engine.refreshSource(id, 1)
        engine.deleteSpot(id, 0)
        show()
        Screen.await("More options").click()
        Screen.await("History").click()
        for (name in listOf("Heal", "Clone", "Red eye", "Source", "Delete spot")) Screen.await(name)
    }

    @Test
    fun hiddenSpotsLeaveThePhotoAlone() {
        open(Section.Retouch, wall(0.3 to 0.4))
        val at = dot()
        tap(at)
        awaitSpots(1)
        Screen.awaitThat("the switch") { Screen.find("Hide spots") ?: null.also { Screen.scroll(forward = true); Screen.lookAgain() } }.click()
        Screen.awaitThat("the photo without the tool") { true.takeIf { Screen.nodes().none { it.clickLabel == "Fix this place" } } }
        tap(PointF(at.x + 200, at.y))
        SystemClock.sleep(500)
        assertEquals(1, engineSpots().size)
        // the tool that says "tap a spot" does so when it is opened again
        for (section in listOf(Section.Light, Section.Retouch)) {
            instrumentation.runOnMainSync { sections = listOf(section) }
            Screen.awaitStill()
        }
        canvas()
    }

    @Test
    fun theKeyboardRepairsToo() {
        open(Section.Retouch, wall(0.4 to 0.5))
        dot()
        instrumentation.setInTouchMode(false)
        Screen.awaitThat("the photo has the focus") {
            true.takeIf { canvas().focused } ?: null.also { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
        }
        repeat(10) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT) }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        awaitImage("the dot is gone") { !hasDot(it) }
        val spot = awaitSpots(1).single()
        assertTrue("$spot", hypot(spot.points[0].x - 0.4, spot.points[0].y - 0.5) < 0.01)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DEL)
        awaitSpots(0)
    }

    /** What the photo still shows is from before the undo: a tap would be at another place of the one that comes. */
    @Test
    fun aTapOnThePhotoBeforeAnUndoneTurnIsNotTaken() {
        open(Section.Retouch, wall(0.3 to 0.4)) { engine.rotate(id, left = true) }
        val at = dot()
        val goesOn = CountDownLatch(1)
        beforePreview = { goesOn.await() }
        instrumentation.runOnMainSync { viewModel.undo() }
        Screen.awaitThat("the undo in the engine") { true.takeIf { !engine.history(id).canUndo && viewModel.state.value.canRedo } }
        tap(at)
        SystemClock.sleep(300)
        assertEquals(0, retouch.spots.size)
        goesOn.countDown()
        tap(dot())
        awaitImage("the dot is gone") { !hasDot(it) }
        assertEquals(1, awaitSpots(1).size)
    }

    @Test
    fun aRepairThatFailsIsTakenBack() {
        open(Section.Retouch, wall(0.3 to 0.4))
        val at = dot()
        beforeCommand = { if (it == "spot.add") throw EditorException.StorageFull("full") }
        tap(at)
        Screen.awaitThat("the spot is gone again") { true.takeIf { retouch.spots.isEmpty() && retouch.selected == null && viewModel.state.value.notice == null } }
        beforeCommand = {}
        tap(at)
        awaitSpots(1)
        assertNotEquals(0, steps())
    }
}
