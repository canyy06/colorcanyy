package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.Ratio
import com.mertcan.colorcanyy.data.TEMPERATURE
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.crop
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.ui.editor.CopyGroup
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.theme.Accent
import com.mertcan.colorcanyy.ui.theme.colorScheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What is done at the photo itself and in the bar above it, with the real engine: a finger, a keyboard and a screen reader. */
@RunWith(AndroidJUnit4::class)
class PhotoToolsTest : EditorOnScreen() {
    @Test
    fun theEyedropperTakesWhereTheFingerLifts() {
        open(Section.Color)
        Screen.await("Eyedropper").click()
        val photo = photoIn(HELP)
        // beside the photo there is nothing to take
        Screen.tap(photo.centerX().toInt(), (photo.top - 20).toInt())
        assertNotNull(Screen.find(HELP))
        assertEquals(0, steps())
        Screen.Finger(photo.left + photo.width() * 0.25f, photo.centerY()).apply {
            move(dx = photo.width() * 0.5f)
            lift()
        }
        Screen.awaitGone(HELP)
        // it was cold there
        Screen.awaitThat("a warmer photo, it is at ${value(TEMPERATURE)}") { true.takeIf { value(TEMPERATURE) > 5 } }
        assertEquals(1, steps())
        assertTrue(Screen.await("White balance set").live)
        Screen.awaitThat("the slider") { true.takeIf { viewModel.state.value.controls.getValue(TEMPERATURE).value == value(TEMPERATURE) } }
        Screen.await("More options").click()
        Screen.await("History").click()
        Screen.await("Color · Basic")
    }

    /** Until the photo is there its thumbnail is shown, and nobody knows yet how large it is. */
    @Test
    fun anImpatientTapWithTheEyedropperDoesNotStopTheApp() {
        val go = CountDownLatch(1)
        beforePreview = { go.await() }
        open(Section.Color, thumbnail = true)
        Screen.awaitThat("the thumbnail") { true.takeIf { viewModel.state.value.image != null && viewModel.state.value.controls.isNotEmpty() } }
        Screen.awaitStill()
        val photo = photoIn("photo.png")
        Screen.await("Eyedropper").click()
        SystemClock.sleep(300)
        Screen.tap(photo.centerX().toInt(), photo.centerY().toInt())
        go.countDown()
        Screen.awaitThat("the photo") { true.takeIf { viewModel.state.value.opened } }
        val heard = CountDownLatch(1)
        android.os.Handler(android.os.Looper.getMainLooper()).post { heard.countDown() }
        assertTrue("the app still answers", heard.await(5, TimeUnit.SECONDS))
        assertEquals(0, steps())
    }

    @Test
    fun theEyedropperKnowsWhereThePhotoIsAfterAnUndo() {
        open(Section.Color) { engine.setCrop(id, Crop(CropRect(0.0, 0.0, 0.3, 1.0)), CropEdit.Frame) }
        Screen.await("Eyedropper").click()
        val narrow = photoIn(HELP)
        // beside the photo, so it goes on
        Screen.tap((narrow.left - 30).toInt(), narrow.centerY().toInt())
        awaitButton("Undo").click()
        Screen.awaitThat("all of the photo") { true.takeIf { viewModel.state.value.run { !loading && full?.width == 300 } } }
        val photo = photoIn(HELP)
        assertTrue(photo.right > narrow.right + 50)
        Screen.tap((photo.right - 20).toInt(), photo.centerY().toInt())
        // it is cold there
        Screen.awaitThat("a warmer photo") { true.takeIf { value(TEMPERATURE) > 5 } }
    }

    /** Until the new preview is there, a point of the old one would be another place in the photo. */
    @Test
    fun theEyedropperWaitsForThePhotoAfterAnUndo() {
        open(Section.Color) { engine.setCrop(id, Crop(CropRect(0.5, 0.0, 1.0, 1.0)), CropEdit.Frame) }
        Screen.await("Eyedropper").click()
        val cold = photoIn(HELP)
        val go = CountDownLatch(1)
        beforePreview = { go.await() }
        awaitButton("Undo").click()
        Screen.awaitThat("the undone crop") { true.takeIf { !viewModel.state.value.canUndo } }
        Screen.tap((cold.left + 10).toInt(), cold.centerY().toInt())
        SystemClock.sleep(500)
        go.countDown()
        runBlocking { edits.awaitEarlier() }
        assertEquals("what was tapped was cold", 0.0, value(TEMPERATURE), 0.0)
        Screen.awaitThat("all of the photo") { true.takeIf { viewModel.state.value.run { !loading && full?.width == 300 } } }
        val photo = photoIn(HELP)
        Screen.tap((photo.left + 10).toInt(), photo.centerY().toInt())
        Screen.awaitThat("a colder photo") { true.takeIf { value(TEMPERATURE) < -5 } }
    }

