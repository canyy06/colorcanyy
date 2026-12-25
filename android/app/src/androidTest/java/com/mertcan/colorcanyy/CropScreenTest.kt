package com.mertcan.colorcanyy

import android.app.LocaleManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.CROP_ANGLE
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.Ratio
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.copySettings
import com.mertcan.colorcanyy.data.crop
import com.mertcan.colorcanyy.data.flip
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The Crop tool on the screen, with the real engine: a finger, a keyboard and a screen reader. */
@RunWith(AndroidJUnit4::class)
class CropScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "crop-screen-test").apply {
        deleteRecursively()
        mkdirs()
    }
    private val density = context.resources.displayMetrics.density
    private val engine = Editor.open(dir.path, (4L shl 30).toULong())

    /** Around the engine's commands. */
    @Volatile
    private var before: (command: String) -> Unit = {}

    @Volatile
    private var after: (command: String) -> Unit = {}
    private val host = EditorHost {
        object : EditorInterface by engine {
            override fun execute(photoId: ULong?, command: String, paramsJson: String): String {
                before(command)
                return engine.execute(photoId, command, paramsJson).also { after(command) }
            }
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val edits = EditQueue(scope)
    private var scenario: ActivityScenario<MainActivity>? = null
    private var sections by mutableStateOf(listOf(Section.Crop))
    private var id = 0uL
    private lateinit var viewModel: EditorViewModel

    @After
    fun close() {
        scenario?.close()
        if (Build.VERSION.SDK_INT >= 33) speak(null)
        engine.close()
        dir.deleteRecursively()
    }

    private fun speak(language: String?) {
        if (Build.VERSION.SDK_INT < 33) return
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            if (language == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language)
    }

    /** Left half red, right half blue. */
    private fun halves() = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until 300) for (y in 0 until 200) setPixel(x, y, if (x < 150) Color.rgb(200, 40, 40) else Color.rgb(40, 40, 200))
    }

    private fun import(bitmap: Bitmap): ULong {
        val source = File(dir, "photo.png")
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { host.call { it.importPhoto(source.path) } }.photo.id
    }

    private fun open(language: String = "en", frame: String = "Crop frame", photo: Bitmap = halves(), prepare: () -> Unit = {}) {
        speak(language)
        id = import(photo)
        prepare()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        show()
        Screen.await(frame)
    }

    private fun show(again: Boolean = false) {
        if (!again) viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits)
        val exports = ExportViewModel(id, Exporter(scope, host, edits, Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) })
        scenario!!.onActivity {
            it.setContent { ColorCanyyTheme { EditorScreen(viewModel, exports, sections, onSections = { sections = it }, onBack = {}) } }
        }
    }

    // after the edits before it: while the frame's photo is rendered the engine has no crop, and a step comes after its change
    private fun steps() = runBlocking { edits.run { (engine.history(id).labels.size - 1).coerceAtLeast(0) } }
    private fun crop() = runBlocking { edits.run { engine.crop(id) } }
    private fun awaitStep(count: Int) = Screen.awaitThat("step $count, there are ${steps()}") { true.takeIf { steps() == count } }
    private fun awaitCrop(what: String, condition: (Crop) -> Boolean): Crop =
        Screen.awaitThat("$what, it is ${crop()}") { crop().takeIf(condition) }

    /** How much wider than high the engine cuts it. */
    private fun cut() = engine.renderPreview(PreviewRequest(id, 300u, 300u, false)).let { it.width.toDouble() / it.height.toDouble() }

    /** The frame's place on the screen, as the screen draws it: a margin for a finger around the photo. */
    private fun frame(): android.graphics.RectF {
        val area = Screen.await("Crop frame").bounds
        val crop = viewModel.state.value.crop!!.crop!!
        check(crop.angle == 0.0 && !crop.flipH && !crop.flipV)
        val size = viewModel.size(crop)
        val margin = 24 * density
        val scale = minOf((area.width() - 2 * margin) / size.width, (area.height() - 2 * margin) / size.height).toFloat()
        val (width, height) = size.width.toFloat() * scale to size.height.toFloat() * scale
        val (left, top) = area.exactCenterX() - width / 2 to area.exactCenterY() - height / 2
        return with(crop.rect) {
            android.graphics.RectF(left + this.left.toFloat() * width, top + this.top.toFloat() * height, left + right.toFloat() * width, top + bottom.toFloat() * height)
        }
    }

    @Test
    fun aCornerResizesAndTheInsideMovesInOneStepEach() {
        open()
        val before = frame()
        Screen.Finger(before.right, before.bottom).apply {
            move(dx = -before.width() / 2, dy = -before.height() / 4)
            assertEquals("nothing is saved before the finger is lifted", 0, steps())
            lift()
        }
        awaitStep(1)
        val resized = crop().rect
        assertEquals(0.0, resized.left, 0.0)
        assertEquals(0.5, resized.right, 0.08)
        assertEquals(0.75, resized.bottom, 0.08)
        assertEquals(resized.width * 1.5 / resized.height, cut(), 0.05)

        val inside = frame()
        Screen.Finger(inside.centerX(), inside.centerY()).apply {
            move(dx = before.width() / 4)
            lift()
        }
        awaitStep(2)
        val moved = crop().rect
        assertEquals(resized.width, moved.width, 1e-9)
        assertTrue("$moved", moved.left > 0.15 && moved.top == 0.0)
        // a tap is no edit
        Screen.tap(frame().centerX().toInt(), frame().centerY().toInt())
        SystemClock.sleep(400)
        assertEquals(2, steps())
    }

    @Test
    fun aRatioIsKeptAndCanBeSwapped() {
        open()
        Screen.await("4:5").click()
        awaitCrop("4:5") { it.ratio == Ratio(4, 5) }
        assertEquals(0.8, cut(), 0.02)
        val at = frame()
        Screen.Finger(at.left, at.top).apply {
            move(dx = 60f, dy = 10f)
            lift()
        }
        awaitStep(2)
        assertEquals(0.8, cut(), 0.02)
        Screen.await("Swap sides").click()
        awaitCrop("5:4") { it.ratio == Ratio(5, 4) }
        assertEquals(1.25, cut(), 0.02)
        assertTrue(Screen.await("5:4").control().checkedOrSelected())
        // nothing changes in the photo, so it is no step of its own
        val before = steps()
        Screen.await("Free").click()
        Screen.awaitThat("the free shape") { true.takeIf { viewModel.state.value.crop!!.crop!!.ratio == null } }
        Screen.await("Light").click()
        Screen.awaitGone("Crop frame")
        Screen.await("Crop").click()
        val shape = frame()
        assertEquals(before, steps())
        Screen.Finger(shape.right, shape.centerY()).apply {
            move(dx = -shape.width() / 2)
            lift()
        }
        assertTrue("${cut()}", awaitCrop("the narrow frame") { it.ratio == null }.rect.height > 0.9 && cut() < 0.8)
    }

    private fun Screen.Node.checkedOrSelected() = checked || selected

    @Test
    fun theSliderStraightensAndADoubleTapBringsItBack() {
        open()
        Screen.await("Straighten").apply {
            setProgress(10f)
        }
        val turned = awaitCrop("10 degrees") { it.angle == 10.0 }
        assertTrue("${turned.rect}", turned.rect.width < 0.95)
        assertEquals(10.0, engine.sliders(id).getValue(CROP_ANGLE).value, 0.0)
        val finger = Screen.await("Straighten").bounds.let { Screen.Finger(it.exactCenterX(), it.exactCenterY()) }
        finger.move(dx = 150f)
        assertEquals(1, steps())
        finger.lift()
        awaitStep(2)
        assertTrue("${crop()}", crop().angle > 10)
        Screen.await("Straighten").act("Reset")
        val back = awaitCrop("0 degrees") { it.angle == 0.0 }
        assertEquals(1.0, back.rect.width, 1e-6)
    }

    @Test
    fun turningFlippingAndResettingFromTheButtons() {
        open()
        Screen.await("Rotate left").click()
        awaitCrop("turned") { it.turned }
        assertEquals(2 / 3.0, cut(), 0.02)
        Screen.await("Flip horizontally").click()
        // the engine does not say so in its history, the screen still knows
        Screen.awaitThat("the flip") { true.takeIf { steps() == 2 } }
        assertTrue(viewModel.state.value.crop!!.crop!!.flipH)
        Screen.await("Straighten").setProgress(5f)
        val seen = awaitCrop("5 degrees as it looks") { it.shownAngle == 5.0 }
        assertTrue(seen.flipH && seen.angle == -5.0)
        Screen.await("Reset").click()
        val reset = awaitCrop("no crop") { it.rect == CropRect.Full && it.angle == 0.0 && !it.flipH }
        assertTrue(reset.turned)
        assertEquals(2 / 3.0, cut(), 0.02)
    }

    @Test
    fun aScreenReaderAndAKeyboardCanDoIt() {
        open()
        Screen.await("Crop frame").act("Smaller")
        val smaller = awaitCrop("a smaller frame") { it.rect.width < 0.95 }
        if (Build.VERSION.SDK_INT >= 30) Screen.await("90% of the width, 90% of the height, 5% from the left, 5% from the top")
        Screen.await("Crop frame").act("Move right")
        awaitCrop("the frame further right") { it.rect.left > smaller.rect.left + 0.01 }
        val before = steps()
        Screen.awaitThat("the keyboard on the frame") {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            SystemClock.sleep(200)
            true.takeIf { Screen.find("Crop frame")?.focused == true }
        }
        val left = crop().rect.left
        val down = SystemClock.uptimeMillis()
        repeat(3) { instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, it)) }
        instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, 0))
        awaitStep(before + 1)
        assertEquals(left - 0.03, crop().rect.left, 1e-6)
    }

    @Test
    fun turningThePhoneKeepsTheHeldFrame() {
        open()
        val at = frame()
        val finger = Screen.Finger(at.right, at.bottom)
        finger.move(dx = -at.width() / 3, dy = -at.height() / 3)
        scenario!!.recreate()
        awaitStep(1)
        finger.letGo()
        assertTrue("${crop()}", crop().rect.width < 0.8)
        show(again = true)
        Screen.await("Crop frame")
        assertEquals(crop(), viewModel.state.value.crop!!.crop)
    }

    @Test
    fun anotherToolShowsThePhotoCropped() {
        open()
        Screen.await("1:1").click()
        awaitCrop("1:1") { it.ratio == Ratio(1, 1) }
        Screen.await("Light").click()
        Screen.awaitGone("Crop frame")
        assertNull(viewModel.state.value.crop)
        val image = viewModel.state.value.image!!
        assertEquals(1.0, image.width.toDouble() / image.height, 0.02)
        Screen.await("Crop").click()
        Screen.await("Crop frame")
        val whole = Screen.awaitThat("the whole photo") { viewModel.state.value.crop?.image }
        assertEquals(1.5, whole.width.toDouble() / whole.height, 0.02)
        assertEquals("looking is no edit", 1, steps())
    }

    @Test
    fun thePhotoOpenedAgainHasItsFrame() {
        val crop = Crop().withRatio(Ratio(1, 1), Crop().size(300, 200))
        open { engine.setCrop(id, crop, CropEdit.Frame) }
        assertEquals(crop, viewModel.state.value.crop!!.crop)
        assertEquals(1, steps())
        leave()
        show()
        Screen.awaitThat("the frame") { true.takeIf { viewModel.state.value.crop?.image != null } }
        assertEquals(crop, viewModel.state.value.crop!!.crop)
        assertEquals(1, steps())
    }

    private fun leave() = instrumentation.runOnMainSync { ViewModelStore().apply { put("editor", viewModel as ViewModel) }.clear() }

    /** Nothing in the names of the steps tells how. */
    @Test
    fun aPhotoCroppedByAnotherAppHasItsFrame() {
        open {
            engine.flip(id, horizontally = true)
            engine.execute(id, "crop.set", """{"rect": [0.1, 0.2, 0.6, 0.9]}""")
        }
        assertEquals(Crop(CropRect(0.1, 0.2, 0.6, 0.9), flipH = true), viewModel.state.value.crop!!.crop)
        Screen.await("Rotate left").click()
        awaitStep(3)
        assertEquals(crop(), Screen.awaitThat("the turned frame") { viewModel.state.value.crop!!.crop!!.takeIf { it.turned } })
    }

    /** The crop that was copied can have any shape. */
    @Test
    fun aPastedCropMovesTheFrame() {
        val other = import(halves())
        val left = Crop(CropRect(0.0, 0.0, 0.5, 1.0))
        engine.setCrop(other, left, CropEdit.Frame)
        engine.copySettings(other, listOf("crop"))
        open()
        Screen.await("1:1").click()
        awaitCrop("1:1") { it.ratio == Ratio(1, 1) }
        instrumentation.runOnMainSync { viewModel.paste() }
        Screen.awaitThat("the pasted frame") { true.takeIf { viewModel.state.value.crop?.let { it.crop == left && !it.outdated } == true } }
        assertEquals(left, crop())
    }

    @Test
    fun aPhotoWithoutLinesSaysSo() {
        open(photo = Bitmap.createBitmap(90, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) })
        Screen.awaitThat("the open button") { Screen.find("Auto")?.control()?.takeIf { it.enabled } }.click()
        Screen.await("No straight lines found to level the photo.")
        assertEquals(0, steps())
    }

    @Test
    fun theHistoryNamesTheSteps() {
        open()
        Screen.await("1:1").click()
        awaitStep(1)
        Screen.await("Rotate left").click()
        awaitStep(2)
        Screen.await("More options").click()
        Screen.await("History").click()
        Screen.await("Aspect ratio")
        Screen.await("Rotate")
        assertFalse(Screen.nodes().any { node -> node.texts.any { "crop:" in it } })
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun turkishHasItAllToo() {
        open("tr", frame = "Kırpma çerçevesi")
        for (text in listOf("Kırp", "Serbest", "Orijinal", "Yönü değiştir", "Düzleştir", "Otomatik", "Sola döndür", "Yatay çevir", "Dikey çevir", "Sıfırla", "Kılavuz çizgileri")) Screen.await(text)
        Screen.await("Kırpma çerçevesi").act("Küçült")
        Screen.await("Genişliğin %90 kadarı, yüksekliğin %90 kadarı; soldan %5, üstten %5 içeride")
    }

    /** With nowhere to go, an arrow must not hold a keyboard without a Tab key on the frame, nor a screen reader say it moved. */
    @Test
    fun theWholePhotoDoesNotHoldAnArrow() {
        open()
        assertFalse(Screen.await("Crop frame").act("Move left"))
        val at = frame()
        Screen.Finger(at.centerX(), at.centerY()).apply {
            move(dx = 100f)
            lift()
        }
        Screen.awaitThat("the keyboard on the frame") {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            SystemClock.sleep(200)
            true.takeIf { Screen.find("Crop frame")?.focused == true }
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        Screen.awaitThat("the keyboard below the frame") { true.takeIf { Screen.find("Crop frame")?.focused == false } }
        assertEquals(0, steps())
    }

    /** What the first finger did is not done again to the turned photo. */
    @Test
    fun aButtonPressedWhileTheFrameIsHeldEndsTheDrag() {
        open()
        val at = frame()
        val finger = Screen.Finger(at.right, at.centerY())
        finger.move(dx = -at.width() / 4)
        instrumentation.runOnMainSync { viewModel.rotate() }
        awaitStep(2)
        val turned = crop()
        finger.move(dx = 4f, dy = 4f)
        finger.lift()
        SystemClock.sleep(400)
        assertEquals(turned, crop())
        assertEquals(2, steps())
        assertEquals(1.0, turned.rect.width, 1e-6)
    }

    @Test
    fun aNarrowFrameCanBeMoved() {
        open(photo = Bitmap.createBitmap(1000, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) })
        instrumentation.runOnMainSync { viewModel.setRatio(Ratio(9, 16)) }
        val narrow = awaitCrop("9:16") { it.ratio == Ratio(9, 16) }.rect
        Screen.awaitThat("the narrow frame") { true.takeIf { viewModel.state.value.crop!!.crop!!.rect == narrow } }
        val at = frame()
        Screen.Finger(at.centerX() + at.width() / 3, at.centerY()).apply {
            move(dx = 60 * density)
            lift()
        }
        awaitStep(2)
        assertEquals(narrow.width, crop().rect.width, 1e-9)
        assertTrue("${crop()}", crop().rect.left > narrow.left + 0.1)
    }

    @Test
    fun theChosenShapeIsInSight() {
        open { engine.setCrop(id, Crop(ratio = Ratio(16, 9)).withRatio(Ratio(16, 9), Crop().size(300, 200)), CropEdit.Ratio) }
        val width = context.resources.displayMetrics.widthPixels
        Screen.awaitThat("16:9") { Screen.find("16:9")?.bounds?.takeIf { it.width() > 24 * density && it.left >= 0 && it.right <= width } }
    }

    private fun tilted() = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888).apply {
        Canvas(this).apply {
            drawColor(Color.rgb(200, 210, 230))
            rotate(4f, 450f, 300f)
            drawRect(-200f, 330f, 1100f, 900f, Paint().apply { color = Color.rgb(30, 50, 90) })
        }
    }

    /** The photo has lines, and the frame in its corner makes room for the angle. */
    @Test
    fun aSmallFrameInACornerIsLevelledAndThatIsSaid() {
        open(photo = tilted()) { engine.setCrop(id, Crop(CropRect(0.0, 0.0, 0.05, 0.05)), CropEdit.Frame) }
        Screen.awaitThat("the open button") { Screen.find("Auto")?.control()?.takeIf { it.enabled } }.click()
        Screen.awaitThat("what was done") { Screen.nodes().firstOrNull { node -> node.live && node.texts.any { it.startsWith("Straightened: ") } } }
        assertEquals(-4.0, awaitCrop("level") { it.angle != 0.0 }.angle, 0.5)
        assertNull(Screen.find("No straight lines found to level the photo."))
    }

    @Test
    fun turningTwiceIsSaidTwice() {
        open()
        Screen.await("Rotate left").click()
        Screen.await("Rotate left: done")
        Screen.await("Rotate left").click()
        Screen.await("Rotate left: done\u00A0")
    }

    /** The engine keeps such a step and saves it later: the frame is known as before. */
    @Test
    fun aFlipThatIsNotSavedYetKeepsTheFrame() {
        open()
        after = { if (it == "photo.flipHorizontal") throw EditorException.NotSaved("disk") }
        Screen.await("Flip horizontally").click()
        Screen.awaitThat("the message") { viewModel.state.value.notice }
        SystemClock.sleep(500)
        assertTrue("${viewModel.state.value.crop}", viewModel.state.value.crop?.crop?.flipH == true)
    }

    /** The second step was made for a photo that is flipped, which it never was. */
    @Test
    fun aStepAfterOneThatWentWrongIsNotDone() {
        open()
        before = { if (it == "photo.flipHorizontal") throw EditorException.NotSaved("disk") }
        instrumentation.runOnMainSync {
            viewModel.flip(horizontally = true)
            viewModel.rotate()
        }
        Screen.awaitThat("the frame as it was") { true.takeIf { viewModel.state.value.crop?.let { it.crop == Crop() && it.image != null } == true } }
        SystemClock.sleep(300)
        assertEquals(Crop(), viewModel.state.value.crop?.crop)
        assertEquals(0, steps())
        assertEquals(1.5, cut(), 0.02)
    }

    /** The frame moves on while the last one is still being saved. */
    @Test
    fun quickStepsAreAllKept() {
        open()
        instrumentation.runOnMainSync {
            repeat(6) {
                viewModel.moveCrop(CropEdit.Frame) { crop -> crop.resized(-0.05, viewModel.size(crop)) }
                viewModel.endCrop(CropEdit.Frame)
                viewModel.rotate()
            }
            viewModel.set(CROP_ANGLE, 3.0)
        }
        awaitStep(13)
        val shown = viewModel.state.value.crop!!.crop!!
        assertEquals(shown, crop())
        assertFalse(shown.turned)
        assertTrue(abs(cut() - shown.rect.width * 1.5 / shown.rect.height) < 0.05)
        Screen.awaitThat("the photo upright") { true.takeIf { viewModel.state.value.crop?.image?.let { it.width > it.height } == true } }
    }
}
