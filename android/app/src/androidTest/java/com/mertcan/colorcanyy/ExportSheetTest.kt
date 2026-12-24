package com.mertcan.colorcanyy

import android.app.LocaleManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.LocaleList
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.ExportState
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportStage
import com.mertcan.colorcanyy.engine.ExportedFile
import com.mertcan.colorcanyy.ui.export.ExportChoice
import com.mertcan.colorcanyy.ui.export.ExportHost
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.export.SizeOption
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.settings.Settings
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The sheet as a screen reader sees it. Choosing the app's language needs Android 13. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class ExportSheetTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "sheet-test").apply { mkdirs() }
    private val languages = context.getSystemService(LocaleManager::class.java)
    private var open by mutableStateOf(true)
    private var scenario: ActivityScenario<MainActivity>? = null

    /** The engine lets one editor into a library at a time. */
    private var opened: Editor? = null

    @After
    fun close() {
        scenario?.close()
        languages.applicationLocales = LocaleList.getEmptyLocaleList()
        opened?.close()
        dir.deleteRecursively()
    }

    /** Opens the sheet for a photo of 1200 x 600 pixels on a phone with [ram] bytes of memory. */
    private fun show(language: String = "en", ram: Long = 4L shl 30, settings: Settings = Settings(), wrap: (EditorInterface) -> EditorInterface = { it }): ExportViewModel {
        languages.applicationLocales = LocaleList.forLanguageTags(language)
        opened?.close()
        val host = EditorHost { wrap(Editor.open(dir.path, ram.toULong()).also { opened = it }) }
        val source = File(dir, "sheet.jpg")
        source.outputStream().use { Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val photo = runBlocking { host.call { it.importPhoto(source.path) } }.photo
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val exporter = Exporter(scope, host, EditQueue(scope), Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) }
        val viewModel = ExportViewModel(photo.id, exporter)
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            it.setContent {
                CompositionLocalProvider(LocalSettings provides settings) {
                    ColorCanyyTheme { ExportHost(photo, viewModel, open, SnackbarHostState(), onClose = { open = false }) }
                }
            }
        }
        return viewModel
    }

    private fun failing(error: EditorException) = { editor: EditorInterface ->
        object : EditorInterface by editor {
            override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile = throw error
        }
    }

    private fun pressWhenReady(button: String) {
        Screen.awaitThat("$button to be ready") { Screen.find(button)?.control()?.takeIf { it.enabled } }.click()
    }

    @Test
    fun sizesThatDoNotFitAreClosedAndSayWhy() {
        show(ram = 60L shl 20)
        Screen.await("Too large for this phone's memory")
        assertFalse(Screen.await("Full size").control().enabled)
        assertTrue(Screen.await("Custom").control().checked)
    }

    @Test
    fun theSheetStartsFromTheSettings() {
        show(settings = Settings(export = ExportChoice(ExportFormat.PNG, SizeOption.Small, removeLocation = false, removeCamera = true)))
        assertTrue(Screen.await("PNG").control().checked)
        assertTrue(Screen.await("Small").control().checked)
        assertFalse(Screen.await("Remove location").control().checked)
        assertTrue(Screen.await("Remove camera info").control().checked)
    }

    /** 1200 pixels: the size from the settings would only be full size under another name. */
    @Test
    fun aSizeLargerThanThePhotoIsFullSize() {
        show(settings = Settings(export = ExportChoice(size = SizeOption.Large)))
        assertTrue(Screen.await("Full size").control().checked)
    }

    /** The engine answers 0 when not even the smallest picture fits. */
    @Test
    fun whenNothingFitsTheSheetSaysSo() {
        show {
            object : EditorInterface by it {
                override fun maxExportLongEdge(photoId: ULong): UInt? = 0u
            }
        }
        Screen.await("This phone doesn't have enough memory to export this photo.")
        assertFalse(Screen.await("Save to gallery").control().enabled)
        assertFalse(Screen.await("Share").control().enabled)
    }

    /** The part of the quality slider right of the thumb, against the sheet it lies on: 3:1 for controls. */
    @Test
    fun theEmptyPartOfTheSliderCanBeSeen() {
        show()
        Screen.await("Quality")
        Screen.awaitThat("the slider") { Screen.nodes().firstOrNull { it.progress != null } }.setProgress(1f)
        val slider = Screen.awaitThat("the slider at its start") { Screen.nodes().firstOrNull { it.progress == 1f } }
        val (track, sheet) = Screen.awaitThat("the sheet to come to rest") {
            val before = Screen.nodes().first { it.progress != null }.bounds
            Thread.sleep(300)
            val bounds = Screen.nodes().first { it.progress != null }.bounds
            val picture = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
            if (before == bounds) picture.getPixel(bounds.centerX(), bounds.centerY()) to picture.getPixel(bounds.centerX(), bounds.top + 1) else null
        }
        assertEquals(1f, slider.progress)
        val contrast = ColorUtils.calculateContrast(track, sheet)
        assertTrue("contrast is $contrast", contrast >= 3)
    }

    @Test
    fun failuresAreToldInBothLanguages() {
        show("en", wrap = failing(EditorException.StorageFull("full")))
        pressWhenReady("Share")
        Screen.await("Not enough storage to save the photo.")
        scenario?.close()

        open = true
        show("tr", wrap = failing(EditorException.OutOfMemory("memory")))
        pressWhenReady("Paylaş")
        Screen.await("Bu boyutta dışa aktarmak için bellek yetmedi. Daha küçük bir boyut seç.")
        assertTrue("the sheet can be used again", Screen.await("Galeriye kaydet").control().enabled)
    }

    /** The engine calls a photo that is too large to add the same, but this one is open. */
    @Test
    fun aPhotoTooLargeForTheFileTypeGetsAnotherOneSuggested() {
        for ((language, share, message) in listOf(
            Triple("en", "Share", "The photo is too large for this file type. Choose a smaller size or JPEG."),
            Triple("tr", "Paylaş", "Fotoğraf bu dosya türü için çok büyük. Daha küçük bir boyut ya da JPEG seç."),
        )) {
            scenario?.close()
            open = true
            show(language, wrap = failing(EditorException.TooLarge("a WebP has at most 16383 pixels a side")))
            Screen.await("WebP").click()
            pressWhenReady(share)
            Screen.await(message)
            assertTrue("another file type can be chosen", Screen.await("JPEG").control().enabled)
        }
    }

    /** Cancel closes the sheet at once; opened again, it waits for the engine and then becomes usable by itself. */
    @Test
    fun aCancelledExportHoldsTheButtonsUntilItEnds() {
        val rendering = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val viewModel = show {
            object : EditorInterface by it {
                override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile {
                    listener.onStage(ExportStage.RENDERING)
                    rendering.countDown()
                    finish.await()
                    return it.exportPhoto(photoId, settings, outputDir, listener)
                }
            }
        }
        pressWhenReady("Save to gallery")
        rendering.await()
        Screen.await("Rendering")
        assertNull(Screen.find("Save to gallery"))
        Screen.await("Cancel").click()
        Screen.awaitGone("Rendering")
        assertEquals(ExportState.Cancelling, viewModel.exports.value)

        scenario?.onActivity { open = true }
        Screen.await("Finishing the cancelled export…")
        assertFalse(Screen.await("Save to gallery").control().enabled)
        finish.countDown()
        Screen.awaitGone("Finishing the cancelled export…")
        Screen.awaitThat("the buttons") { Screen.find("Save to gallery")?.control()?.takeIf { it.enabled } }
    }
}