    @Test
    fun twoFingersTakeNoNeutralPoint() {
        open(Section.Color)
        Screen.await("Eyedropper").click()
        val photo = photoIn(HELP)
        Screen.TwoFingers(photo.centerX() - 100 to photo.centerY(), photo.centerX() + 100 to photo.centerY()).apply {
            move(-60f, 60f)
            liftFirst()
            liftSecond()
        }
        SystemClock.sleep(500)
        assertEquals(0, steps())
        assertNotNull("it still asks", Screen.find(HELP))
    }

    /** The photo would be the one before its edits, and the magnifier would show the edited one. */
    @Test
    fun theEyedropperEndsTheComparison() {
        open(Section.Color)
        Screen.await("Before and after").click()
        Screen.await("Before")
        Screen.await("Eyedropper").click()
        Screen.await(HELP)
        Screen.awaitGone("Before")
    }

    @Test
    fun theSameNeutralPointTwiceIsOneStep() {
        open(Section.Color)
        repeat(2) {
            // the second one has to wait for the photo of the first
            Screen.awaitThat("the point to be taken") {
                var taken = false
                instrumentation.runOnMainSync { taken = viewModel.pickNeutral(0.75, 0.5) }
                true.takeIf { taken }
            }
            runBlocking { edits.awaitEarlier() }
        }
        assertTrue(value(TEMPERATURE) > 5)
        assertEquals(1, steps())
    }

    @Test
    fun whatTheEngineRefusesIsNotSaidToBeDone() {
        open(Section.Color)
        beforeCommand = { if (it == "develop.wbPick") throw EditorException.Internal("no") }
        Screen.await("Eyedropper").click()
        val photo = photoIn(HELP)
        Screen.tap(photo.centerX().toInt(), photo.centerY().toInt())
        val end = SystemClock.uptimeMillis() + 2500
        var told = false
        while (SystemClock.uptimeMillis() < end) {
            assertNull(Screen.find("White balance set"))
            told = told || viewModel.state.value.notice != null
            SystemClock.sleep(50)
        }
        assertTrue("what went wrong is told", told)
    }

    /** The white balance that a point gives is seldom one of the slider's steps. */
    @Test
    fun aNumberThatIsNotChangedChangesNothing() {
        open(Section.Color)
        instrumentation.runOnMainSync { viewModel.pickNeutral(0.75, 0.5) }
        Screen.awaitThat("the slider") { true.takeIf { value(TEMPERATURE) > 5 && viewModel.state.value.controls.getValue(TEMPERATURE).value == value(TEMPERATURE) } }
        val picked = value(TEMPERATURE)
        assertTrue("$picked is no step", picked % 1 != 0.0)
        Screen.await("Temperature").act("Type a value")
        Screen.await("OK").click()
        Screen.awaitGone("OK")
        runBlocking { edits.awaitEarlier() }
        assertEquals(picked, value(TEMPERATURE), 0.0)
        assertEquals(1, steps())
    }

    /** The rest of its way would bring back what was undone, and take the redo away. */
    @Test
    fun aFingerThatIsStillOnASliderDoesNotUndoTheUndo() {
        open(Section.Light)
        val slider = Screen.await("Exposure").bounds
        val finger = Screen.Finger(slider.exactCenterX(), slider.bottom - 12 * density)
        finger.move(dx = slider.width() / 4f)
        Screen.awaitThat("a brighter photo") { true.takeIf { value("light.exposure") > 1 } }
        instrumentation.runOnMainSync { viewModel.undo() }
        Screen.awaitThat("the undone photo") { true.takeIf { value("light.exposure") == 0.0 && viewModel.state.value.controls.getValue("light.exposure").value == 0.0 && viewModel.state.value.canRedo } }
        SystemClock.sleep(300)
        finger.move(dx = 80f)
        finger.lift()
        SystemClock.sleep(500)
        runBlocking { edits.awaitEarlier() }
        assertEquals(0.0, value("light.exposure"), 0.0)
        awaitButton("Redo").click()
        Screen.awaitThat("the redone photo") { true.takeIf { value("light.exposure") > 1 } }
        // the next touch is a new one
        Screen.Finger(slider.exactCenterX(), slider.bottom - 12 * density).apply {
            move(dx = -slider.width() / 8f)
            lift()
        }
        Screen.awaitThat("another step") { true.takeIf { steps() == 2 } }
    }

