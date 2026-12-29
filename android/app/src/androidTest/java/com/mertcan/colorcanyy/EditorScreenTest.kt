package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PixelImage
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.theme.Accent
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import com.mertcan.colorcanyy.ui.theme.colorScheme
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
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

@RunWith(AndroidJUnit4::class)
class EditorScreenTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "editor-screen-test").apply {
        deleteRecursively() // a crashed run leaves it
        mkdirs()
    }
    private var scenario: ActivityScenario<MainActivity>? = null

    /** In the name of every photo saved here, to find it in the gallery again. */
    private val tag = "cctest" + UUID.randomUUID().toString().take(8)
    private val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    private fun deleteSaved() = context.contentResolver.delete(images, "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf("$tag%"))

    @After
    fun close() {
        scenario?.close()
        if (Build.VERSION.SDK_INT >= 29) deleteSaved()
        dir.deleteRecursively()
    }

    private fun open(raw: Boolean = false, opens: Boolean = true, wrap: (EditorInterface) -> EditorInterface = { it }): EditorViewModel {
        val host = EditorHost { wrap(Editor.open(dir.path, (4L shl 30).toULong())) }
        val source = File(dir, if (raw) "$tag.dng" else "$tag.png")
        if (raw) {
            source.writeBytes(dng(64, 48))
        } else {
            source.outputStream().use { Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val id = runBlocking { host.call { it.importPhoto(source.path) } }.photo.id
        val edits = EditQueue(CoroutineScope(SupervisorJob()))
        val exporter = Exporter(CoroutineScope(SupervisorJob()), host, edits, Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) }
        val viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits, emptyStamps())
        val exports = ExportViewModel(id, exporter)
        val presets = presetsOf(id, host, edits)
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            it.setContent { ColorCanyyTheme { EditorScreen(viewModel, exports, presets, sections = listOf(Section.Light), onSections = {}, onBack = {}) } }
        }
        if (opens) Screen.await(source.name)
        return viewModel
    }

    /** Holds the previews back from the [first] one on, until it is counted down. */
    private fun held(first: Int, until: CountDownLatch, renders: AtomicInteger = AtomicInteger()): (EditorInterface) -> EditorInterface = {
        object : EditorInterface by it {
            override fun renderPreview(request: PreviewRequest): PixelImage {
                if (renders.incrementAndGet() >= first) until.await()
                return it.renderPreview(request)
            }
        }
    }

    /** A line in the accent color, as long as nothing else on this screen is in it. */
    private fun hasLine(): Boolean {
        val screen = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        val accents = listOf(true, false).map { colorScheme(it, Accent.Amber).primary.toArgb() }
        val row = IntArray(screen.width)
        return (0 until screen.height).any { y ->
            screen.getPixels(row, 0, screen.width, 0, y, screen.width, 1)
            row.count { it in accents } > screen.width / 8
        }
    }

    private fun saveToGallery() {
        Screen.await("Export").click()
        Screen.awaitThat("the save button") { Screen.find("Save to gallery")?.control()?.takeIf { it.enabled } }.click()
        Screen.await("Saved to gallery")
    }

    /** The message about the last one is no reason to wait. */
    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun theNextExportCanStartWhileTheMessageIsUp() {
        open()
        saveToGallery()
        Screen.await("Export").click()
        Screen.await("Save to gallery")
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun theMessageGoesByItself() {
        open()
        saveToGallery()
        Screen.awaitGone("Saved to gallery", timeout = 20_000)
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun showingAPhotoThatWasDeletedSaysThatItFailed() {
        open()
        saveToGallery()
        assertEquals(1, deleteSaved())
        Screen.await("Show").click()
        Screen.await("Something went wrong. Please try again.")
    }

    @Test
    fun aRawFileThatTakesLongSaysSo() {
        val ready = CountDownLatch(1)
        try {
            open(raw = true, opens = false, wrap = held(1, ready))
            Screen.await("Opening photo…")
            // after a second
            assertTrue("announced", Screen.await("Opening RAW file…").live)
        } finally {
            ready.countDown()
        }
        Screen.awaitGone("Opening RAW file…")
        assertNull(Screen.find("Opening photo…"))
    }

    @Test
    fun anotherFileOnlyShowsThatItOpens() {
        val ready = CountDownLatch(1)
        try {
            open(opens = false, wrap = held(1, ready))
            Screen.await("Opening photo…")
            Thread.sleep(1500) // time for a wrong text to appear
            assertNull(Screen.find("Opening RAW file…"))
        } finally {
            ready.countDown()
        }
    }

    @Test
    fun aPreviewThatTakesLongHasALine() {
        val second = CountDownLatch(1)
        try {
            val viewModel = open(wrap = held(2, second))
            Screen.awaitGone("Opening photo…")
            assertFalse("while nothing is made", hasLine())
            viewModel.fit(300, 200)
            Screen.awaitThat("the line") { true.takeIf { hasLine() } }
        } finally {
            second.countDown()
        }
        Screen.awaitThat("the photo without it") { true.takeIf { !hasLine() } }
    }

    /** What turning the phone does: the photo is on the screen already and only gets sharper. */
    @Test
    fun aPhotoThatIsOpenIsNotOpenedAgainForAnotherSize() {
        val renders = AtomicInteger()
        val second = CountDownLatch(1)
        val viewModel = open(wrap = held(2, second, renders))
        Screen.awaitGone("Opening photo…")
        viewModel.fit(300, 200)
        Screen.awaitThat("the second preview") { if (renders.get() > 1) true else null }
        try {
            repeat(10) { // time for a wrong indicator to appear
                Thread.sleep(150)
                assertNull(Screen.find("Opening photo…"))
            }
        } finally {
            second.countDown()
        }
    }
}
