package com.mertcan.colorcanyy

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.mertcan.colorcanyy.data.BuiltInGroups
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.FAVORITES_GROUP
import com.mertcan.colorcanyy.data.IMPORTED_GROUP
import com.mertcan.colorcanyy.data.PRESET_AMOUNT
import com.mertcan.colorcanyy.data.USER_GROUP
import com.mertcan.colorcanyy.data.createPreset
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.inGroups
import com.mertcan.colorcanyy.data.masks
import com.mertcan.colorcanyy.data.readPresetLabel
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.data.setPresetFavorite
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PresetAmount
import com.mertcan.colorcanyy.engine.PresetInfo
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.CopyGroup
import com.mertcan.colorcanyy.ui.editor.PresetGroups
import com.mertcan.colorcanyy.ui.editor.PresetNames
import com.mertcan.colorcanyy.ui.editor.Section
import java.io.File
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
private const val PARTY = "cc.digital.party-flash"
private const val COLD = "cc.digital.cold-sensor"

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
        Screen.awaitThat("the preset $name") { Screen.nodes().firstOrNull { node -> node.texts.any { it == name || it == "$name, Favorite" } && node.control().bounds.run { height() > width() } }?.control() }

    /** One of the groups, which can be out of sight: the tools below have some of the same words. */
    private fun chip(name: String) = Screen.awaitThat("the group $name") {
        Screen.nodes().firstOrNull { name in it.texts && it.control().checkable }?.control() ?: null.also { Screen.scrollOn() }
    }

    private fun apply(name: String, id: String) {
        // again when it was the one of a group that is just closing
        Screen.awaitThat("a tap on $name") { true.takeIf { tile(name).click() } }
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

    /** Into the first field, which is for the name, or the second one. */
    private fun type(text: String, field: Int = 0) = assertTrue(Screen.awaitThat("a field to type in") { Screen.nodes().filter { it.editable }.getOrNull(field) }.type(text))
    private fun own() = engine.presets().filter { !it.builtIn }
    private fun awaitOwn(what: String, condition: (List<PresetInfo>) -> Boolean) =
        Screen.awaitThat("$what, there are ${own()}") { own().takeIf { condition(it) && presets.state.value.all == engine.presets() } }

    /** The screen behind a menu has some of its words too, and Android 9 can go on looking there while the menu opens. */
    private fun awaitMenu(plus: String = "Add presets") = Screen.awaitGone(plus)

    private fun addPresets(how: String) {
        awaitButton("Add presets").click()
        awaitMenu()
        awaitButton(how).click()
    }

    private fun save(name: String, group: String? = null) {
        addPresets("Create preset")
        type(name)
        if (group != null) type(group, field = 1)
        awaitButton("Save").click()
        Screen.awaitGone("New preset")
    }

    /** The settings of the photo, on another one or here again: with everything but where things are. */
    @Test
    fun whatThePhotoHasCanBeKeptAsAPreset() {
        open(Section.Presets) { engine.setControl(id, "light.exposure", 1.5) }
        Screen.click("My presets")
        Screen.await("Save your current settings as a preset to reuse them.")
        save("  My look ")
        val made = awaitOwn("one preset") { it.size == 1 }.single()
        assertEquals("My look" to USER_GROUP, made.name to made.group)
        tile("My look")
        Screen.await("Preset saved")
        assertNull("it was not applied", engine.appliedPreset(id))
        instrumentation.runOnMainSync { viewModel.resetAll() }
        awaitValue("light.exposure", 0.0)
        runBlocking { edits.awaitEarlier() }
        apply("My look", made.id)
        assertEquals(1.5, value("light.exposure"), 0.0)
    }

    /** The keyboard takes most of a turned phone's screen. */
    @Test
    fun theNameIsSeenWhileItIsTypedOnATurnedPhone() {
        open(Section.Presets)
        Screen.turned {
            Screen.awaitThat("the app to have been started again for it") { true.takeIf { Screen.find("Settings") != null } }
            show()
            addPresets("Create preset")
            Screen.await("New preset")
            Screen.assertSeenWhileTyped()
            type("My look")
            // below the rest then, instead of taking the room from it
            while (Screen.find("Save") == null) {
                assertTrue("there is no Save", Screen.scroll(forward = true))
                Screen.awaitStill()
            }
            awaitButton("Save").click()
            awaitOwn("one preset") { it.size == 1 }
        }
    }

    /** A group can be one of the app's, by the word for it here, or a new one: that opens then. */
    @Test
    fun aPresetGoesIntoTheGroupThatIsNamed() {
        open(Section.Presets)
        save("In food", group = "food")
        awaitOwn("one preset") { it.map { preset -> preset.group } == listOf("Food") }
        tile("In food")
        tile("Fresh & Bright")
        save("Elsewhere", group = "Holiday")
        tile("Elsewhere")
        Screen.awaitThat("its chip") { Screen.lookAgain().let { Screen.find("Holiday")?.control()?.takeIf { it.checked } } }
        // that word means the ones with a heart
        save("Loved", group = "Favorites")
        val loved = awaitOwn("three presets") { it.size == 3 }.single { it.name == "Loved" }
        assertEquals(USER_GROUP to true, loved.group to loved.favorite)
        // without a name there is nothing to save
        addPresets("Create preset")
        awaitButton("Save", enabled = false)
        type("x".repeat(101))
        awaitButton("Save", enabled = false)
        type("x".repeat(100))
        awaitButton("Save")
    }

    @Test
    fun anOwnPresetIsRenamedAndDeleted() {
        var own = ""
        open(Section.Presets) {
            engine.setControl(id, "light.exposure", 1.5)
            own = engine.createPreset(id, "First", USER_GROUP, listOf("light"))
            engine.setControl(id, "light.exposure", 0.0)
        }
        val before = steps()
        Screen.click("My presets")
        apply("First", own)
        awaitButton("Rename preset").click()
        type("Second")
        awaitButton("OK").click()
        tile("Second")
        assertEquals(PresetAmount(own, 100u), engine.appliedPreset(id))
        awaitMarked("Second")

        // the menu of a long press has the same; the photo stays as it is
        assertTrue(tile("Second").act("Preset options"))
        awaitMenu()
        awaitButton("Delete preset").click()
        Screen.await("Delete “Second”?")
        awaitButton("Delete").click()
        awaitOwn("no preset") { it.isEmpty() }
        Screen.await("Save your current settings as a preset to reuse them.")
        awaitApplied(null)
        Screen.awaitGone("Amount")
        assertEquals(before + 1, steps())
        assertEquals(1.5, value("light.exposure"), 0.0)
    }

    /** In Turkish capitals too, whose dotted and dotless i are two letters. */
    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun aGroupIsFoundByItsTurkishName() {
        Language.set("tr")
        open(Section.Presets)
        for ((typed, group) in listOf("FİLM" to "Film", "içe aktarılanlar" to IMPORTED_GROUP, "KENDİ PRESETLERİM" to USER_GROUP)) {
            awaitButton("Preset ekle").click()
            awaitMenu("Preset ekle")
            awaitButton("Preset oluştur").click()
            type("Ad $typed")
            type(typed, field = 1)
            awaitButton("Kaydet").click()
            Screen.awaitGone("Yeni preset")
            assertEquals(group, awaitOwn(typed) { all -> all.any { it.name == "Ad $typed" } }.single { it.name == "Ad $typed" }.group)
        }
    }

    /** What is on its way is not on the photo yet: the preset that shows can be gone when it is. */
    @Test
    fun aTapAfterAnUndoAppliesThePresetAgain() {
        open(Section.Presets) { engine.setControl(id, "light.exposure", 1.0) }
        apply("Soft B&W", SOFT)
        val goesOn = CountDownLatch(1)
        edits.add { goesOn.await() }
        try {
            awaitButton("Undo").click()
            tile("Soft B&W").click()
        } finally {
            goesOn.countDown()
        }
        awaitApplied(PresetAmount(SOFT, 100u))
    }

    /** It would be put on top of the edit, where an amount means something else. */
    @Test
    fun theAmountIsNotMovedWhileAnotherEditIsOnItsWay() {
        open(Section.Presets)
        apply("Soft B&W", SOFT)
        val goesOn = CountDownLatch(1)
        edits.add { goesOn.await() }
        try {
            instrumentation.runOnMainSync {
                viewModel.set("light.exposure", 1.0)
                assertFalse(viewModel.drag(PRESET_AMOUNT, 150.0))
            }
        } finally {
            goesOn.countDown()
        }
        awaitApplied(null)
        assertEquals(1.0, value("light.exposure"), 0.0)
    }

    /** While the photo before its edits is made for the Crop tool, the engine has no crop. */
    @Test
    fun theAmountIsNotShownWithoutTheCrop() {
        open(Section.Crop) {
            engine.setCrop(id, Crop(CropRect(0.0, 0.0, 0.5, 1.0)), CropEdit.Frame)
            engine.applyPreset(id, SOFT, 100u)
        }
        Screen.awaitThat("the frame") { viewModel.state.value.crop?.image }
        val (begun, goesOn) = CountDownLatch(1) to CountDownLatch(1)
        val shown = CopyOnWriteArrayList<PresetAmount>()
        beforePreview = {
            if (it.before) {
                begun.countDown()
                goesOn.await()
            }
            it.preset?.let(shown::add)
        }
        try {
            instrumentation.runOnMainSync { viewModel.compare(true) }
            begun.await()
            instrumentation.runOnMainSync {
                viewModel.openCrop(false)
                assertTrue(viewModel.drag(PRESET_AMOUNT, 150.0))
            }
            SystemClock.sleep(500)
            assertEquals(emptyList<PresetAmount>(), shown)
        } finally {
            goesOn.countDown()
        }
        Screen.awaitThat("the amount") { shown.firstOrNull() }
        instrumentation.runOnMainSync { viewModel.endDrag() }
        awaitApplied(PresetAmount(SOFT, 150u))
    }

    /** The dialog for the number goes with the slider it was about, and does not come back with another preset. */
    @Test
    fun aNumberIsNotAskedForAgainWhenThePresetIsRefused() {
        open(Section.Presets)
        val goesOn = CountDownLatch(1)
        beforePreset = {
            goesOn.await()
            throw EditorException.Corrupt("damaged")
        }
        tile("Soft B&W").click()
        assertTrue(amount().control().act("Type a value"))
        Screen.await("OK")
        goesOn.countDown()
        Screen.awaitGone("OK")
        beforePreset = {}
        awaitApplied(null)
        apply("High Contrast B&W", STRONG)
        SystemClock.sleep(1000) // a dialog takes a moment to be the window that is read
        assertNull(Screen.find("OK"))
    }

    /** A finger on the strip keeps it from going to a new preset, which then must not be scrolled to later. */
    @Test
    fun aNewPresetIsScrolledToOnlyOnce() {
        open(Section.Presets) { repeat(30) { engine.createPreset(id, "Look $it", USER_GROUP, listOf("light")) } }
        Screen.click("My presets")
        val strip = tile("Look 1").bounds
        val finger = Screen.Finger(strip.exactCenterX(), strip.exactCenterY())
        finger.move(-60 * density, 0f)
        instrumentation.runOnMainSync { presets.create("Last one", USER_GROUP, setOf(CopyGroup.Light)) }
        awaitOwn("the new one") { all -> all.any { it.name == "Last one" } }
        Screen.awaitThat("an end of it") { true.takeIf { presets.state.value.run { added == null && all.orEmpty().any { it.name == "Last one" } } } }
        finger.lift()
    }

    /** TalkBack begins with the name, and tells the heart after it. */
    @Test
    fun aTileBeginsWithItsName() {
        open(Section.Presets) { engine.setPresetFavorite(SOFT, true) }
        chip("Black and white").click()
        Screen.await("Soft B&W, Favorite")
        assertNull(Screen.find("Favorite"))
    }

    /** With text twice as large. */
    @SdkSuppress(minSdkVersion = 28)
    @Test
    fun aNameKeepsItsWordsWhole() {
        val font = 2f
        open(Section.Presets, textSize = font)
        chip("Landscape").click()
        val words = engine.presets().filter { it.builtIn }.flatMap { it.name.split(' ') }
        val paint = Paint().apply {
            textSize = 11 * font * density
            typeface = Typeface.create(Typeface.DEFAULT, 500, false)
            letterSpacing = 0.5f / 11
        }
        val widest = words.maxOf(paint::measureText)
        val tile = Screen.awaitThat("a tile") { Screen.nodes().firstOrNull { n -> n.control().run { checkable && bounds.height() > 90 * density } } }.control().bounds
        assertTrue("$widest in $tile", tile.width() >= widest)
    }

    /** The app's own presets have no other choice. */
    @Test
    fun aFavoriteHasAHeartAndAGroupOfItsOwn() {
        open(Section.Presets)
        assertTrue(tile("Soft B&W").act("Preset options"))
        awaitMenu()
        Screen.await("Add to favorites")
        assertNull(Screen.find("Rename preset"))
        Screen.click("Add to favorites")
        Screen.awaitThat("the heart") { Screen.lookAgain().let { Screen.find("Soft B&W, Favorite") } }
        Screen.await("Sepia Tone")
        assertTrue("the group that was open stays", chip("Black and white").checked)
        Screen.click("Favorites")
        apply("Soft B&W", SOFT)
        // and by the button below the amount, which is not there beside presets that it is not about
        chip("My presets").click()
        Screen.await("Save your current settings as a preset to reuse them.")
        Screen.lookAgain()
        assertNull(Screen.find("Remove from favorites"))
        chip("Favorites").click()
        awaitButton("Remove from favorites").click()
        Screen.await("Long-press a preset to add it to favorites.")
        assertTrue(engine.presets().none { it.favorite })
    }

    /** The engine has it, and tries to save it again with the next command. */
    @Test
    fun whatCannotBeSavedIsTold() {
        open(Section.Presets)
        afterCommand = { if (it == "preset.create") throw EditorException.NotSaved("full") }
        save("My look")
        Screen.await("Your last change couldn't be saved.")
        assertNull(Screen.find("Preset saved"))
        Screen.click("My presets")
        tile("My look")
    }

    /** As Android's list of files gives them back. */
    private fun pick(vararg files: Pair<String, String>) {
        val uris = files.map { (name, content) -> Uri.fromFile(File(dir, name).apply { writeText(content) }) }
        val picked = Intent().apply {
            if (uris.isNotEmpty()) clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        }
        val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addDataType("*/*") }
        val monitor = instrumentation.addMonitor(filter, Instrumentation.ActivityResult(Activity.RESULT_OK, picked), true)
        try {
            addPresets("Import presets")
            Screen.awaitThat("the list of files") { monitor.hits.takeIf { it > 0 } }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    /** Leaving the photo does not stop it: some of the files would be missing, and nobody would know. */
    @Test
    fun anImportGoesOnWhenThePhotoIsLeft() {
        val goesOn = CountDownLatch(1)
        open(Section.Presets)
        beforeFile = { if (it.lastPathSegment == "cool.lcpreset") goesOn.await() }
        pick("warm.lcpreset" to presetFile("Warm"), "cool.lcpreset" to presetFile("Cool", """{"light":{"exposure":-0.5}}"""))
        try {
            Screen.awaitThat("the first one") { true.takeIf { own().size == 1 } }
            // it says what it does, also to who cannot see it
            assertTrue(Screen.await("Importing presets").live)
            instrumentation.runOnMainSync { ViewModelStore().apply { put("presets", presets) }.clear() }
        } finally {
            goesOn.countDown()
        }
        Screen.awaitThat("both, there are ${own()}") { true.takeIf { own().map { it.name } == listOf("Warm", "Cool") } }
        // and what came of it is told at the next photo
        instrumentation.runOnMainSync { presets = presetsOf(id, host, edits, importer) }
        show()
        Screen.await("2 presets imported.")
        assertNull(importer.current.value)
    }

    /** Each outcome has its own words. The group of the first new preset opens. */
    @Test
    fun presetsCanBeImportedFromFiles() {
        open(Section.Presets)
        pick("warm.lcpreset" to presetFile("Warm"), "cool.lcpreset" to presetFile("Cool", """{"light":{"exposure":-0.5}}"""))
        tile("Cool")
        Screen.await("2 presets imported.")
        assertTrue(chip("Imported").checked)

        pick("warm.lcpreset" to presetFile("Warm"))
        Screen.await("This preset is already in your list.")

        pick("damaged.lcpreset" to "[{")
        Screen.await("This preset file is damaged or can't be read.")
        awaitButton("Close").click()
        pick("photo.jpg" to "")
        Screen.await("This file can't be used as a preset. Choose a preset file that ends in .lcpreset or .xmp.")
        awaitButton("Close").click()
        pick("film.xmp" to " ".repeat(5 shl 20))
        Screen.await("This file is too large for a preset.")
        awaitButton("Close").click()

        pick("stock.lcpreset" to presetFile("Stock", OTHER_PROFILE, group = "Film"), "warm.lcpreset" to presetFile("Warm"), "damaged.lcpreset" to "[{")
        Screen.await("1 preset imported, 1 was already in your list, 1 file couldn't be imported. 1 of them needs something ColorCanyy doesn't have. The rest of it works.")
        awaitButton("Details").click()
        Screen.await("Stock")
        Screen.await("Needs something ColorCanyy doesn't have. The rest of it works.")
        Screen.await("damaged.lcpreset")
        awaitButton("Close").click()
        Screen.awaitGone("About the import")
        tile("Stock")
        // the message was shown once
        assertNull(presets.state.value.notice)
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

    /** The light of its flash is a mask, which comes and goes with the preset and is one like any other. */
    @Test
    fun aPresetCanBringAMask() {
        var toolOpen = false // the app reads them only for their tool
        fun awaitMasks(vararg names: String) = Screen.awaitThat("the masks ${names.toList()}, there are ${engine.masks(id).all}, shown ${viewModel.state.value.masks.all}") {
            true.takeIf { engine.masks(id).all.map { it.name } == names.toList() && (!toolOpen || viewModel.state.value.masks.all.map { it.name } == names.toList()) }
        }
        open(Section.Presets)
        chip("Digital").click()
        apply("Party Flash", PARTY)
        awaitMasks("Flash")
        assertEquals(1, steps())
        // in place of it, mask and all
        apply("Cold Sensor", COLD)
        awaitMasks()
        assertEquals(1, steps())
        awaitButton("Undo").click()
        awaitApplied(null)
        awaitMasks()

        apply("Party Flash", PARTY)
        awaitMasks("Flash")
        Screen.click("Masks")
        toolOpen = true
        awaitMasks("Flash")
        Screen.click("Flash, Radial gradient")
        Screen.awaitThat("it is selected") { true.takeIf { viewModel.state.value.masks.mask?.name == "Flash" } }
        change { viewModel.deleteMask() }
        awaitMasks()
        // the photo no longer looks as the preset makes it
        awaitApplied(null)
        awaitButton("Undo").click()
        awaitMasks("Flash")
        awaitApplied(PresetAmount(PARTY, 100u))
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
        chip("Renk").click()
        tile("Sıcak Işıltı")
        chip("Dijital").click()
        tile("Parti Flaşı").click()
        awaitApplied(PresetAmount(PARTY, 100u))
        Screen.click("Maske")
        Screen.await("Flaş, Radyal gradyan")
    }

    @Test
    fun aHurriedSecondTapSavesOrDeletesAPresetOnlyOnce() {
        open(Section.Presets)
        set("light.exposure", 1.0)
        addPresets("Create preset")
        type("My look")
        Screen.awaitStill()
        Screen.tapTwice(awaitButton("Save"))
        Screen.awaitGone("New preset")
        Screen.await("Preset saved")
        Screen.awaitGone("Preset saved")
        assertEquals(listOf("My look"), own().map { it.name })

        assertTrue(tile("My look").act("Preset options"))
        awaitMenu()
        awaitButton("Delete preset").click()
        Screen.await("Delete “My look”?")
        Screen.awaitStill()
        Screen.tapTwice(awaitButton("Delete"))
        Screen.await("Preset deleted")
        Screen.awaitStill()
        assertNotNull("nothing went wrong", Screen.find("Preset deleted"))
    }
}
