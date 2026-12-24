package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.Ratio
import com.mertcan.colorcanyy.data.TEMPERATURE
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.crop
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.ui.editor.CopyGroup
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What is done at the photo itself and in the bar above it, with the real engine: a finger, a keyboard and a screen reader. */
@RunWith(AndroidJUnit4::class)
class PhotoToolsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "photo-tools-test").apply {
        deleteRecursively()
        mkdirs()
    }
    private val engine = Editor.open(dir.path, (4L shl 30).toULong())
    private val host = EditorHost { engine }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val edits = EditQueue(scope)
    private var scenario: ActivityScenario<MainActivity>? = null
    private var sections by mutableStateOf(emptyList<Section>())
    private var id = 0uL
    private var left = false
    private lateinit var viewModel: EditorViewModel

    @After
    fun close() {
        scenario?.close()
        engine.close()
        dir.deleteRecursively()
    }

    /** Left half warm, right half cold, neither far from grey. */
    private fun halves(width: Int = 300, height: Int = 200) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.rgb(150, 130, 112))
        for (x in width / 2 until width) for (y in 0 until height) setPixel(x, y, Color.rgb(112, 130, 150))
    }

    private fun open(section: Section, photo: Bitmap = halves(), prepare: () -> Unit = {}) {
        sections = listOf(section)
        val source = File(dir, "photo.png")
        source.outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        id = runBlocking { host.call { it.importPhoto(source.path) } }.photo.id
        prepare()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits)
        show()
    }

    private fun show(textSize: Float = 1f) {
        val exports = ExportViewModel(id, Exporter(scope, host, edits, Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) })
        scenario!!.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
                    ColorCanyyTheme { EditorScreen(viewModel, exports, sections, onSections = { sections = it }, onBack = { left = true }) }
                }
            }
        }
        // it asks for the photo once it has been drawn: a button pressed before belongs to the last one
        Screen.awaitThat("the photo") { true.takeIf { viewModel.state.value.opened } }
    }

    private fun value(control: String) = engine.sliders(id).getValue(control).value
    private fun steps() = (engine.history(id).labels.size - 1).coerceAtLeast(0)

    private fun awaitValue(control: String, value: Double) =
        Screen.awaitThat("$control at $value, it is at ${value(control)}") { true.takeIf { value(control) == value && viewModel.state.value.controls[control]?.value == value } }

    private fun set(control: String, value: Double) {
        instrumentation.runOnMainSync { viewModel.set(control, value) }
        awaitValue(control, value)
    }

    /** The button named [name] once it can be pressed, or cannot. */
    private fun awaitButton(name: String, enabled: Boolean = true) =
        Screen.awaitThat("$name, enabled: $enabled, ${engine.history(id)}") { Screen.find(name)?.control()?.takeIf { it.enabled == enabled } }

    /** Where the photo is on the screen: as large as fits, in the middle of what [name] covers. */
    private fun photoIn(name: String): android.graphics.RectF {
        Screen.await(name)
        Screen.awaitStill()
        val area = Screen.await(name).bounds
        val image = viewModel.state.value.image!!
        val scale = minOf(area.width().toFloat() / image.width, area.height().toFloat() / image.height)
        val (width, height) = image.width * scale to image.height * scale
        return android.graphics.RectF(0f, 0f, width, height).apply { offset(area.exactCenterX() - width / 2, area.exactCenterY() - height / 2) }
    }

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
        Screen.awaitThat("a colder photo") { true.takeIf { value(TEMPERATURE) < -5 } }
        assertEquals(2, steps())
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
        instrumentation.runOnMainSync { viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits) }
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
        instrumentation.runOnMainSync { viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits) }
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
