package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.BRIGHTNESS
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.isBlackAndWhite
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.data.uncropped
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PixelImage
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.EditorState
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.library.LibraryViewModel
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val CONTROLS = "controls()"
private const val EXPOSURE = "light.exposure"
private const val CONTRAST = "light.contrast"
private const val HUE = "grading.shadows.hue"
private const val SATURATION = "grading.shadows.sat"

/** What sliders do to a photo, with the real engine behind them. */
@RunWith(AndroidJUnit4::class)
class EditingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dir = File(instrumentation.targetContext.filesDir, "editing-test")
    private lateinit var engine: Editor

    /** The commands and previews in the order they reached the engine. */
    private val calls = CopyOnWriteArrayList<String>()
    private val requests = CopyOnWriteArrayList<PreviewRequest>()

    /** Runs before the engine gets a command, or is asked for the [CONTROLS], to make it fail. */
    @Volatile
    private var before: (command: String) -> Unit = {}

    @Volatile
    private var beforePreview: (PreviewRequest) -> Unit = {}

    @Volatile
    private var beforePhoto: () -> Unit = {}

    private val host = EditorHost {
        object : EditorInterface by engine {
            override fun execute(photoId: ULong?, command: String, paramsJson: String): String {
                before(command)
                calls += command
                return engine.execute(photoId, command, paramsJson)
            }

            override fun controls(photoId: ULong) = before(CONTROLS).let { engine.controls(photoId) }

            override fun photo(photoId: ULong) = beforePhoto().let { engine.photo(photoId) }

            override fun renderPreview(request: PreviewRequest): PixelImage {
                beforePreview(request)
                requests += request
                return engine.renderPreview(request)
            }
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val edits = EditQueue(scope)

    @Before
    fun openLibrary() {
        dir.deleteRecursively()
        dir.mkdirs()
        engine = Editor.open(dir.path, (4L shl 30).toULong())
    }

    @After
    fun closeLibrary() {
        engine.close()
        dir.deleteRecursively()
    }

    private fun photo(color: Int = Color.GRAY): ULong {
        val file = File(dir, "photo.png")
        val bitmap = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return engine.importPhoto(file.path).photo.id
    }

    private fun <T> onUi(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun EditorViewModel.awaitState(what: String, condition: (EditorState) -> Boolean): EditorState =
        try {
            Screen.awaitThat(what) { state.value.takeIf(condition) }
        } catch (e: IllegalStateException) {
            throw IllegalStateException("$what: ${state.value.copy(controls = emptyMap())}, ${state.value.controls.size} controls", e)
        }

    private fun EditorState.shown(control: String) = controls.getValue(control).value

    private fun engineHas(id: ULong, control: String = EXPOSURE) = engine.sliders(id).getValue(control).value

    /** The first edit also puts what the photo was before it on the list. */
    private fun steps(id: ULong) = (JSONObject(engine.execute(id, "history.list", "{}")).getJSONArray("history").length() - 1).coerceAtLeast(0)

    private fun open(id: ULong): EditorViewModel {
        val viewModel = onUi { EditorViewModel(id, host, Thumbnails(host, edits), edits, emptyStamps()).also { it.fit(60, 40) } }
        viewModel.awaitState("the photo") { it.opened && it.controls.isNotEmpty() }
        return viewModel
    }

    /** Closes the photo the way the navigation does. */
    private fun leave(viewModel: EditorViewModel) = onUi { ViewModelStore().apply { put("editor", viewModel) }.clear() }

    /** The last edit has gone through and its sharp preview is there. */
    private fun awaitSettled(previews: Int) {
        Screen.awaitThat("a sharp preview") { true.takeIf { requests.drop(previews).any { !it.draft } } }
    }

    @Test
    fun aFastDragIsOneStepAndKeepsItsLastValue() {
        val id = photo()
        val viewModel = open(id)
        val (stepsBefore, previewsBefore, first) = Triple(steps(id), requests.size, viewModel.state.value)
        calls.clear()
        repeat(100) { onUi { viewModel.drag(EXPOSURE, (it + 1) / 100.0) } }
        onUi { viewModel.endDrag(EXPOSURE) }
        awaitSettled(previewsBefore)
        val last = viewModel.awaitState("the new revision") { it.photo?.revision != first.photo?.revision }

        assertEquals(1.0, engineHas(id), 1e-9)
        assertEquals(1.0, last.shown(EXPOSURE), 1e-9)
        assertEquals(stepsBefore + 1, steps(id))
        assertEquals(1, calls.count { it == "develop.beginInteraction" })
        assertEquals(1, calls.count { it == "develop.endInteraction" })
        assertEquals("develop.beginInteraction", calls.first())
        val previews = requests.drop(previewsBefore)
        assertEquals(PreviewRequest(id, 60u, 40u, false), previews.last())
        assertTrue(previews.filter { it.draft }.all { it.maxWidth == 30u && it.maxHeight == 20u })
        viewModel.awaitState("a brighter photo") { Color.red(it.image!!.getPixel(30, 20)) > Color.red(first.image!!.getPixel(30, 20)) }
    }

    /** While one preview is made, the values in between are not drawn. */
    @Test
    fun previewsThatAreOvertakenAreSkipped() {
        val id = photo()
        val viewModel = open(id)
        val previewsBefore = requests.size
        val slow = CountDownLatch(1)
        beforePreview = { slow.await() }
        for (value in 1..50) {
            onUi { viewModel.drag(EXPOSURE, value / 50.0) }
            Screen.awaitThat("the engine to have $value") { true.takeIf { engineHas(id) == value / 50.0 } }
        }
        beforePreview = {}
        slow.countDown()
        onUi { viewModel.endDrag() }
        awaitSettled(previewsBefore)
        assertTrue("${requests.size - previewsBefore} previews", requests.size - previewsBefore <= 4)
    }

    @Test
    fun aDragBackToWhereItStartedLeavesNoStep() {
        val id = photo()
        val viewModel = open(id)
        val (stepsBefore, previewsBefore) = steps(id) to requests.size
        for (value in listOf(0.5, 1.0, 0.0)) onUi { viewModel.drag(EXPOSURE, value) }
        onUi { viewModel.endDrag() }
        awaitSettled(previewsBefore)
        assertEquals(stepsBefore, steps(id))
    }

    @Test
    fun aSecondFingerDoesNotCutTheDragInTwo() {
        val id = photo()
        val viewModel = open(id)
        val (stepsBefore, previewsBefore) = steps(id) to requests.size
        onUi {
            viewModel.drag(EXPOSURE, 0.5)
            viewModel.drag(CONTRAST, 40.0)
            viewModel.endDrag(CONTRAST)
            viewModel.drag(EXPOSURE, 0.7)
            viewModel.endDrag(EXPOSURE)
        }
        awaitSettled(previewsBefore)
        assertEquals(0.7, engineHas(id), 1e-9)
        assertEquals(0.0, engineHas(id, CONTRAST), 0.0)
        assertEquals(0.0, viewModel.state.value.shown(CONTRAST), 0.0)
        assertEquals(stepsBefore + 1, steps(id))
    }

    @Test
    fun aTypedValueAndAResetAreOneStepEach() {
        val id = photo()
        val viewModel = open(id)
        val stepsBefore = steps(id)
        onUi { viewModel.set(EXPOSURE, -1.25) }
        Screen.awaitThat("the typed value") { true.takeIf { engineHas(id) == -1.25 } }
        onUi { viewModel.reset(EXPOSURE) }
        Screen.awaitThat("the default") { true.takeIf { engineHas(id) == 0.0 } }
        // nothing left to reset
        onUi { viewModel.reset(EXPOSURE) }
        Thread.sleep(300)
        assertEquals(stepsBefore + 2, steps(id))
    }

    @Test
    fun aRefusedEditBringsTheSliderBack() {
        val id = photo()
        val viewModel = open(id)
        before = { if (it == "develop.set") throw EditorException.Internal("no") }
        onUi {
            viewModel.drag(EXPOSURE, 2.0)
            viewModel.endDrag()
        }
        val state = viewModel.awaitState("the message and the old value") { it.notice != null && it.shown(EXPOSURE) == 0.0 }
        assertTrue(state.notice is EditorException.Internal)
        onUi { viewModel.noticeShown(state.notice!!) }
        assertNull(viewModel.state.value.notice)

        before = {}
        onUi { viewModel.set(EXPOSURE, 1.0) }
        Screen.awaitThat("the next edit") { true.takeIf { engineHas(id) == 1.0 } }
    }

    /** Until the sliders are at the new settings, a drag would start from the old ones. */
    @Test
    fun theSlidersWaitForAResetOfEverything() {
        val id = photo()
        val viewModel = open(id)
        onUi { viewModel.set(EXPOSURE, 2.0) }
        Screen.awaitThat("the edit") { true.takeIf { engineHas(id) == 2.0 } }
        val go = CountDownLatch(1)
        before = { if (it == "develop.reset") go.await() }
        val moved = onUi {
            viewModel.resetAll()
            viewModel.drag(EXPOSURE, 2.05).also { viewModel.endDrag() }
        }
        go.countDown()
        viewModel.awaitState("the slider at its new value") { it.shown(EXPOSURE) == 0.0 }
        runBlocking { edits.awaitEarlier() }
        assertFalse(moved)
        assertEquals(0.0, engineHas(id), 0.0)
        assertTrue("it moves again", onUi { viewModel.drag(EXPOSURE, 0.5).also { viewModel.endDrag() } })
    }

    /** Or its step would be missing from the list, and going back to another one would hit the wrong one. */
    @Test
    fun theHistoryHasTheEditThatIsStillHeld() {
        val viewModel = open(photo())
        onUi { viewModel.set("light.contrast", 10.0) }
        onUi { viewModel.drag(EXPOSURE, 1.0) }
        val pending = scope.async { withContext(Dispatchers.Main) { viewModel.history() } }
        val history = checkNotNull(runBlocking { pending.await() })
        assertEquals(EXPOSURE, history.labels.last())
        assertEquals(history.labels.lastIndex, history.current)
    }

    /** The library can still be removing photos when the next one is open, and that ends the engine's drag. */
    @Test
    fun anEditSurvivesTheRemovalOfAnotherPhoto() {
        val (id, other) = photo() to photo(Color.BLUE)
        val viewModel = open(id)
        var removed = false
        before = {
            if (it == "develop.set" && !removed) {
                removed = true
                engine.deletePhotos(listOf(other))
            }
        }
        onUi { viewModel.set(EXPOSURE, 1.0) }
        runBlocking { edits.awaitEarlier() }
        assertTrue(removed)
        assertNull(viewModel.state.value.notice)
        assertEquals(1.0, engineHas(id), 0.0)
        assertEquals(1, steps(id))
    }

    /** The engine has such an edit and saves it later, so the slider stays where it is. */
    @Test
    fun anEditThatIsNotSavedYetStays() {
        val id = photo()
        val viewModel = open(id)
        val previewsBefore = requests.size
        before = {}
        val host = EditorHost {
            object : EditorInterface by engine {
                override fun execute(photoId: ULong?, command: String, paramsJson: String): String {
                    val result = engine.execute(photoId, command, paramsJson)
                    if (command == "develop.set") throw EditorException.NotSaved("disk")
                    return result
                }
            }
        }
        val unsaved = onUi { EditorViewModel(id, host, Thumbnails(host, edits), edits, emptyStamps()).also { it.fit(60, 40) } }
        unsaved.awaitState("the photo") { it.controls.isNotEmpty() }
        onUi { unsaved.set(EXPOSURE, 1.5) }
        val state = unsaved.awaitState("the message") { it.notice is EditorException.NotSaved }
        assertEquals(1.5, state.shown(EXPOSURE), 0.0)
        assertEquals(1.5, engineHas(id), 0.0)
        assertEquals(previewsBefore, requests.size)
        assertNotEquals(viewModel, unsaved)
    }

    /** Leaving with a finger on the slider, and the next photo right after it. */
    @Test
    fun eachPhotoKeepsItsOwnEdit() {
        val (first, second) = photo(Color.GRAY) to photo(Color.BLUE)
        val stepsBefore = steps(first) to steps(second)
        val one = open(first)
        val two = open(second)
        onUi { one.drag(EXPOSURE, 1.0) }
        leave(one)
        onUi {
            two.drag(EXPOSURE, -2.0)
            two.drag(EXPOSURE, -1.0)
            two.endDrag()
        }
        Screen.awaitThat("both edits") { true.takeIf { engineHas(second) == -1.0 && steps(second) == stepsBefore.second + 1 } }
        assertEquals(1.0, engineHas(first), 0.0)
        assertEquals(stepsBefore.first + 1, steps(first))
        assertEquals(stepsBefore.second + 1, steps(second))
    }

    /** Android ends the app without a word: what is on the disk then has to have the edit. */
    @Test
    fun anEditSurvivesTheEndOfTheApp() {
        val id = photo()
        val viewModel = open(id)
        val previewsBefore = requests.size
        onUi {
            viewModel.drag(EXPOSURE, 1.5)
            viewModel.endDrag()
        }
        awaitSettled(previewsBefore)
        // the library as it is now, without closing it
        val left = File(dir, "left")
        val saved = Screen.awaitThat("the edit on the disk") {
            left.deleteRecursively()
            File(dir, "library").copyRecursively(File(left, "library"))
            Editor.open(left.path, (4L shl 30).toULong()).use { it.sliders(id).getValue(EXPOSURE).value }.takeIf { it != 0.0 }
        }
        assertEquals(1.5, saved, 0.0)
    }

    /** Choosing the photo saves the one before it: when that fails, the edit itself has not been made. */
    @Test
    fun anEditThatNeverReachedTheEngineIsNotShown() {
        val id = photo()
        val viewModel = open(id)
        before = {
            if (it == "develop.set") {
                before = {}
                throw EditorException.NotSaved("the photo before it")
            }
        }
        onUi { viewModel.set(EXPOSURE, 1.5) }
        viewModel.awaitState("the message") { it.notice is EditorException.NotSaved }
        viewModel.awaitState("what the engine has, ${engineHas(id)}") { it.shown(EXPOSURE) == engineHas(id) }
    }

    /** The engine fails twice in a row: the next edit that goes well still brings the slider back. */
    @Test
    fun aRefusedEditBringsTheSliderBackLater() {
        val id = photo()
        val viewModel = open(id)
        before = {
            if (it == "develop.set") {
                before = {}
                beforePhoto = {
                    beforePhoto = {}
                    throw EditorException.Internal("nor the photo")
                }
                throw EditorException.Internal("not this one")
            }
        }
        onUi { viewModel.set(EXPOSURE, 1.5) }
        viewModel.awaitState("the message") { it.notice is EditorException.Internal }
        runBlocking { edits.awaitEarlier() }
        onUi { viewModel.set("light.contrast", 20.0) }
        runBlocking { edits.awaitEarlier() }
        assertEquals(20.0, viewModel.state.value.shown("light.contrast"), 0.0)
        assertEquals("what the engine has", engineHas(id), viewModel.state.value.shown(EXPOSURE), 0.0)
    }

    /** The sliders come back from a refused edit at the very moment the next one is made: tried at many moments, as one of them is it. */
    @Test
    fun aRefusedEditIsNotForgottenForTheNextOne() {
        val id = photo()
        val viewModel = open(id)
        val reading = AtomicBoolean()
        repeat(300) { round ->
            reading.set(false)
            before = {
                if (it == "develop.set") {
                    before = { next -> if (next == "develop.get") reading.set(true) }
                    throw EditorException.Internal("no")
                }
            }
            onUi { viewModel.set(EXPOSURE, 1.5) }
            onUi {
                val limit = System.nanoTime() + 1_000_000_000
                while (!reading.get() && System.nanoTime() < limit) Thread.yield()
                val moment = System.nanoTime() + round * 5_000L
                while (System.nanoTime() < moment) Thread.yield()
                viewModel.set(CONTRAST, round % 50 + 1.0)
            }
            runBlocking { edits.awaitEarlier() }
            assertEquals("round $round, the engine has", engineHas(id), viewModel.state.value.shown(EXPOSURE), 0.0)
        }
    }

    /** Removing another photo ends the drag in the engine; the rest of it is one more step, not one for each move. */
    @Test
    fun aPhotoRemovedDuringADragDoesNotCutItToPieces() {
        val (other, id) = photo(Color.BLUE) to photo()
        val viewModel = open(id)
        val (stepsBefore, previewsBefore) = steps(id) to requests.size
        fun move(value: Double) {
            onUi { viewModel.drag(EXPOSURE, value) }
            Screen.awaitThat("the engine to have $value") { true.takeIf { engineHas(id) == value } }
        }
        move(0.1)
        engine.deletePhotos(listOf(other))
        for (value in listOf(0.2, 0.3, 0.4, 0.5)) move(value)
        onUi { viewModel.endDrag() }
        awaitSettled(previewsBefore)
        assertEquals(stepsBefore + 2, steps(id))
        assertNull(viewModel.state.value.notice)
    }

    @Test
    fun aPhotoRemovedWhileItIsOpenIsLeft() {
        val id = photo()
        val viewModel = open(id)
        engine.deletePhotos(listOf(id))
        onUi { viewModel.retry() }
        viewModel.awaitState("to be told that it is gone") { it.gone }
    }

    /** Sliders brought back after a refused drag do not take a newer edit with them. */
    @Test
    fun anEditMadeWhileTheSlidersComeBackIsKept() {
        val id = photo()
        val viewModel = open(id)
        val (reading, go) = CountDownLatch(1) to CountDownLatch(1)
        before = {
            if (it == "develop.set") throw EditorException.Internal("no")
            if (it == CONTROLS) {
                reading.countDown()
                go.await()
            }
        }
        onUi {
            viewModel.drag(EXPOSURE, 2.0)
            viewModel.endDrag()
        }
        assertTrue(reading.await(8, TimeUnit.SECONDS))
        before = {}
        onUi { viewModel.set(CONTRAST, 20.0) }
        go.countDown()
        Screen.awaitThat("the engine to have the contrast") { true.takeIf { engineHas(id, CONTRAST) == 20.0 } }
        Thread.sleep(300)
        assertEquals(20.0, viewModel.state.value.shown(CONTRAST), 0.0)
        assertEquals(0.0, viewModel.state.value.shown(EXPOSURE), 0.0)
    }

    @Test
    fun aRefusedSwitchToBlackAndWhiteGoesBack() {
        val id = photo()
        val viewModel = open(id)
        before = { if (it == "develop.treatment") throw EditorException.Internal("no") }
        onUi { viewModel.setBlackAndWhite(true) }
        assertTrue("shown at once", viewModel.state.value.blackAndWhite || viewModel.state.value.notice != null)
        viewModel.awaitState("the switch to go back") { it.notice != null && !it.blackAndWhite }
        before = {}
        onUi { viewModel.setBlackAndWhite(true) }
        viewModel.awaitState("a grey photo") { it.blackAndWhite && it.canUndo }
        // turned on and off faster than the engine does it
        onUi { listOf(false, true, false).forEach(viewModel::setBlackAndWhite) }
        Thread.sleep(500)
        assertTrue(!viewModel.state.value.blackAndWhite)
        assertTrue(!engine.isBlackAndWhite(id))
    }

    @Test
    fun aPhotoOpenedAgainHasTheEditThatWasStillOnItsWay() {
        val id = photo()
        val first = open(id)
        val go = CountDownLatch(1)
        before = { if (it == "develop.set") go.await() }
        onUi { first.set(EXPOSURE, 1.0) }
        leave(first)
        val again = onUi { EditorViewModel(id, host, Thumbnails(host, edits), edits, emptyStamps()).also { it.fit(60, 40) } }
        Thread.sleep(300)
        go.countDown()
        assertEquals(1.0, again.awaitState("the photo") { it.opened }.shown(EXPOSURE), 0.0)
    }

    /** A photo that is back at its old settings has its old revision too, and must not get the picture from in between. */
    @Test
    fun aThumbnailBelongsToTheSettingsItWasMadeWith() = runBlocking {
        val id = photo()
        val thumbnails = Thumbnails(host, edits)
        val old = engine.photo(id)
        val plain = thumbnails.load(old).getPixel(5, 5)
        thumbnails.clear()
        engine.setControl(id, EXPOSURE, 3.0)
        thumbnails.load(old)
        engine.setControl(id, EXPOSURE, 0.0)
        assertEquals(old.revision, engine.photo(id).revision)
        assertEquals(plain, thumbnails.load(engine.photo(id)).getPixel(5, 5))
    }

    /** The Crop tool takes the crop away to show the whole photo: runs [meanwhile] in that moment, and lets it last a little. */
    private fun whileUncropped(id: ULong, crop: Crop, meanwhile: () -> Unit) {
        val away = CountDownLatch(1)
        edits.add {
            engine.uncropped(id, crop) {
                away.countDown()
                Thread.sleep(500)
            }
        }
        away.await()
        meanwhile()
        runBlocking { edits.awaitEarlier() }
    }

    @Test
    fun aThumbnailIsNotMadeWithoutTheCrop() = runBlocking {
        val id = photo()
        val crop = Crop(CropRect(0.0, 0.0, 0.5, 1.0))
        engine.setCrop(id, crop, CropEdit.Frame)
        val cropped = engine.photo(id)
        lateinit var picture: Bitmap
        whileUncropped(id, crop) { picture = runBlocking { Thumbnails(host, edits).load(cropped) } }
        assertTrue("${picture.width} x ${picture.height}", picture.width < picture.height)
    }

    /** Removing a photo ends the engine's drag, which would make a step of the missing crop. */
    @Test
    fun removingAnotherPhotoLeavesTheCropAlone() {
        val (id, other) = photo(Color.GRAY) to photo(Color.BLUE)
        val crop = Crop(CropRect(0.0, 0.0, 0.5, 1.0))
        engine.setCrop(id, crop, CropEdit.Frame)
        val before = engine.history(id)
        val library = onUi { LibraryViewModel(host, PhotoImporter(PickedFiles(instrumentation.targetContext.contentResolver, File(dir, "cache")), host), edits, {}) }
        whileUncropped(id, crop) {
            onUi {
                library.toggle(other)
                library.removeSelected()
            }
        }
        Screen.awaitThat("the other photo gone") { true.takeIf { engine.photos().none { it.id == other } } }
        assertEquals(before, engine.history(id))
    }

    @Test
    fun theLibraryShowsTheEditThatWasStillOnItsWay() {
        val id = photo()
        val viewModel = open(id)
        val old = engine.photo(id).revision
        val go = CountDownLatch(1)
        before = { if (it == "develop.set") go.await() }
        onUi { viewModel.set(EXPOSURE, 1.0) }
        leave(viewModel)
        val library = onUi {
            LibraryViewModel(host, PhotoImporter(PickedFiles(instrumentation.targetContext.contentResolver, File(dir, "cache")), host), edits, {}).also { it.refresh() }
        }
        Thread.sleep(300)
        go.countDown()
        val photos = Screen.awaitThat("the photos") { library.state.value.photos }
        assertNotEquals(old, photos.single().revision)
    }

    /** A color wheel moves two adjustments with one finger. */
    @Test
    fun twoValuesMoveTogetherInOneStep() {
        val id = photo()
        val viewModel = open(id)
        val (before, previews) = steps(id) to requests.size
        repeat(100) { onUi { viewModel.drag(mapOf(HUE to it + 1.0, SATURATION to it / 2.0)) } }
        assertEquals("another slider stands still", false, onUi { viewModel.drag(HUE, 5.0) })
        // letting go of something else does not end it
        onUi { viewModel.endDrag(HUE) }
        onUi { viewModel.drag(mapOf(HUE to 200.0, SATURATION to 60.0)) }
        onUi { viewModel.endDrag(setOf(HUE, SATURATION)) }
        awaitSettled(previews)
        assertEquals(200.0 to 60.0, engineHas(id, HUE) to engineHas(id, SATURATION))
        assertEquals(before + 1, steps(id))

        onUi { viewModel.reset(setOf(HUE, SATURATION)) }
        Screen.awaitThat("the reset") { true.takeIf { engineHas(id, HUE) == 0.0 && engineHas(id, SATURATION) == 0.0 } }
        assertEquals(before + 2, steps(id))
    }

    /** Showing all of a cropped photo takes its crop away for a moment, also when the Crop tool is closed meanwhile. */
    @Test
    fun aPhotoLeavesTheCropToolWithItsCrop() {
        val id = photo()
        engine.setCrop(id, Crop(CropRect(0.0, 0.0, 0.5, 1.0)), CropEdit.Frame)
        val viewModel = open(id)
        onUi { viewModel.openCrop(true) }
        viewModel.awaitState("the frame") { it.crop?.image != null && !it.loading }
        val (reached, goOn) = CountDownLatch(1) to CountDownLatch(1)
        beforePreview = {
            if (it.before) {
                reached.countDown()
                goOn.await()
            }
        }
        onUi { viewModel.compare(true) }
        assertTrue(reached.await(8, TimeUnit.SECONDS))
        onUi { viewModel.openCrop(false) }
        Thread.sleep(500)
        goOn.countDown()
        runBlocking { edits.awaitEarlier() }
        Thread.sleep(500)
        val state = viewModel.awaitState("the photo") { !it.loading && it.crop == null }
        assertEquals("half of it", listOf(30, 30, 40), listOf(state.full!!.width, state.image!!.width, state.image.height))
    }

    private fun curve(id: ULong) = engineHas(id, "curve.lights") to engineHas(id, "curve.darks")

    /** It has no place of its own in the engine: the Curve section's lights and darks are what it moves. */
    @Test
    fun brightnessMovesLightsAndDarksTogetherInOneStep() {
        val id = photo()
        engine.setControl(id, "curve.lights", 30.0)
        engine.setControl(id, "curve.darks", -10.0)
        val viewModel = open(id)
        val (before, previews) = steps(id) to requests.size
        assertEquals("their average", 10.0, viewModel.state.value.shown(BRIGHTNESS), 0.0)

        for (value in 11..100) onUi { viewModel.drag(BRIGHTNESS, value.toDouble()) }
        assertEquals("both reach the end", 100.0 to 100.0, viewModel.state.value.run { shown("curve.lights") to shown("curve.darks") })
        for (value in 99 downTo 40) onUi { viewModel.drag(BRIGHTNESS, value.toDouble()) }
        onUi { viewModel.endDrag(BRIGHTNESS) }
        awaitSettled(previews)
        assertEquals("they are as far apart as before", 60.0 to 20.0, curve(id))
        assertEquals(40.0, viewModel.state.value.shown(BRIGHTNESS), 0.0)
        assertEquals(before + 1, steps(id))

        // back to zero is no brightness, not a loss of what the curve was given
        onUi { viewModel.reset(BRIGHTNESS) }
        Screen.awaitThat("the reset") { true.takeIf { curve(id) == 20.0 to -20.0 } }
        assertEquals(before + 2, steps(id))
    }

    @Test
    fun theCurveSlidersMoveTheBrightness() {
        val id = photo()
        val viewModel = open(id)
        onUi { viewModel.drag("curve.lights", 50.0) }
        assertEquals(25.0, viewModel.state.value.shown(BRIGHTNESS), 0.0)
        onUi { viewModel.endDrag("curve.lights") }
        // no even number of steps lies between them: every value can be typed all the same
        onUi { viewModel.set("curve.darks", 1.0) }
        for (value in listOf(-100, -99, -3, 0, 1, 26, 99, 100)) {
            onUi { viewModel.set(BRIGHTNESS, value.toDouble()) }
            assertEquals(value.toDouble(), viewModel.state.value.shown(BRIGHTNESS), 0.0)
        }
        Screen.awaitThat("the engine") { true.takeIf { curve(id) == 100.0 to 100.0 } }
        assertEquals(100.0, engineHas(id, BRIGHTNESS), 0.0)
    }

    @Test
    fun brightnessMakesTheMiddleTonesBrighterAndKeepsBlackAndWhite() {
        fun level(color: Int, brightness: Double): Int {
            val id = photo(color)
            val viewModel = open(id)
            onUi { viewModel.set(BRIGHTNESS, brightness) }
            runBlocking { edits.awaitEarlier() }
            val image = engine.renderPreview(PreviewRequest(id, 60u, 40u, false))
            return image.rgba[(20 * image.width.toInt() + 30) * 4].toInt() and 0xFF
        }
        val middle = level(Color.GRAY, 0.0)
        assertTrue(level(Color.GRAY, 60.0) > middle + 10)
        assertTrue(level(Color.GRAY, -60.0) < middle - 10)
        for (color in listOf(Color.BLACK, Color.WHITE)) assertEquals(level(color, 0.0).toDouble(), level(color, 60.0).toDouble(), 3.0)
    }
}
