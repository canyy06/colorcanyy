package com.mertcan.colorcanyy

import android.app.LocaleManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.LocaleList
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The menu of the editor, as a screen reader finds it. */
@RunWith(AndroidJUnit4::class)
class EditorMenuTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "menu-test").apply {
        deleteRecursively()
        mkdirs()
    }
    private val engine = Editor.open(dir.path, (4L shl 30).toULong())

    @Volatile
    private var before: (String) -> Unit = {}

    @Volatile
    private var after: (String) -> Unit = {}
    private val host = EditorHost {
        object : EditorInterface by engine {
            override fun execute(photoId: ULong?, command: String, paramsJson: String): String {
                before(command)
                return engine.execute(photoId, command, paramsJson).also { after(command) }
            }
        }
    }
    private val edits = EditQueue(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    private val copied = MutableStateFlow(false)
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var viewModel: EditorViewModel

    @After
    fun close() {
        scenario?.close()
        engine.close()
        dir.deleteRecursively()
    }

    private fun photo(color: Int): ULong {
        val file = File(dir, "photo.png")
        val bitmap = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return engine.importPhoto(file.path).photo.id
    }

    private fun open(id: ULong) {
        viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits, copied)
        val exports = ExportViewModel(id, Exporter(CoroutineScope(Dispatchers.Default), host, edits, Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) })
        if (scenario == null) scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { it.setContent { ColorCanyyTheme { EditorScreen(viewModel, exports, emptyList(), onSections = {}, onBack = {}) } } }
        Screen.awaitThat("the photo") { true.takeIf { viewModel.state.value.controls.isNotEmpty() } }
    }

    private fun set(control: String, value: Double) = instrumentation.runOnMainSync { viewModel.set(control, value) }

    private fun awaitEngine(id: ULong, control: String, value: Double) = Screen.awaitThat("$control at $value") {
        true.takeIf { engine.sliders(id).getValue(control).value == value }
    }

    private fun menu(item: String, more: String = "More options"): Screen.Node {
        Screen.awaitThat("the menu button") { Screen.find(more)?.takeIf { it.control().enabled } }.click()
        return Screen.await(item)
    }

    @Test
    fun chosenSettingsGoFromOnePhotoToAnother() {
        val (first, second) = photo(Color.GRAY) to photo(Color.DKGRAY)
        open(first)
        assertFalse("nothing to paste yet", menu("Paste settings").control().enabled)
        Screen.await("Copy settings").click()
        Screen.await("Choose what to copy")
        Screen.back()
        Screen.awaitGone("Choose what to copy")

        set("light.exposure", 1.0)
        set("color.vibrance", 40.0)
        menu("Copy settings").click()
        Screen.await("Vignette")
        Screen.await("Copy")
        // the tab of that name is behind the sheet
        Screen.nodes().first { "Color" in it.texts && it.control().checkable }.click()
        Screen.await("Copy").click()
        Screen.await("Settings copied")

        open(second)
        set("light.contrast", 30.0)
        set("color.vibrance", -20.0)
        menu("Paste settings").click()
        Screen.await("Settings pasted")
        awaitEngine(second, "light.exposure", 1.0)
        awaitEngine(second, "light.contrast", 0.0)
        assertEquals("not chosen", -20.0, engine.sliders(second).getValue("color.vibrance").value, 0.0)
        Screen.awaitThat("the pasted value on the slider") { true.takeIf { viewModel.state.value.controls.getValue("light.exposure").value == 1.0 } }
    }

    @Test
    fun aStepOfTheHistoryComesBack() {
        val id = photo(Color.GRAY)
        open(id)
        menu("History").click()
        Screen.await("No edits yet.")
        Screen.back()
        Screen.awaitGone("No edits yet.")

        set("light.exposure", 1.0)
        set("grain.amount", 25.0)
        instrumentation.runOnMainSync {
            viewModel.drag(mapOf("grading.shadows.hue" to 200.0, "grading.shadows.sat" to 50.0))
            viewModel.endDrag()
            viewModel.reset("grain.amount")
        }
        menu("History").click()
        // it opens with a movement
        Screen.await("Amount reset")
        Screen.awaitStill()
        // four steps and what the photo was before them, the latest first
        val names = listOf("Amount reset", "Shadows", "Amount", "Exposure", "Original")
        val tops = names.map { name -> Screen.awaitThat(name) { Screen.nodes().firstOrNull { name in it.texts && it.control().checkable } }.bounds.top }
        assertEquals(tops.sorted(), tops)
        assertEquals(2, Screen.nodes().count { "Effects · Grain" in it.texts })
        Screen.await("Color · Grading")
        assertTrue(Screen.await("Amount reset").control().checked)

        Screen.await("Exposure").let { Screen.nodes().first { "Exposure" in it.texts && it.control().checkable } }.click()
        awaitEngine(id, "grain.amount", 0.0)
        awaitEngine(id, "grading.shadows.sat", 0.0)
        assertEquals(1.0, engine.sliders(id).getValue("light.exposure").value, 0.0)
        Screen.awaitThat("the wheel's value") { true.takeIf { viewModel.state.value.controls.getValue("grading.shadows.sat").value == 0.0 } }
        assertEquals("the later steps are still there", 5, engine.history(id).labels.size)
        assertEquals(1, engine.history(id).current)
    }

    @Test
    fun allEditsAreResetAfterAQuestionAndComeBack() {
        val id = photo(Color.GRAY)
        open(id)
        assertFalse("nothing to reset", menu("Reset all").control().enabled)
        Screen.back()
        Screen.awaitGone("Reset all")
        set("light.exposure", 1.0)
        Screen.awaitThat("the edit") { true.takeIf { viewModel.state.value.photo?.edited == true } }
        menu("Reset all").click()
        Screen.await("You can go back to them in History.")
        Screen.await("Cancel").click()
        Screen.awaitGone("Cancel")
        assertEquals(1.0, engine.sliders(id).getValue("light.exposure").value, 0.0)

        menu("Reset all").click()
        Screen.await("Reset").click()
        Screen.await("All edits reset")
        awaitEngine(id, "light.exposure", 0.0)
        Screen.awaitThat("the slider at zero") { true.takeIf { viewModel.state.value.controls.getValue("light.exposure").value == 0.0 } }
        menu("History").click()
        Screen.awaitThat("the step before") { Screen.nodes().firstOrNull { "Exposure" in it.texts && it.control().checkable } }.click()
        awaitEngine(id, "light.exposure", 1.0)
    }

    @Test
    fun aFavoriteIsKept() {
        val id = photo(Color.GRAY)
        open(id)
        menu("Add to favorites").click()
        Screen.await("Added to favorites")
        assertTrue(engine.photo(id).favorite)
        menu("Remove from favorites").click()
        Screen.await("Removed from favorites")
        assertFalse(engine.photo(id).favorite)
        assertEquals("not a step", 0, engine.history(id).labels.size)
    }

    /** The engine has it and saves it later: the menu offers the way back. */
    @Test
    fun aFavoriteThatIsNotSavedYetIsOne() {
        val id = photo(Color.GRAY)
        open(id)
        after = { if (it == "photo.flag") throw EditorException.NotSaved("disk") }
        menu("Add to favorites").click()
        Screen.await("Your last change couldn't be saved.")
        assertTrue(engine.photo(id).favorite)
        menu("Remove from favorites")
    }

    /** Brightness is a slider of Light, and kept in the curve. */
    @Test
    fun theCopySheetSaysWhatBrightnessComesWith() {
        open(photo(Color.GRAY))
        menu("Copy settings").click()
        Screen.await("Curve and Brightness")
    }

    @Test
    fun aHistoryThatCannotBeReadIsTold() {
        open(photo(Color.GRAY))
        before = { if (it == "history.list") throw EditorException.Internal("no") }
        menu("History").click()
        Screen.await("Something went wrong. Please try again.")
        Screen.awaitGone("History")
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun theMenuIsInTurkishToo() {
        val languages = context.getSystemService(LocaleManager::class.java)
        languages.applicationLocales = LocaleList.forLanguageTags("tr")
        try {
            open(photo(Color.GRAY))
            set("detail.nrColor", 40.0)
            menu("Geçmiş", more = "Diğer seçenekler")
            for (item in listOf("Ayarları kopyala", "Ayarları yapıştır", "Tümünü sıfırla", "Favorilere ekle")) Screen.await(item)
            Screen.await("Geçmiş").click()
            Screen.await("Miktar, Renk gürültüsü")
            Screen.await("Detay · Gürültü")
            Screen.await("Orijinal")
        } finally {
            languages.applicationLocales = LocaleList.getEmptyLocaleList()
        }
    }
}