    @Test
    fun theKeyboardGoesOnWhereUndoAndRedoEnd() {
        open(Section.Light)
        set("light.exposure", 1.0)
        val undo = awaitButton("Undo")
        undo.perform(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS)
        Screen.awaitThat("the keyboard on it") { true.takeIf { undo.focused } }
        val accents = listOf(true, false).map { colorScheme(it, Accent.Amber).primary.toArgb() }
        Screen.awaitThat("a ring in the accent color") {
            val screen = checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
            val at = undo.bounds
            true.takeIf { (at.left until at.right).any { x -> (at.top until at.bottom).any { y -> screen.getPixel(x, y) in accents } } }
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        Screen.awaitThat("the undone photo") { true.takeIf { value("light.exposure") == 0.0 } }
        Screen.awaitThat("the keyboard on Redo") { true.takeIf { Screen.find("Redo")?.control()?.focused == true } }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        Screen.awaitThat("the keyboard on Undo") { true.takeIf { value("light.exposure") == 1.0 && Screen.find("Undo")?.control()?.focused == true } }
    }

    @Test
    fun backPutsTheEyedropperAway() {
        open(Section.Color)
        Screen.await("Eyedropper").click()
        Screen.await(HELP)
        Screen.back()
        Screen.awaitGone(HELP)
        assertTrue(!left)
        Screen.await("Eyedropper").click()
        Screen.await(HELP)
        Screen.await("Light").click()
        Screen.awaitGone(HELP)
        Screen.await("Color").click()
        Screen.await("Eyedropper")
        assertNull(Screen.find(HELP))
        assertEquals(0, steps())
    }

    @Test
    fun aScreenReaderAndAKeyboardFindThePoint() {
        open(Section.Color)
        Screen.await("Eyedropper").click()
        // the same words are also said from the panel
        val picker = Screen.await("50% from the left, 50% from the top")
        assertTrue(picker.texts.toString(), HELP in picker.texts)
        repeat(4) { Screen.await(HELP).act("Move right") }
        Screen.await("70% from the left, 50% from the top")
        Screen.await(HELP).click()
        Screen.awaitThat("a warmer photo") { true.takeIf { value(TEMPERATURE) > 5 } }

        Screen.awaitGone(HELP)
        Screen.await("Eyedropper").click()
        Screen.awaitThat("the keyboard on the photo") { true.takeIf { Screen.find(HELP)?.focused == true } }
        repeat(20) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT) }
        Screen.await("30% from the left, 50% from the top")
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        // the engine has the color a moment before the step
        Screen.awaitThat("a colder photo, by another step") { true.takeIf { value(TEMPERATURE) < -5 && steps() == 2 } }
    }

    @Test
    fun undoAndRedoGoThroughTheStepsOfThePhoto() {
        open(Section.Light)
        awaitButton("Undo", enabled = false)
        awaitButton("Redo", enabled = false)
        set("light.exposure", 1.0)
        set("light.contrast", 20.0)
        awaitButton("Redo", enabled = false)
        awaitButton("Undo").click()
        awaitValue("light.contrast", 0.0)
        assertTrue(Screen.await("Undone").live)
        assertEquals(1.0, value("light.exposure"), 0.0)
        awaitButton("Redo")
        awaitButton("Undo").click()
        awaitValue("light.exposure", 0.0)
        awaitButton("Undo", enabled = false)
        awaitButton("Redo").click()
        awaitValue("light.exposure", 1.0)
        Screen.await("Redone")
        // the photo is left and opened again: its history is where it was
        instrumentation.runOnMainSync { viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits, emptyStamps()) }
        show()
        awaitButton("Undo")
        awaitButton("Redo").click()
        awaitValue("light.contrast", 20.0)
        awaitButton("Redo", enabled = false)
        assertEquals(2, steps())
        // an edit after going back is a new way on
        awaitButton("Undo").click()
        awaitValue("light.contrast", 0.0)
        awaitButton("Redo")
        set("light.shadows", 30.0)
        awaitButton("Redo", enabled = false)
    }

    /** The whole photo behind the frame is looked at after every step: that must not be a step itself. */
    @Test
    fun undoInTheCropToolMovesTheFrameAndKeepsTheRedo() {
        open(Section.Crop)
        fun awaitFrame(what: String, condition: (Crop) -> Boolean) = Screen.awaitThat(what) {
            true.takeIf { viewModel.state.value.crop?.let { it.image != null && !it.outdated && it.crop?.let(condition) == true } == true && !viewModel.state.value.loading }
        }
        awaitFrame("the frame") { true }
        Screen.await("1:1").click()
        awaitFrame("1:1") { it.ratio == Ratio(1, 1) }
        awaitButton("Rotate left").click()
        awaitFrame("the turned frame") { it.turned }
        awaitButton("Undo").click()
        awaitFrame("the frame before the turn") { !it.turned && it.ratio == Ratio(1, 1) }
        awaitButton("Undo").click()
        awaitFrame("all of the photo") { it == Crop() }
        awaitButton("Undo", enabled = false)
        awaitButton("Redo").click()
        awaitFrame("1:1 again") { it.ratio == Ratio(1, 1) }
        awaitButton("Redo").click()
        awaitFrame("turned again") { it.turned }
        assertEquals(engine.crop(id), viewModel.state.value.crop!!.crop)
        assertEquals(2, steps())
    }

    @Test
    fun undoWhileASliderIsHeldTakesBackWhatItDid() {
        open(Section.Light)
        set("light.contrast", 20.0)
        instrumentation.runOnMainSync {
            viewModel.drag("light.exposure", 1.0)
            viewModel.drag("light.exposure", 2.0)
            viewModel.undo()
        }
        awaitButton("Redo")
        awaitValue("light.exposure", 0.0)
        assertEquals(20.0, value("light.contrast"), 0.0)
        assertEquals(2, steps())
    }

    private fun Bitmap.middle(part: Float = 0.25f) = getPixel((width * part).toInt(), height / 2)
    private fun awaitBefore(whole: Boolean = false) =
        Screen.awaitThat("the photo before") { viewModel.state.value.run { before?.takeIf { comparing && it.whole == whole }?.image } }

    @Test
    fun theButtonShowsThePhotoBeforeUntilAnEdit() {
        open(Section.Light)
        val added = viewModel.state.value.image!!.middle()
        set("light.exposure", 2.0)
        Screen.awaitThat("the brighter photo") { true.takeIf { Color.green(viewModel.state.value.image!!.middle()) > Color.green(added) + 30 } }
        assertNull(Screen.find("Before"))
        awaitButton("Before and after").click()
        assertEquals(added, awaitBefore().middle())
        assertTrue(Screen.await("Before").live)
        assertEquals("looking is no edit", 1, steps())
        awaitButton("Before and after").click()
        Screen.awaitGone("Before")
        assertTrue(!viewModel.state.value.comparing)
        // an edit has to be seen
        awaitButton("Before and after").click()
        Screen.await("Before")
        set("light.contrast", 10.0)
        Screen.awaitGone("Before")
        assertTrue(!viewModel.state.value.comparing)
    }

    @Test
    fun aFingerThatRestsOnThePhotoShowsItBefore() {
        open(Section.Light)
        set("light.exposure", 2.0)
        val photo = photoIn("photo.png")
        val finger = Screen.Finger(photo.centerX(), photo.centerY())
        Screen.await("Before")
        finger.lift()
        Screen.awaitGone("Before")
        // with the button on it stays
        awaitButton("Before and after").click()
        Screen.await("Before")
        Screen.Finger(photo.centerX(), photo.centerY()).apply {
            SystemClock.sleep(700)
            lift()
        }
        SystemClock.sleep(200)
        assertNotNull(Screen.find("Before"))
        assertEquals(1, steps())
    }

    @Test
    fun thePhotoBeforeKeepsTheCrop() {
        open(Section.Light) { engine.setCrop(id, Crop(CropRect(0.5, 0.0, 1.0, 1.0), flipH = true), CropEdit.Frame) }
        set("light.exposure", 1.0)
        awaitButton("Before and after").click()
        val before = awaitBefore()
        assertEquals(0.75, before.width.toDouble() / before.height, 0.02)
        assertTrue("the cold half", Color.blue(before.middle()) > Color.red(before.middle()))
        // the screen gets another size
        instrumentation.runOnMainSync { viewModel.fit(150, 100) }
        Screen.awaitThat("the smaller one") { true.takeIf { awaitBefore().height == 100 } }

        // behind the frame there is all of it
        Screen.await("Crop").click()
        Screen.await("Crop frame")
        val whole = awaitBefore(whole = true)
        assertEquals(1.5, whole.width.toDouble() / whole.height, 0.02)
        Screen.await("Before")
        // the frame is dragged there: a finger does not compare
        awaitButton("Before and after").click()
        Screen.awaitGone("Before")
        val frame = Screen.await("Crop frame").bounds
        Screen.Finger(frame.exactCenterX(), frame.exactCenterY()).apply {
            SystemClock.sleep(700)
            assertTrue(!viewModel.state.value.comparing)
            lift()
        }
        awaitButton("Before and after").click()
        Screen.await("Before")
        Screen.await("1:1").click()
        Screen.awaitGone("Before")
        assertEquals(3, steps())
    }

    private fun isGrey(color: Int) = maxOf(Color.red(color), Color.green(color), Color.blue(color)) - minOf(Color.red(color), Color.green(color), Color.blue(color)) <= 2
    private fun awaitGrey(grey: Boolean) =
        Screen.awaitThat("the photo, grey: $grey") { viewModel.state.value.image?.middle()?.takeIf { isGrey(it) == grey && viewModel.state.value.blackAndWhite == grey } }

    @Test
    fun blackAndWhiteHasAMixerOfGreys() {
        open(Section.Color)
        awaitGrey(false)
        Screen.await("Black and white").click()
        val plain = awaitGrey(true)
        Screen.await("Mixer").click()
        Screen.await("Grey mixer")
        assertNull("the bands have one slider each", Screen.find("Hue, Red"))
        // the left half is orange
        set("bw.orange", 100.0)
        Screen.awaitThat("a lighter grey") { true.takeIf { Color.red(viewModel.state.value.image!!.middle()) > Color.red(plain) + 10 } }
        // both are steps with a name, and undone one by one
        Screen.await("More options").click()
        Screen.await("History").click()
        Screen.await("Orange, Grey mixer")
        Screen.await("Black and white").click()
        awaitValue("bw.orange", 0.0)
        awaitGrey(true)
        awaitButton("Undo").click()
        awaitGrey(false)
        Screen.await("Hue, Red")
        assertNull(Screen.find("Grey mixer"))
        // copied and pasted
        instrumentation.runOnMainSync {
            viewModel.redo()
            viewModel.copy(setOf(CopyGroup.BlackAndWhite))
            viewModel.resetAll()
        }
        awaitGrey(false)
        instrumentation.runOnMainSync { viewModel.paste() }
        awaitGrey(true)
        // and it is read when the photo is opened
        instrumentation.runOnMainSync { viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits, emptyStamps()) }
        show()
        awaitGrey(true)
        Screen.await("Grey mixer")
    }

    @Test
    fun everyButtonInTheTopBarFitsWithLargeText() {
        open(Section.Light)
        val metrics = context.resources.displayMetrics
        // the last is more than Android has: as if the phone was narrower
        for (size in listOf(1f, 2f, 6f)) {
            show(size)
            Screen.awaitThat("buttons side by side with text of $size") {
                Screen.lookAgain()
                val buttons = listOf("Back", "Undo", "Redo", "Before and after", "More options", "Export").map { Screen.find(it)?.control()?.bounds ?: return@awaitThat null }
                true.takeIf {
                    buttons.zipWithNext().all { (a, b) -> a.right <= b.left + 1 } &&
                        buttons.all { it.left >= 0 && it.right <= metrics.widthPixels && it.width() >= 40 * metrics.density }
                }
            }
        }
    }

    private companion object {
        const val HELP = "Tap something that should be neutral grey"
    }
}
