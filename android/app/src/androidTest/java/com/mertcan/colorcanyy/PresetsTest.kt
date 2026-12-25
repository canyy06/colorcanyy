package com.mertcan.colorcanyy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.mertcan.colorcanyy.data.BuiltInGroups
import com.mertcan.colorcanyy.data.FAVORITES_GROUP
import com.mertcan.colorcanyy.data.PRESET_AMOUNT
import com.mertcan.colorcanyy.data.USER_GROUP
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.inGroups
import com.mertcan.colorcanyy.data.readPresetLabel
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PresetAmount
import com.mertcan.colorcanyy.engine.PresetInfo
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.PresetGroups
import com.mertcan.colorcanyy.ui.editor.PresetNames
import com.mertcan.colorcanyy.ui.editor.Section
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val SOFT = "lc.bw-soft"
private const val STRONG = "lc.bw-high-contrast"

/** The presets under a photo in the real engine. The first group that opens is the one in black and white. */
@RunWith(AndroidJUnit4::class)
class PresetsTest : EditorOnScreen() {
    @After
    fun language() = Language.set(null)

    private val shown get() = viewModel.state.value.preset

    /** On the photo, and shown so, with no edit on its way. */
    private fun awaitApplied(preset: PresetAmount?) {
        Screen.awaitThat("$preset on the photo, it has ${engine.appliedPreset(id)}, shown is $shown") { true.takeIf { engine.appliedPreset(id) == preset && shown == preset } }
        runBlocking { edits.awaitEarlier() }
        assertEquals(preset, shown)
        assertFalse(viewModel.state.value.applying)
    }

    private fun awaitMarked(name: String, marked: Boolean = true) = Screen.awaitThat("$name, marked: $marked") {
        Screen.lookAgain()
        true.takeIf { tile(name).checked == marked }
    }

    /** Taller than wide, which no chip with the same word is. */
    private fun tile(name: String) =
        Screen.awaitThat("the preset $name") { Screen.nodes().firstOrNull { node -> name in node.texts && node.control().bounds.run { height() > width() } }?.control() }

    private fun apply(name: String, id: String) {
        tile(name).click()
        awaitApplied(PresetAmount(id, 100u))
    }

    private fun amount() = Screen.await("Amount")

    @Test
    fun aTapPutsAPresetOnThePhotoAndUndoTakesItOff() {
        open(Section.Presets)
        assertNull(Screen.find("Amount"))
        apply("Soft B&W", SOFT)
        assertEquals(1, steps())
        awaitMarked("Soft B&W")
        assertEquals("100", amount().state)
        // the first two groups are in sight, also while there is nothing in them
        Screen.await("Favorites")

        // another one takes its place, in the same step
        apply("High Contrast B&W", STRONG)
        awaitMarked("Soft B&W", marked = false)
        assertEquals(1, steps())
        awaitButton("Undo").click()
        awaitApplied(null)
        Screen.awaitGone("Amount")
    }

    /** The photo is shown with every amount on the way, and gets only the last. */
    @Test
    fun theAmountGoesToThePhotoWhenItIsLetGo() {
        val previews = CopyOnWriteArrayList<PreviewRequest>()
        open(Section.Presets)
        apply("Soft B&W", SOFT)
        beforePreview = { previews += it }
        val bounds = amount().bounds
        val finger = Screen.Finger(bounds.exactCenterX(), bounds.exactCenterY())
        finger.move(dx = bounds.width() / 4f)
        val moved = Screen.awaitThat("a higher amount") { shown?.amount?.takeIf { it > 110u } }
        Screen.awaitThat("a preview with it, there are $previews") { true.takeIf { previews.any { it.preset?.amount == moved && it.draft } } }
        assertEquals(listOf(PresetAmount(SOFT, 100u)), applied)
        finger.move(dx = bounds.width() / 8f)
        finger.lift()
        val last = Screen.awaitThat("the last amount") { shown?.takeIf { it.amount > moved && engine.appliedPreset(id) == it } }
        assertEquals(listOf(PresetAmount(SOFT, 100u), last), applied)
        assertEquals(1, steps())
        Screen.awaitThat("the photo itself") { true.takeIf { previews.last().run { preset == null && !draft } } }

        // again to 100 in the same step, and undo goes to before the preset
        instrumentation.runOnMainSync { assertTrue(viewModel.reset(PRESET_AMOUNT)) }
        awaitApplied(PresetAmount(SOFT, 100u))
        assertEquals(1, steps())
        awaitButton("Undo").click()
        awaitApplied(null)
    }

    /** What the finger holds is a step first; the rest of its way is not for the photo as it is then. */
    @Test
    fun undoWhileTheAmountIsHeld() {
        open(Section.Presets)
        apply("Soft B&W", SOFT)
        val bounds = amount().bounds
        val finger = Screen.Finger(bounds.exactCenterX(), bounds.exactCenterY())
        finger.move(dx = bounds.width() / 4f)
        Screen.awaitThat("a higher amount") { shown?.amount?.takeIf { it > 110u } }
        instrumentation.runOnMainSync { viewModel.undo() }
        awaitApplied(null)
        finger.letGo()
        awaitApplied(null)
        assertEquals(2, applied.size)
    }

