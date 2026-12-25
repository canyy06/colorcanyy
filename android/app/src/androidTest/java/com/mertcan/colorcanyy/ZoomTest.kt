package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.ExportTarget
import com.mertcan.colorcanyy.data.TEMPERATURE
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportMetadata
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.ui.editor.Detail
import com.mertcan.colorcanyy.ui.editor.PhotoZoom
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.editor.Zoom
import com.mertcan.colorcanyy.ui.editor.ZoomArea
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val WIDTH = 3000
private const val HEIGHT = 2000

/** The photo zoomed in: what comes from the engine for it, and the ways there. */
@RunWith(AndroidJUnit4::class)
class ZoomTest : EditorOnScreen() {
    /** Black lines one pixel wide, on red in the left half and on blue in the right one: only at 100 % they are there. */
    private fun lines() = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).apply {
        val row = IntArray(WIDTH) { if (it % 2 == 0) Color.BLACK else if (it < WIDTH / 2) Color.rgb(230, 40, 40) else Color.rgb(40, 40, 230) }
        for (y in 0 until HEIGHT) setPixels(row, 0, WIDTH, 0, y, WIDTH, 1)
    }

    private fun doubleTap(x: Float, y: Float) = repeat(2) {
        Screen.tap(x.roundToInt(), y.roundToInt())
        SystemClock.sleep(60)
    }

    private fun awaitZoom(percent: Int) = Screen.await("Zoom $percent%")
    private fun fitPercent(photo: RectF) = (photo.width() / WIDTH * 100).roundToInt()
    private fun awaitDetail(what: String = "the detail", before: Boolean = false, condition: (Detail) -> Boolean = { true }) =
        Screen.awaitThat(what) { viewModel.state.value.run { if (before) detailBefore else detail }?.takeIf { !viewModel.state.value.detailing && condition(it) } }

    /** The largest step between two pixels side by side, in the middle of it. */
    private fun Bitmap.contrast(left: Int = 0, right: Int = width, y: Int = height / 2): Int {
        val row = IntArray(right - left).also { getPixels(it, 0, width, left, y, right - left, 1) }
        fun Int.light() = Color.red(this) + Color.blue(this)
        return row.toList().zipWithNext { a, b -> abs(a.light() - b.light()) }.max()
    }

    private fun screenshot() = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)

    @Test
    fun thePhotoStaysUnderTheFingerAndFillsTheScreen() {
        val area = ZoomArea(Size(1080f, 1500f), IntSize(6000, 4000))
        assertEquals(6000 / 1080f, area.full, 0.001f)
        val finger = Offset(300f, 700f)
        fun under(zoom: Zoom) = area.place(zoom).let { Offset((finger.x - it.left) / it.width, (finger.y - it.top) / it.height) }
        val twice = area.changed(Zoom(), finger, 3f)
        assertEquals(under(Zoom()).x, under(twice).x, 0.001f)
        val moved = area.changed(twice, finger, 1f, Offset(-120f, 0f))
        assertEquals(area.place(twice).left - 120, area.place(moved).left, 1f)
        // it cannot be pulled away from an edge, and what is lower than the screen stays in the middle
        val pulled = area.place(area.changed(twice, finger, 1f, Offset(5000f, 5000f)))
        assertEquals(0f, pulled.left, 1f)
        assertEquals("hardly closer than the screen", 2f, ZoomArea(Size(1080f, 1500f), IntSize(1200, 800)).close, 0f)
        val low = area.place(area.changed(Zoom(), finger, 1.5f, Offset(0f, 300f)))
        assertEquals(750f, low.center.y, 1f)
        assertEquals(8f, area.changed(Zoom(), finger, 100f).scale, 0f)
        assertEquals(Zoom(), area.changed(twice, finger, 0.01f))
        // a photo can be thinner than half a pixel here
        val thin = ZoomArea(Size(1080f, 1500f), IntSize(1, 5000)).run { part(Zoom(1.1f)) }
        assertTrue("$thin", thin.width == 1 && thin.right > thin.left)
        // a panorama can be longer than eight screens
        assertEquals(20000 / 1080f, ZoomArea(Size(1080f, 1500f), IntSize(20000, 3000)).closest, 0.001f)
        // what is asked for is what the screen has room for, a pixel for a pixel
        val part = area.part(area.changed(Zoom(), finger, area.full))
        assertTrue("$part", part.width in 1080..1081 && part.height in 1500..1501)
        assertEquals(part.width.toDouble(), (part.right - part.left) * 6000, 0.01)
        assertEquals(0.0, part.left * 6000 % 1, 0.001)
    }

    /** When the phone is turned, or the tools take another part of the screen. */
    @Test
    fun aHundredPercentStaysThatOnAnotherScreen() {
        val zoom = PhotoZoom(mutableStateOf(Zoom(scale = 0f)), mutableStateOf(IntSize.Zero), IntSize(6000, 4000), scope)
        zoom.fit(1080, 1500)
        zoom.change(zoom.area!!.full, at = Offset(200f, 700f))
        assertEquals(100, zoom.percent)
        val at = zoom.now.x
        zoom.fit(1000, 760)
        assertEquals(100, zoom.percent)
        assertTrue(zoom.isFull)
        assertEquals(at, zoom.now.x, 0.02f)
        zoom.reset()
        assertEquals("all of it stays all of it", 1f, zoom.now.scale, 0f)
        zoom.fit(1080, 1500)
        assertTrue(!zoom.isClose)
    }

    @Test
    fun twoTapsShowAllTheDetailAndTheScreenIsNeverEmpty() {
        val go = CountDownLatch(1)
        beforeRegion = { go.await() }
        open(Section.Light, lines())
        val photo = photoIn("photo.png")
        awaitZoom(fitPercent(photo))
        SystemClock.sleep(400)
        assertEquals("all of the photo is on the screen", 0, regions.size)
        val (x, y) = photo.left + photo.width() * 0.2f to photo.centerY()
        doubleTap(x, y)
        awaitZoom(100)
        Screen.awaitThat("the engine to be asked") { true.takeIf { regions.size == 1 } }
        // until it has answered the preview is there, larger
        val area = Screen.await("photo.png").bounds
        fun Bitmap.row() = (area.left + 4 until area.right - 4 step 5).map { getPixel(it, area.centerY()) }
        val waiting = screenshot()
        assertNull(viewModel.state.value.detail)
        assertTrue("red all over: ${waiting.row().map(Integer::toHexString)}", waiting.row().all { Color.red(it) > 60 && Color.red(it) > Color.blue(it) + 30 })
        assertTrue("no lines yet", waiting.contrast(area.left + 4, area.right - 4, area.centerY()) < 100)
        go.countDown()
        val detail = awaitDetail()
        assertTrue(!detail.reduced)
        assertEquals(area.width().toDouble(), detail.image.width.toDouble(), 1.0)
        assertTrue(detail.image.contrast() > 150)
        Screen.awaitThat("the lines on the screen") { true.takeIf { screenshot().contrast(area.left + 4, area.right - 4, area.centerY()) > 150 } }
        // what was under the finger still is
        assertEquals(0.2 * WIDTH, detail.left * WIDTH + (x - area.left), 12.0)

        // a finger moves it, and what comes into view is asked for once it rests
        Screen.Finger(area.exactCenterX() + 200, y).apply {
            move(dx = -400f, steps = 20)
            assertEquals("not while it moves", 1, regions.size)
            assertSame("the old one stays", detail, viewModel.state.value.detail)
            lift()
        }
        val next = awaitDetail("the next part") { it !== detail }
        assertEquals(detail.left * WIDTH + 400, next.left * WIDTH, 30.0)
        assertEquals(2, regions.size)

        doubleTap(x, y)
        awaitZoom(fitPercent(photo))
        Screen.awaitThat("no detail") { true.takeIf { viewModel.state.value.detail == null } }
        SystemClock.sleep(400)
        assertEquals(2, regions.size)
        assertEquals("looking is no edit", 0, steps())
    }

    @Test
    fun aSliderThatIsDraggedAsksForNoDetail() {
        open(Section.Light, lines())
        val photo = photoIn("photo.png")
        doubleTap(photo.left + photo.width() * 0.2f, photo.centerY())
        val detail = awaitDetail()
        val asked = regions.size
        for (step in 1..12) {
            instrumentation.runOnMainSync { viewModel.drag("light.exposure", step / 10.0) }
            SystemClock.sleep(60)
        }
        SystemClock.sleep(500) // the finger rests on it
        assertEquals(asked, regions.size)
        assertNull("the old look is gone", viewModel.state.value.detail)
        assertNotNull(viewModel.state.value.image)
        instrumentation.runOnMainSync { viewModel.endDrag() }
        val brighter = awaitDetail()
        assertEquals(asked + 1, regions.size)
        fun Detail.red() = (0 until image.width).maxOf { Color.red(image.getPixel(it, image.height / 2)) + Color.green(image.getPixel(it, image.height / 2)) }
        assertTrue("${detail.red()} ${brighter.red()}", brighter.red() > detail.red())
    }

    @Test
    fun twoFingersZoomBetweenAllOfThePhotoAndEightTimes() {
        open(Section.Light, lines())
        val photo = photoIn("photo.png")
        val (x, y) = photo.centerX() to photo.centerY()
        fun pinch(from: Float, to: Float) = Screen.TwoFingers(x - from to y, x + from to y).apply {
            move(from - to, to - from)
            liftFirst()
            liftSecond()
        }
        repeat(3) { pinch(60f, 350f) }
        val closest = maxOf(8f, WIDTH / photo.width())
        awaitZoom((closest / (WIDTH / photo.width()) * 100).roundToInt())
        // the middle stayed where it was, the image is not larger than the photo has pixels
        val detail = awaitDetail { it.right - it.left < 0.2 }
        assertEquals(0.5, (detail.left + detail.right) / 2, 0.03)
        assertEquals((detail.right - detail.left) * WIDTH, detail.image.width.toDouble(), 2.0)
        repeat(3) { pinch(350f, 60f) }
        awaitZoom(fitPercent(photo))
        // one finger does nothing to a photo that is all there
        Screen.Finger(x, y).apply {
            move(dx = 200f)
            lift()
        }
        awaitZoom(fitPercent(photo))
    }

    @Test
    fun beforeAndAfterBothHaveTheirDetail() {
        open(Section.Light, lines()) { engine.execute(id, "develop.set", """{"control": "light.exposure", "value": -2}""") }
        val photo = photoIn("photo.png")
        doubleTap(photo.left + photo.width() * 0.2f, photo.centerY())
        val after = awaitDetail()
        val finger = Screen.Finger(photo.centerX(), photo.centerY())
        val before = awaitDetail(before = true)
        Screen.await("Before")
        fun Detail.red() = (0 until image.width).maxOf { Color.red(image.getPixel(it, image.height / 2)) }
        assertTrue("${before.red()} ${after.red()}", before.red() > after.red() + 40)
        finger.lift()
        Screen.awaitGone("Before")
        SystemClock.sleep(400)
        assertSame("it was kept", after, viewModel.state.value.detail)
        assertEquals(listOf(false, true), regions.map { it.before })
    }

    @Test
    fun theEyedropperTakesWhatIsUnderItInAZoomedPhoto() {
        open(Section.Color, halves(WIDTH, HEIGHT))
        val photo = photoIn("photo.png")
        // the cold half fills the screen, also where the warm one was
        doubleTap(photo.right - 5, photo.centerY())
        awaitZoom(100)
        Screen.awaitStill()
        Screen.await("Eyedropper").click()
        Screen.awaitThat("the eyedropper") { Screen.nodes().firstOrNull { node -> "Tap something that should be neutral grey" in node.texts && node.texts.size > 1 } }
        Screen.awaitStill()
        Screen.tap((photo.left + 100).toInt(), photo.centerY().toInt())
        Screen.awaitThat("a warmer photo") { true.takeIf { value(TEMPERATURE) > 5 } }
    }

    @Test
    fun aKeyboardAndAScreenReaderZoomToo() {
        open(Section.Light, lines())
        val fit = fitPercent(photoIn("photo.png"))
        val node = awaitZoom(fit)
        assertTrue("photo.png" in node.texts)
        assertEquals("Zoom to 100%", node.clickLabel)
        node.click()
        awaitZoom(100)
        val middle = awaitDetail()
        assertEquals("Zoom to fit", awaitZoom(100).clickLabel)
        awaitZoom(100).act("Move right")
        val right = awaitDetail { it !== middle }
        assertTrue(right.left > middle.left && right.top == middle.top)
        awaitZoom(100).act("Zoom out")
        awaitZoom((100 / 1.5).roundToInt())
        awaitZoom((100 / 1.5).roundToInt()).act("Zoom in")
        awaitZoom(100).click()
        awaitZoom(fit)

        awaitZoom(fit).perform(AccessibilityAction.ACTION_FOCUS)
        Screen.awaitThat("the keyboard on the photo") { true.takeIf { Screen.find("photo.png")?.focused == true } }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        awaitZoom(100)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_SPACE)
        awaitZoom(fit)
        Screen.awaitThat("no detail") { true.takeIf { viewModel.state.value.detail == null } }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_PLUS)
        val closer = awaitDetail()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
        awaitDetail("the part to the left") { it.left < closer.left }
        assertTrue(Screen.find("photo.png")!!.focused)
        repeat(3) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_MINUS) }
        awaitZoom(fit)
        // then the arrows go on to the buttons
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        Screen.awaitThat("the keyboard elsewhere") { true.takeIf { Screen.find("photo.png")?.focused == false } }
    }

    @Test
    fun anotherCropShowsAllOfThePhotoAgain() {
        open(Section.Light, lines()) { engine.setCrop(id, Crop(CropRect(0.0, 0.0, 0.5, 1.0)), CropEdit.Frame) }
        val photo = photoIn("photo.png")
        val cropped = (photo.width() / (WIDTH / 2) * 100).roundToInt()
        awaitZoom(cropped).click()
        awaitZoom(100)
        awaitDetail()
        awaitButton("Undo").click()
        awaitZoom(fitPercent(photoIn("photo.png")))
        Screen.awaitThat("no detail") { true.takeIf { viewModel.state.value.detail == null } }
        // so does the Crop tool, which shows it whole
        Screen.await("photo.png").click()
        awaitZoom(100)
        Screen.await("Crop").click()
        Screen.await("Crop frame")
        Screen.await("Light").click()
        awaitZoom(fitPercent(photoIn("photo.png")))
    }

    /** The frame has to be read first: until then the photo is still there to be touched. */
    @Test
    fun aPhotoZoomedWhileTheCropToolOpensIsWholeAfterIt() {
        open(Section.Light, lines()) { engine.setCrop(id, Crop(CropRect(0.0, 0.0, 0.5, 1.0)), CropEdit.Frame) }
        val photo = photoIn("photo.png")
        val go = CountDownLatch(1)
        beforePreview = { go.await() }
        Screen.await("Crop").click()
        SystemClock.sleep(300)
        doubleTap(photo.centerX(), photo.centerY())
        SystemClock.sleep(500)
        go.countDown()
        Screen.await("Crop frame")
        Screen.await("Light").click()
        awaitZoom((photo.width() / (WIDTH / 2) * 100).roundToInt())
    }

    /** The photo before a step can lie the other way round. */
    @Test
    fun anUndoneFlipLeavesNoDetailOfThePhotoBefore() {
        open(Section.Light, lines()) { engine.flip(id, true) }
        val photo = photoIn("photo.png")
        doubleTap(photo.left + photo.width() * 0.2f, photo.centerY())
        val old = awaitDetail()
        val (region, undo) = CountDownLatch(1) to CountDownLatch(1)
        beforeRegion = { region.await() }
        instrumentation.runOnMainSync { viewModel.compare(true) }
        Screen.awaitThat("the engine to be asked") { true.takeIf { regions.last().before } }
        edits.add { undo.await() }
        instrumentation.runOnMainSync { viewModel.undo() }
        region.countDown()
        Screen.awaitThat("the region") { true.takeIf { !viewModel.state.value.detailing } }
        beforeRegion = {}
        undo.countDown()
        awaitDetail("the detail of the undone photo") { it !== old }
        // the step is told a moment before the photo without it is asked for
        Screen.awaitThat("no detail of the photo before") { true.takeIf { viewModel.state.value.detailBefore == null } }
    }

    /** An export needs the memory; when it is over there is room again. */
    @Test
    fun theDetailIsCompletedAfterAnExport() {
        open(Section.Light, lines())
        val photo = photoIn("photo.png")
        short = true
        doubleTap(photo.centerX(), photo.centerY())
        assertTrue(awaitDetail().reduced)
        Screen.await(REDUCED)
        exportGoesOn = CountDownLatch(1)
        instrumentation.runOnMainSync { exporter.start(id, ExportSettings(ExportFormat.JPEG, 90u, 200u, ExportMetadata.ALL), ExportTarget.Share) }
        SystemClock.sleep(300)
        short = false
        exporter.cancel(id)
        exportGoesOn!!.countDown()
        awaitDetail("all of the detail") { !it.reduced }
        Screen.awaitGone(REDUCED)
    }

    @Test
    fun beforeAndReducedAreBothToBeRead() {
        short = true
        open(Section.Light, lines(), textSize = 1.8f)
        val photo = photoIn("photo.png")
        doubleTap(photo.centerX(), photo.centerY())
        awaitDetail()
        Screen.await("Before and after").click()
        awaitDetail(before = true)
        val (before, reduced) = Screen.await("Before").bounds to Screen.await(REDUCED).bounds
        assertTrue("$before $reduced", !android.graphics.Rect.intersects(before, reduced))
    }

    @Test
    fun theDetailToolGoesTo100Percent() {
        beforeRegion = { if (regions.size == 2) throw EditorException.OutOfMemory("no") }
        open(Section.Sharpening, lines())
        val fit = fitPercent(photoIn("photo.png"))
        Screen.await("Judge detail at 100%")
        Screen.await("Zoom to 100%").click()
        awaitZoom(100)
        val detail = awaitDetail()
        // the next one goes wrong: the preview stays, and the user is told
        Screen.awaitStill()
        Screen.find("photo.png")!!.act("Move right")
        Screen.awaitThat("a message") { true.takeIf { regions.size == 2 && viewModel.state.value.notice != null } }
        assertSame(detail, viewModel.state.value.detail)
        Screen.await("Zoom to fit").click()
        awaitZoom(fit)
        Screen.await("Noise").click()
        Screen.await("Zoom to 100%")
    }

    @Test
    fun aSmallPhotoHasNoMoreDetailToShow() {
        open(Section.Sharpening)
        val photo = photoIn("photo.png")
        assertNull(Screen.find("Judge detail at 100%"))
        doubleTap(photo.centerX(), photo.centerY())
        awaitZoom((photo.width() * 2 / 300 * 100).roundToInt())
        SystemClock.sleep(400)
        assertEquals(0, regions.size)
    }

    private companion object {
        const val REDUCED = "Not all detail fits in memory right now"
    }
}
