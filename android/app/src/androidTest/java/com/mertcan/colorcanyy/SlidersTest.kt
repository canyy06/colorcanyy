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
import androidx.core.graphics.ColorUtils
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
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.PresetsViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.settings.PanelSize
import com.mertcan.colorcanyy.ui.settings.Settings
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
    private var sections by mutableStateOf(listOf(Section.Light))
    private var panel by mutableStateOf(PanelSize.Standard)
    private var id = 0uL
    private lateinit var viewModel: EditorViewModel
    private lateinit var exports: ExportViewModel
    private lateinit var presets: PresetsViewModel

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
        val edits = EditQueue(scope)
        viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits)
        presets = presetsOf(id, host, edits)
        exports = ExportViewModel(id, Exporter(scope, host, edits, Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) })
        scenario = ActivityScenario.launch(MainActivity::class.java)
        show()
        Screen.await(slider)
    }

    private fun show() {
        scenario!!.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalSettings provides Settings(panel = panel)) {
                    ColorCanyyTheme { EditorScreen(viewModel, exports, presets, sections, onSections = { sections = it }, onBack = {}) }
                }
            }
        }
    }

    private fun engineHas(control: String = "light.exposure") = engine.sliders(id).getValue(control).value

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
        assertNull("not ready yet", Screen.find("Presets"))
        Screen.await("Effects").click()
        Screen.await("Dehaze")
        Screen.await("Grain").click()
        Screen.await("Roughness")
        Screen.await("Color").click()
        Screen.await("Temperature")
        assertFalse(Screen.await("Effects").control().selected)
        Screen.await("Effects").click()
        Screen.await("Roughness")
    }

    @Test
    fun everyToolIsInTurkishToo() {
        open("tr", slider = "Pozlama")
        instrumentation.runOnMainSync { viewModel.set("light.exposure", -0.35) }
        Screen.await("−0,35")
        Screen.await("Parlaklık")
        Screen.await("Pozlama").act("Sıfırla")
        Screen.await("Pozlama sıfırlandı: 0,00")
        Screen.await("Pozlama").act("Değer yaz")
        Screen.await("−5,00 ile +5,00 arası")
        Screen.await("Tamam")
        Screen.await("İptal").click()
        Screen.await("Renk").click()
        // on a low screen the white balance has the panel to itself
        scrollTo("Canlılık")
        scrollTo("Doygunluk")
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

    /** The wheel and the sliders below it are for the same two values. */
    @Test
    fun aWheelAndASliderThatAreHeldTogetherDoNotUndoEachOther() {
        sections = listOf(Section.Grading)
        open(slider = "Midtones")
        // so far that the lower half of the wheel and the slider are both there
        Screen.Finger(dp(14).toFloat(), wheel().bounds.exactCenterY()).apply {
            move(dx = 0f, dy = -dp(120).toFloat())
            SystemClock.sleep(300) // no fling
            move(dx = 0f, dy = -1f, steps = 1)
            lift()
        }
        SystemClock.sleep(600)
        Screen.lookAgain()
        for (wheelFirst in listOf(false, true)) {
            instrumentation.runOnMainSync { viewModel.reset(setOf("grading.shadows.hue", "grading.shadows.sat")) }
            awaitEngine(0.0, "grading.shadows.sat")
            val slider = Screen.await("Saturation, Shadows").bounds.let { it.exactCenterX() to it.bottom - 40f }
            val wheel = wheel().bounds.let { it.exactCenterX() to it.bottom - 20f }
            val fingers = if (wheelFirst) Screen.TwoFingers(wheel, slider) else Screen.TwoFingers(slider, wheel)
            fingers.apply {
                move(first = 60 * density, second = 0f)
                move(first = 0f, second = 40 * density)
                move(first = 60 * density, second = 0f)
                liftFirst()
            }
            SystemClock.sleep(400)
            val reached = engineHas("grading.shadows.sat")
            assertTrue("the first finger reached $reached", reached > 20)
            fingers.moveSecond(2 * density)
            SystemClock.sleep(400)
            val after = engineHas("grading.shadows.sat")
            fingers.liftSecond()
            assertEquals(if (wheelFirst) "the slider" else "the wheel", reached, after, 8.0)
            SystemClock.sleep(400)
        }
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
        Screen.awaitThat("the keyboard on the next one") { true.takeIf { Screen.find("Brightness")?.focused == true } }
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
                            Box(Modifier.size(width.dp, height.dp)) { EditorScreen(viewModel, exports, presets, sections, onSections = { sections = it }, onBack = {}) }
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

    /** What is outside the open part of the panel is not on the screen. */
    private fun scrollTo(text: String): Screen.Node {
        for (forward in listOf(true, false)) {
            for (attempt in 1..12) {
                Screen.find(text)?.takeIf { it.there && it.bounds.height() > 40 * density }?.let { return it }
                val moved = Screen.scroll(forward)
                SystemClock.sleep(600) // a finger that comes down on a moving list only stops it
                Screen.lookAgain()
                // the first try can come before the list is ready
                if (!moved && attempt > 1 && Screen.find(text) == null) break
            }
        }
        return Screen.await(text)
    }

    private fun wheel(region: String = "Shadows") = Screen.await("Color wheel, $region")

    private fun shown(control: String) = viewModel.state.value.controls.getValue(control).value

    @Test
    fun eachBandOfTheMixerHasItsOwnSliders() {
        open()
        Screen.await("Color").click()
        Screen.await("Mixer").click()
        assertTrue(Screen.await("Red").control().checked)
        Screen.await("Hue, Red")
        Screen.await("Green").click()
        scrollTo("Saturation, Green").setProgress(40f)
        awaitEngine(40.0, "mixer.green.sat")
        assertEquals(0.0, engineHas("mixer.red.sat"), 0.0)
        Screen.await("Blue").click()
        assertTrue("0" in scrollTo("Saturation, Blue").texts)

        // the open band stays when the phone turns
        scenario!!.recreate()
        show()
        scrollTo("Luminance, Blue")
        scrollTo("Green").click()
        assertTrue("+40" in scrollTo("Saturation, Green").texts)
    }

    @Test
    fun aFingerOnTheWheelSetsHueAndSaturationInOneStep() {
        sections = listOf(Section.Grading)
        open(slider = "Midtones")
        val before = steps()
        val bounds = wheel().bounds
        Screen.tap(bounds.left + 30, bounds.centerY())
        SystemClock.sleep(500)
        assertEquals("a tap changes nothing", 0.0, engineHas("grading.shadows.sat"), 0.0)

        val finger = Screen.Finger(bounds.exactCenterX(), bounds.exactCenterY())
        finger.move(dx = 0f, dy = -40 * density)
        finger.lift()
        Screen.awaitThat("the step") { true.takeIf { steps() == before + 1 } }
        assertEquals("up is a yellow green", 90.0, engineHas("grading.shadows.hue"), 3.0)
        val saturation = engineHas("grading.shadows.sat")
        assertTrue("$saturation", saturation > 10 && saturation < 70)
        assertEquals(0.0, engineHas("grading.midtones.sat"), 0.0)
        assertTrue("%.0f".format(saturation) in scrollTo("Saturation, Shadows").texts)

        // far past the rim is the strongest there is
        scrollTo("Color wheel, Shadows")
        val again = wheel().finger()
        again.move(dx = 300 * density)
        again.lift()
        awaitEngine(100.0, "grading.shadows.sat")
        assertEquals(before + 2, Screen.awaitThat("the second step") { steps().takeIf { it > before + 1 } })
    }

    @Test
    fun aDoubleTapOnTheWheelResetsItsRegionOnly() {
        sections = listOf(Section.Grading)
        open(slider = "Midtones")
        instrumentation.runOnMainSync {
            for (part in listOf("hue", "sat", "lum")) viewModel.set("grading.shadows.$part", 50.0)
            viewModel.set("grading.midtones.sat", 20.0)
        }
        awaitEngine(20.0, "grading.midtones.sat")
        val before = steps()
        val bounds = wheel().bounds
        Screen.tap(bounds.centerX(), bounds.centerY())
        SystemClock.sleep(80)
        Screen.tap(bounds.centerX(), bounds.centerY())
        assertTrue(Screen.await("Shadows reset").live)
        for (part in listOf("hue", "sat", "lum")) awaitEngine(0.0, "grading.shadows.$part")
        Screen.awaitThat("one step") { true.takeIf { steps() == before + 1 } }
        assertEquals(20.0, engineHas("grading.midtones.sat"), 0.0)
        assertTrue("Hue 0, saturation 0" in wheel().texts)
    }

    /** The middle of the wheel has no angle. */
    @Test
    fun theHueStaysWhenTheSaturationGoesToZero() {
        sections = listOf(Section.Grading)
        open(slider = "Midtones")
        instrumentation.runOnMainSync {
            viewModel.set("grading.shadows.hue", 90.0)
            viewModel.set("grading.shadows.sat", 20.0)
        }
        awaitEngine(20.0, "grading.shadows.sat")
        val finger = wheel().finger()
        repeat(200) { if (shown("grading.shadows.sat") > 0) finger.move(dx = 0f, dy = 1f, steps = 1) }
        finger.lift()
        awaitEngine(0.0, "grading.shadows.sat")
        assertEquals(90.0, engineHas("grading.shadows.hue"), 0.0)
    }

    @Test
    fun theColorToolsAreInTurkishToo() {
        open("tr", slider = "Pozlama")
        Screen.await("Eğri").click()
        for (name in listOf("Açık tonlar", "Açıklar", "Koyular", "Gölgeler")) Screen.await(name)
        Screen.await("Renk").click()
        Screen.await("Karıştırıcı").click()
        for (name in listOf("Kırmızı", "Turuncu", "Sarı", "Yeşil", "Su yeşili", "Mavi", "Mor", "Macenta")) Screen.await(name)
        scrollTo("Parlaklık, Kırmızı")
        Screen.await("Derecelendirme").click()
        Screen.await("Orta tonlar").click()
        val wheel = Screen.await("Renk tekerleği, Orta tonlar")
        assertTrue(wheel.texts.toString(), "Ton 0, doygunluk 0" in wheel.texts)
        wheel.act("Sıfırla")
        Screen.await("Orta tonlar sıfırlandı")
        scrollTo("Karışım, Bütün bölgeler")
        scrollTo("Denge, Bütün bölgeler")
    }

    /** The highest contrast there is with [behind] in a part of the screen. */
    private fun contrast(part: Rect, behind: Int): Double {
        val picture = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        var best = 1.0
        for (x in part.left until part.right) for (y in part.top until part.bottom) {
            best = maxOf(best, ColorUtils.calculateContrast(picture.getPixel(x, y) or (0xFF shl 24), behind))
        }
        return best
    }

    private fun dp(value: Int) = (value * density).toInt()

    @Test
    fun theOpenRegionIsMarkedByMoreThanAFaintColor() {
        sections = listOf(Section.Grading)
        open(slider = "Midtones")
        val open = Screen.await("Shadows").control().bounds
        val other = Screen.await("Midtones").control().bounds
        // left of the word, where the edge is
        val edge = contrast(Rect(other.left, other.centerY() - 5, other.left + dp(4), other.centerY() + 5), PANEL)
        assertTrue("the edge of a region has $edge", edge >= 3)
        Screen.await("Midtones").click()
        SystemClock.sleep(500)
        assertTrue("the open one has a check mark too", Screen.await("Shadows").control().bounds.width() < open.width())
    }

    @Test
    fun aColoredTrackIsSeenFromEndToEnd() {
        panel = PanelSize.Large // all of the wheel, on a low screen too
        sections = listOf(Section.Mixer)
        open(slider = "Blue")
        Screen.await("Blue").click()
        val slider = scrollTo("Luminance, Blue").bounds
        val start = contrast(Rect(slider.left + dp(14), slider.bottom - dp(20), slider.left + dp(24), slider.bottom - dp(4)), PANEL)
        assertTrue("the dark end has $start", start >= 3)

        instrumentation.runOnMainSync { sections = listOf(Section.Grading) }
        val wheel = wheel().bounds
        // blue, the darkest of the hues, is at 240 degrees
        val (x, y) = wheel.centerX() - wheel.width() / 4 to wheel.centerY() + (wheel.width() / 2 * 0.866).toInt()
        val rim = contrast(Rect(x - dp(2), y - dp(2), x + dp(2), y + dp(2)), PANEL)
        assertTrue("the rim has $rim", rim >= 3)
    }

    @Test
    fun theKeyboardIsSeenOnBandsAndRegions() {
        sections = listOf(Section.Mixer)
        open(slider = "Green")
        for (name in listOf("Green", "Effects", "Midtones")) {
            if (name == "Midtones") {
                instrumentation.runOnMainSync { sections = listOf(Section.Grading) }
                Screen.await("Midtones")
            }
            val before = Screen.await(name).control().bounds.let { contrastWithAccent(it) }
            Screen.awaitThat("the keyboard on $name") {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
                SystemClock.sleep(200)
                true.takeIf { Screen.find(name)?.control()?.focused == true }
            }
            SystemClock.sleep(300)
            val after = Screen.await(name).control().bounds.let { contrastWithAccent(it) }
            assertTrue("$name: $before accent pixels, with the keyboard $after", after > before + 100)
        }
    }

    /** How many pixels have the accent color, which the focus ring has. */
    private fun contrastWithAccent(part: Rect): Int {
        val picture = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        return (part.left until part.right).sumOf { x -> (part.top until part.bottom).count { y -> picture.getPixel(x, y) == ACCENT } }
    }

    /** Half of a split screen: there is always room beside the wheel for a finger that scrolls. */
    @Test
    fun theWheelLeavesRoomToScroll() {
        sections = listOf(Section.Grading)
        open(slider = "Midtones")
        scenario!!.onActivity {
            it.setContent {
                ColorCanyyTheme { Box(Modifier.size(320.dp, 300.dp)) { EditorScreen(viewModel, exports, presets, sections, onSections = { sections = it }, onBack = {}) } }
            }
        }
        SystemClock.sleep(500)
        val before = steps()
        val panel = Screen.await("Shadows").control().bounds.left - dp(16)
        val wheel = wheel().bounds
        Screen.Finger(panel + dp(14).toFloat(), wheel.exactCenterY()).apply {
            move(dx = 0f, dy = -dp(110).toFloat())
            lift()
        }
        Screen.awaitThat("the panel to scroll") {
            Screen.lookAgain()
            true.takeIf { Screen.find("Color wheel, Shadows")?.bounds?.top.let { it == null || it < wheel.top } }
        }
        assertEquals("only scrolled", before, steps())
    }

    @Test
    fun thePanelIsAsHighAsTheSettingSays() {
        open()
        // it begins right above the first slider, and ends where the tabs are
        val tops = PanelSize.entries.map { size ->
            panel = size
            SystemClock.sleep(500)
            Screen.lookAgain()
            Screen.await("Exposure").bounds.top
        }
        assertTrue("$tops", tops[0] > tops[1] && tops[1] > tops[2])
        val tabs = Screen.await("Effects").bounds.top
        panel = PanelSize.Compact
        SystemClock.sleep(500)
        Screen.lookAgain()
        assertTrue("two sliders at least", Screen.await("Brightness").bounds.bottom < tabs)
    }

    @Test
    fun theLargestPanelIsNotLargerThanThePhoto() {
        panel = PanelSize.Large
        open()
        val photo = Screen.awaitThat("the photo") { Screen.nodes().firstOrNull { node -> node.texts.any { it.endsWith(".png") || it.endsWith(".jpg") } } }.bounds
        val panel = Screen.await("Effects").control().bounds.top - photo.bottom
        assertTrue("panel $panel, photo ${photo.height()}", panel <= photo.height() + 1)
    }

    @Test
    fun thePanelStaysWhereItIsWhenThePhoneTurns() {
        sections = listOf(Section.Grading)
        open(slider = "Midtones")
        scrollTo("Balance, All regions")
        scenario!!.recreate()
        show()
        Screen.await("Grading")
        SystemClock.sleep(1000)
        assertTrue("the slider that was in use is still there", Screen.find("Balance, All regions") != null)
    }
}

private const val PANEL = 0xFF23272C.toInt()
private const val ACCENT = 0xFFF2B441.toInt()
