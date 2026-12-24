package com.mertcan.colorcanyy

import android.app.LocaleManager
import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.LocaleList
import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.children
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.controls
import com.mertcan.colorcanyy.engine.Editor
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
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The tools under a photo, used by a finger, by a keyboard and by a screen reader. Choosing the app's language needs Android 13. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class SlidersTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "sliders-test").apply {
        deleteRecursively()
        mkdirs()
    }
    private val density = context.resources.displayMetrics.density
    private val languages = context.getSystemService(LocaleManager::class.java)
    private val engine = Editor.open(dir.path, (4L shl 30).toULong())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var scenario: ActivityScenario<MainActivity>? = null
    private var sections by mutableStateOf(emptyList<Section>())
    private var id = 0uL
    private lateinit var viewModel: EditorViewModel
    private lateinit var exports: ExportViewModel

    @After
    fun close() {
        scenario?.close()
        languages.applicationLocales = LocaleList.getEmptyLocaleList()
        engine.close()
        dir.deleteRecursively()
    }

    private fun open(language: String = "en", slider: String = "Exposure") {
        languages.applicationLocales = LocaleList.forLanguageTags(language)
        val host = EditorHost { engine }
        val source = File(dir, "photo.png")
        val bitmap = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        id = runBlocking { host.call { it.importPhoto(source.path) } }.photo.id
        viewModel = EditorViewModel(id, host, Thumbnails(host), EditQueue(scope))
        exports = ExportViewModel(id, host, Exporter(scope, host, Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) })
        scenario = ActivityScenario.launch(MainActivity::class.java)
        show()
        Screen.await(slider)
    }

    private fun show() {
        scenario!!.onActivity {
            it.setContent { ColorCanyyTheme { EditorScreen(viewModel, exports, sections, onSections = { sections = it }, onBack = {}) } }
        }
    }

    private fun engineHas(control: String = "light.exposure") = engine.controls(id).getValue(control).value

    /** The first edit also puts what the photo was before it on the list. */
    private fun steps() = (JSONObject(engine.execute(id, "history.list", "{}")).getJSONArray("history").length() - 1).coerceAtLeast(0)

    private fun awaitEngine(value: Double, control: String = "light.exposure") =
        Screen.awaitThat("$control at $value, it is at ${engineHas(control)}") { true.takeIf { engineHas(control) == value } }

    private fun Screen.Node.finger() = Screen.Finger(bounds.exactCenterX(), bounds.exactCenterY())

    @Test
    fun aFingerMovesTheValueFromWhereItIsInOneStep() {
        open()
        val before = steps()
        val finger = Screen.await("Exposure").finger()
        finger.move(dx = 250f)
        val first = Screen.awaitThat("a higher value") { engineHas().takeIf { it > 0 } }
        finger.move(dx = 100f)
        finger.lift()
        Screen.awaitThat("the step") { true.takeIf { steps() == before + 1 } }
        val second = engineHas()
        assertTrue("$first, $second", second > first && second < 5)

        // a second drag goes on from there, wherever the finger is put down
        val bounds = Screen.await("Exposure").bounds
        Screen.Finger(bounds.right - 200f, bounds.exactCenterY()).apply {
            move(dx = -100f)
            lift()
        }
        Screen.awaitThat("the second step") { true.takeIf { steps() == before + 2 } }
        assertTrue("$second, ${engineHas()}", engineHas() < second && engineHas() > 0)
    }

    @Test
    fun aTapChangesNothingAndADoubleTapResets() {
        open()
        instrumentation.runOnMainSync { viewModel.set("light.exposure", 2.0) }
        awaitEngine(2.0)
        val bounds = Screen.await("Exposure").bounds
        Screen.tap(bounds.left + 100, bounds.centerY())
        SystemClock.sleep(600) // longer than a double tap may take
        assertEquals(2.0, engineHas(), 0.0)

        Screen.tap(bounds.left + 100, bounds.centerY())
        SystemClock.sleep(80)
        Screen.tap(bounds.left + 100, bounds.centerY())
        awaitEngine(0.0)
        assertTrue(Screen.await("Exposure reset to 0.00").live)
    }

    @Test
    fun scrollingThePanelMovesNoSlider() {
        open()
        val before = steps()
        val contrast = Screen.await("Contrast")
        val top = contrast.bounds.top
        contrast.finger().apply {
            move(dx = 6f, dy = -300f)
            lift()
        }
        Screen.awaitThat("the panel to scroll") { true.takeIf { (Screen.find("Contrast")?.bounds?.top ?: 0) < top } }
        assertEquals(before, steps())
    }

    @Test
    fun aNumberCanBeTyped() {
        open()
        val bounds = Screen.await("Exposure").bounds
        Screen.tap(bounds.right - 60, bounds.top + 40)
        Screen.awaitThat("the number field") { Screen.nodes().firstOrNull { it.editable } }.type("-1,5")
        Screen.await("OK").click()
        awaitEngine(-1.5)
        Screen.await("−1.50")

        // out of the range, from the screen reader's menu
        Screen.await("Exposure").act("Type a value")
        val field = Screen.awaitThat("the number field") { Screen.nodes().firstOrNull { it.editable } }
        field.type("what")
        Screen.awaitThat("the closed button") { Screen.find("OK")?.control()?.takeIf { !it.enabled } }
        field.type("70")
        Screen.await("Change sign").click()
        Screen.awaitThat("the open button") { Screen.find("OK")?.control()?.takeIf { it.enabled } }.click()
        awaitEngine(-5.0)
    }

    @Test
    fun aScreenReaderHasTheValueAndEveryAction() {
        open()
        val slider = Screen.await("Exposure")
        assertTrue(slider.texts.toString(), "0.00" in slider.texts)
        slider.setProgress(0.5f)
        awaitEngine(0.5)
        Screen.await("+0.50")
        Screen.await("Exposure").act("Reset")
        awaitEngine(0.0)
        Screen.await("Exposure reset to 0.00")
    }

    @Test
    fun turningThePhoneEndsTheDragAndKeepsItsValue() {
        open()
        val before = steps()
        val finger = Screen.await("Exposure").finger()
        finger.move(dx = 250f)
        val value = Screen.awaitThat("a higher value") { engineHas().takeIf { it > 0 } }
        scenario!!.recreate()
        Screen.awaitThat("the end of the drag") { true.takeIf { steps() == before + 1 } }
        assertTrue(engineHas() >= value)
        finger.letGo()
        show()
        val text = String.format(java.util.Locale.ROOT, "+%.2f", engineHas())
        assertTrue(text in Screen.await("Exposure").texts)
    }

    @Test
    fun goingToTheBackgroundSavesAHeldSlider() {
        open()
        val before = steps()
        val finger = Screen.await("Exposure").finger()
        finger.move(dx = 250f)
        scenario!!.moveToState(Lifecycle.State.CREATED)
        Screen.awaitThat("the end of the drag") { true.takeIf { steps() == before + 1 } }
        assertTrue(engineHas() > 0)
        finger.letGo()
    }

    @Test
    fun aHeldKeyIsOneStep() {
        open()
        val before = steps()
        val down = SystemClock.uptimeMillis()
        // the keyboard finds its way to the slider
        Screen.awaitThat("the keyboard on the slider") {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            SystemClock.sleep(200)
            true.takeIf { Screen.find("Exposure")?.focused == true }
        }
        repeat(5) { instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, it)) }
        instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, 0))
        Screen.awaitThat("the step") { true.takeIf { steps() == before + 1 } }
        assertEquals(0.05, engineHas(), 1e-9)
    }

    @Test
    fun aTabOpensWhereItWasLeft() {
        open()
        assertTrue(Screen.await("Light").control().selected)
        for (notReady in listOf("Presets", "Crop", "Masks", "Retouch", "Curve", "Brightness")) assertNull(Screen.find(notReady))
        Screen.await("Effects").click()
        Screen.await("Dehaze")
        Screen.await("Grain").click()
        Screen.await("Roughness")
        Screen.await("Color").click()
        Screen.await("Vibrance")
        assertFalse(Screen.await("Effects").control().selected)
        Screen.await("Effects").click()
        Screen.await("Roughness")
    }

    @Test
    fun everyToolIsInTurkishToo() {
        open("tr", slider = "Pozlama")
        instrumentation.runOnMainSync { viewModel.set("light.exposure", -0.35) }
        Screen.await("−0,35")
        Screen.await("Pozlama").act("Sıfırla")
        Screen.await("Pozlama sıfırlandı: 0,00")
        Screen.await("Pozlama").act("Değer yaz")
        Screen.await("−5,00 ile +5,00 arası")
        Screen.await("Tamam")
        Screen.await("İptal").click()
        Screen.await("Renk").click()
        Screen.await("Canlılık")
        Screen.await("Doygunluk")
        Screen.await("Efektler").click()
        Screen.await("Pus giderme")
        Screen.await("Vinyet").click()
        Screen.await("Orta nokta")
        Screen.await("Detay").click()
        Screen.await("Maskeleme")
        Screen.await("Gürültü").click()
        Screen.await("Miktar, Parlaklık gürültüsü")
    }

    /** The same sentence twice is no change that a screen reader would read out, so it goes when it is not true any more. */
    @Test
    fun everyResetIsAnnounced() {
        open()
        val announcement = "Exposure reset to 0.00"
        repeat(2) {
            instrumentation.runOnMainSync { viewModel.set("light.exposure", 2.0) }
            awaitEngine(2.0)
            Screen.awaitThat("the announcement to go") { true.takeIf { Screen.find(announcement) == null } }
            Screen.await("Exposure").act("Reset")
            assertTrue(Screen.await(announcement).live)
        }
        // nor does it stay for someone who reads the screen later
        Screen.awaitThat("the announcement to go") { true.takeIf { Screen.find(announcement) == null } }
    }

    @Test
    fun theMiddleOfTheDPadOpensTheNumberField() {
        open()
        Screen.awaitThat("the keyboard on the slider") {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            SystemClock.sleep(200)
            true.takeIf { Screen.find("Exposure")?.focused == true }
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        val field = Screen.awaitThat("the number field") { Screen.nodes().firstOrNull { it.editable } }
        // a label belongs to the field it is in
        Screen.awaitThat("the field's label") { Screen.nodes().firstOrNull { "Exposure" in it.texts && field.bounds.contains(it.bounds) } }
        field.type("what")
        Screen.await("Type a number from −5.00 to +5.00")
    }

    /** While one slider is held the others stand still, and none of them jumps when it is let go. */
    @Test
    fun aSecondFingerNeitherMovesItsSliderNorMakesItJump() {
        open()
        val (exposure, contrast) = Screen.await("Exposure").bounds to Screen.await("Contrast").bounds
        Screen.TwoFingers(exposure.exactCenterX() to exposure.exactCenterY(), contrast.exactCenterX() to contrast.exactCenterY()).apply {
            move(first = 100f, second = 0f)
            move(first = 0f, second = 200f)
            liftFirst()
            moveSecond(3f)
            liftSecond()
        }
        Screen.awaitThat("the first slider") { true.takeIf { engineHas() > 0 } }
        SystemClock.sleep(300)
        assertEquals(0.0, engineHas("light.contrast"), 3.0)
    }

    @Test
    fun aDoubleTapOnTheNumberResetsToo() {
        open()
        instrumentation.runOnMainSync { viewModel.set("light.exposure", 2.0) }
        awaitEngine(2.0)
        val bounds = Screen.await("Exposure").bounds
        Screen.tap(bounds.right - 60, bounds.top + 40)
        SystemClock.sleep(80)
        Screen.tap(bounds.right - 60, bounds.top + 40)
        awaitEngine(0.0)
        assertNull(Screen.nodes().firstOrNull { it.editable })
    }

    @Test
    fun theKeyboardGoesFromSliderToSlider() {
        open()
        Screen.awaitThat("the keyboard on the slider") {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            SystemClock.sleep(200)
            true.takeIf { Screen.find("Exposure")?.focused == true }
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
        Screen.awaitThat("the keyboard on the next one") { true.takeIf { Screen.find("Contrast")?.focused == true } }
    }

    @Test
    fun theNumberFieldKeepsTheKeyboardWhenThePhoneTurns() {
        open()
        // through the app's own way in, which keeps what was open
        Screen.await("Exposure").act("Type a value")
        Screen.awaitThat("the number field") { Screen.nodes().firstOrNull { it.editable && it.focused } }
        var landscape = false
        scenario!!.onActivity { landscape = it.resources.configuration.screenWidthDp > it.resources.configuration.screenHeightDp }
        assertFalse(landscape)
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90)
        try {
            Screen.awaitThat("the turned screen") {
                scenario!!.onActivity { landscape = it.resources.configuration.screenWidthDp > it.resources.configuration.screenHeightDp }
                true.takeIf { landscape }
            }
            show()
            Screen.awaitThat("the field with the keyboard") { Screen.nodes().firstOrNull { it.editable && it.focused } }
            Screen.await("OK")
        } finally {
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
        }
    }

    /** At the edge of the screen Android takes a finger for its back gesture, unless the slider asks for it. */
    @Test
    fun theHandleOfASliderAtItsEndIsNotTheBackGesture() {
        sections = listOf(Section.Grain)
        open(slider = "Roughness")
        val bounds = Screen.await("Amount").bounds
        val handle = Rect(bounds.left, bounds.bottom - 30, bounds.left + (26 * density).toInt(), bounds.bottom - 20)
        Screen.awaitThat("the slider to keep the back gesture out") {
            var rects = emptyList<Rect>()
            scenario!!.onActivity { activity ->
                val root = activity.window.decorView
                val views = generateSequence(listOf(root)) { level -> level.filterIsInstance<ViewGroup>().flatMap { it.children }.ifEmpty { null } }.flatten()
                rects = views.flatMap { it.systemGestureExclusionRects }.toList()
            }
            true.takeIf { rects.any { it.contains(handle) } }
        }
    }

    /** Half of a split screen is wider than high too, and text can be twice as large. */
    @Test
    fun theSectionsKeepTheirWordsWhole() {
        sections = listOf(Section.Effects)
        open(slider = "Texture")
        for ((width, height, font) in listOf(Triple(411, 350, 1f), Triple(360, 640, 2f))) {
            scenario!!.onActivity {
                it.setContent {
                    ColorCanyyTheme {
                        CompositionLocalProvider(LocalDensity provides Density(density, font)) {
                            Box(Modifier.size(width.dp, height.dp)) { EditorScreen(viewModel, exports, sections, onSections = { sections = it }, onBack = {}) }
                        }
                    }
                }
            }
            for ((word, section) in listOf("Basic" to Section.Effects, "Vignette" to Section.Vignette, "Grain" to Section.Grain)) {
                instrumentation.runOnMainSync { sections = listOf(section) }
                SystemClock.sleep(500) // the open one comes into view
                val button = Screen.await(word).control().bounds
                // one line of 20 sp with 8 dp above and below, or the 48 dp a finger needs
                assertTrue("$word at $width: $button", button.height() <= (maxOf(48f, 20 * font + 16) + 2) * density)
                val paint = Paint().apply { textSize = 14 * font * density }
                assertTrue("$word at $width: $button", button.width() >= paint.measureText(word) + 24 * density)
            }
        }
    }
}
