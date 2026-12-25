package com.mertcan.colorcanyy

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ImportResult
import com.mertcan.colorcanyy.ui.library.LibraryScreen
import com.mertcan.colorcanyy.ui.library.LibraryViewModel
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The library as a screen reader finds it. */
@RunWith(AndroidJUnit4::class)
class LibraryScreenTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "library-screen-test").apply {
        deleteRecursively() // a crashed run leaves it
        mkdirs()
    }
    private var viewModel by mutableStateOf<LibraryViewModel?>(null)
    private lateinit var host: EditorHost
    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun picture(name: String, side: Int) = File(dir, name).apply {
        outputStream().use { Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun newViewModel() = LibraryViewModel(host, PhotoImporter(context.contentResolver, File(dir, "cache"), host), EditQueue(CoroutineScope(SupervisorJob())))

    private fun show(wrap: (EditorInterface) -> EditorInterface = { it }) {
        host = EditorHost { wrap(Editor.open(dir.path, (4L shl 30).toULong())) }
        runBlocking { host.call { it.importPhoto(picture("one.png", 20).path) } }
        viewModel = newViewModel()
        launch()
        Screen.await("one.png")
    }

    private fun launch() {
        val thumbnails = Thumbnails(host, EditQueue(CoroutineScope(SupervisorJob())))
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            it.setContent { ColorCanyyTheme { viewModel?.let { shown -> LibraryScreen(shown, thumbnails, {}, {}) } } }
        }
    }

    @After
    fun close() {
        scenario.close()
        dir.deleteRecursively()
    }

    /** Android keeps what the screen saved and drops the view model when it ends the app in the background. */
    @Test
    fun aQuestionLeftOpenDoesNotReturnWithTheNextSelection() {
        show()
        Screen.await("Select").click()
        Screen.await("Select photos")
        Screen.await("one.png").click()
        Screen.await("1 selected")
        Screen.await("Remove").click()
        Screen.await("Remove 1 photo from ColorCanyy?")
        scenario.onActivity { viewModel = newViewModel() }
        Screen.awaitGone("Remove 1 photo from ColorCanyy?")
        Screen.await("Select").click()
        Screen.await("Select photos")
        Thread.sleep(500) // time for a wrong question to appear
        assertNull(Screen.nodes().flatMap { it.texts }.firstOrNull { it.startsWith("Remove ") })
    }

    @Test
    fun aSelectedPhotoOffersToLeaveTheSelection() {
        show()
        assertEquals("Open", Screen.await("one.png").control().clickLabel)
        Screen.await("Select").click()
        Screen.await("Select photos")
        assertEquals("Select", Screen.await("one.png").control().clickLabel)
        Screen.await("one.png").click()
        Screen.await("1 selected")
        assertEquals("Remove from selection", Screen.await("one.png").control().clickLabel)
    }

    /** Trying again must show, or a second failure looks as if the button did nothing. */
    @Test
    fun aLibraryThatStaysClosedSaysSoEachTime() {
        val busy = "Your library is busy. Try again in a moment."
        val second = CountDownLatch(1)
        var tries = 0
        host = EditorHost {
            if (++tries > 1) second.await()
            throw EditorException.LibraryInUse("busy")
        }
        viewModel = newViewModel()
        launch()
        assertEquals("announced", true, Screen.await(busy).live)
        Screen.await("Try again").click()
        Screen.awaitGone(busy)
        second.countDown()
        Screen.await(busy)
    }

    /** Or TalkBack reads out every photo of a long import. */
    @Test
    fun theProgressIsAnnouncedOnce() {
        val finish = CountDownLatch(1)
        show {
            object : EditorInterface by it {
                override fun importPhoto(path: String): ImportResult {
                    if (!path.endsWith("one.png")) finish.await()
                    return it.importPhoto(path)
                }
            }
        }
        scenario.onActivity { viewModel?.import(listOf(android.net.Uri.fromFile(picture("two.png", 30)))) }
        val bar = Screen.awaitThat("the progress bar") { Screen.nodes().firstOrNull { it.progress != null } }
        val adding = Screen.await("Adding photos")
        finish.countDown()
        assertFalse("the changing value is announced", bar.live)
        assertEquals("the start is not announced", true, adding.live)
    }
}