    @Test
    fun anEditAfterItTakesTheMarkAway() {
        open(Section.Presets)
        apply("Soft B&W", SOFT)
        change { sections = listOf(Section.Light) }
        set("light.exposure", 1.0)
        awaitApplied(null)
        change { sections = listOf(Section.Presets) }
        awaitMarked("Soft B&W", marked = false)
        assertNull(Screen.find("Amount"))
        // the next one goes on top of the edit
        apply("High Contrast B&W", STRONG)
        assertEquals(1.0, value("light.exposure"), 0.0)
    }

    private fun change(change: () -> Unit) = instrumentation.runOnMainSync(change)

    /** One preset can take seconds: the others come, and the photo can be edited. */
    @Test
    fun aSlowPictureHoldsNothingUp() {
        val goOn = CountDownLatch(1)
        beforePicture = { if (it == SOFT) goOn.await() }
        try {
            open(Section.Presets)
            tile("Soft B&W")
            Screen.awaitThat("the picture beside it") { presets.pictures.cached(id, STRONG) }
            assertNull(presets.pictures.cached(id, SOFT))
            apply("Soft B&W", SOFT)
        } finally {
            goOn.countDown()
        }
        Screen.awaitThat("the slow one") { presets.pictures.cached(id, SOFT) }
    }

    /** The settings under the preset are others now: there is a new picture, and until then the one from before. */
    @Test
    fun afterAnEditThePicturesAreMadeAgain() {
        open(Section.Presets)
        val old = Screen.awaitThat("a picture") { presets.pictures.cached(id, SOFT) }
        val goOn = CountDownLatch(1)
        beforePicture = { goOn.await() }
        try {
            instrumentation.runOnMainSync { viewModel.set("light.exposure", 3.0) }
            awaitValue("light.exposure", 3.0)
            assertTrue(old === presets.pictures.cached(id, SOFT))
        } finally {
            goOn.countDown()
        }
        Screen.awaitThat("a new picture") { presets.pictures.cached(id, SOFT)?.takeIf { it !== old && it.getPixel(5, 5) != old.getPixel(5, 5) } }
    }

    @Test
    fun aDamagedPresetIsTold() {
        open(Section.Presets)
        beforePreset = { throw EditorException.Corrupt("numbers") }
        tile("Soft B&W").click()
        Screen.await("This preset is damaged and can't be used.")
        awaitApplied(null)
        assertEquals(0, steps())
        assertNull(viewModel.state.value.error)
    }

    /** What has the preset when the photo is opened is shown so, in the group it is in. */
    @Test
    fun thePresetOfAPhotoIsFoundWhenItIsOpened() {
        open(Section.Presets) { engine.applyPreset(id, "lc.cinematic", 140u) }
        awaitMarked("Cinematic")
        assertEquals("140", amount().state)
        assertTrue(Screen.await("Style").control().checked)
    }

    @Test
    fun theHistoryNamesThePreset() {
        open(Section.Presets)
        apply("Soft B&W", SOFT)
        assertEquals("Soft B&W" to 100, readPresetLabel(engine.history(id).labels.last()))
        assertEquals("50% grey: 3" to 7, readPresetLabel("Preset: 50% grey: 3 7%"))
        assertNull(readPresetLabel("light.exposure"))
        awaitButton("More options").click()
        Screen.click("History")
        Screen.await("Soft B&W, 100%")
    }

    /** The app's words are found by the engine's names. */
    @Test
    fun everyPresetOfTheAppHasANameHere() {
        open(Section.Presets)
        val all = engine.presets()
        assertEquals(emptyList<String>(), all.filter { it.builtIn && it.name !in PresetNames }.map { it.name })
        assertEquals(BuiltInGroups, all.filter { it.builtIn }.map { it.group }.distinct().sorted())
        assertTrue(PresetGroups.keys.containsAll(BuiltInGroups))
    }

    @Test
    fun theGroupsOfTheUserAreNeverMissing() {
        fun preset(id: String, group: String, favorite: Boolean = false) = PresetInfo(id, id, group, favorite, builtIn = false)
        val groups = listOf(preset("a", "Film", favorite = true), preset("b", "Holiday"), preset("c", "Film")).inGroups()
        assertEquals(listOf(FAVORITES_GROUP, USER_GROUP, "Film", "Holiday"), groups.keys.toList())
        assertEquals(listOf("a"), groups.getValue(FAVORITES_GROUP).map { it.id })
        assertEquals(listOf("a", "c"), groups.getValue("Film").map { it.id })
        assertNotNull(groups[USER_GROUP])
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun thePresetsAreInTurkishToo() {
        Language.set("tr")
        open(Section.Presets)
        Screen.await("Siyah-beyaz")
        tile("Yumuşak Siyah-Beyaz").click()
        awaitApplied(PresetAmount(SOFT, 100u))
        Screen.await("Miktar")
        Screen.await("Preset uygulandı")
        Screen.click("Renk")
        tile("Sıcak Işıltı")
    }
}
