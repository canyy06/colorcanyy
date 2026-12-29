package com.mertcan.colorcanyy

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.copySettings
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.data.setFavorite
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ImportResult
import com.mertcan.colorcanyy.ui.library.LibraryScreen
import com.mertcan.colorcanyy.ui.library.LibraryViewModel
import com.mertcan.colorcanyy.ui.text
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private val copied = MutableStateFlow(false)
    private val ids = mutableMapOf<String, ULong>()

    private fun newViewModel() =
        LibraryViewModel(host, PhotoImporter(PickedFiles(context.contentResolver, File(dir, "cache")), host), EditQueue(CoroutineScope(SupervisorJob())), {}, copied)

    /** With the photos one.png, two.png, …; [prepare] changes them before the library is read. */
    private fun show(wrap: (EditorInterface) -> EditorInterface = { it }, photos: List<String> = listOf("one.png"), language: String = "en", prepare: (EditorInterface) -> Unit = {}) {
        host = EditorHost { wrap(Editor.open(dir.path, (4L shl 30).toULong())) }
        photos.forEachIndexed { index, name -> ids[name] = engine { it.importPhoto(picture(name, 20 + index).path) }.photo.id }
        engine(prepare)
        viewModel = newViewModel()
        launch(language)
    }

    private fun <T> engine(call: (EditorInterface) -> T): T = runBlocking { host.call(call) }

    private fun launch(language: String = "en") {
        val thumbnails = Thumbnails(host, EditQueue(CoroutineScope(SupervisorJob())))
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            it.setContent {
                InLanguage(language) { ColorCanyyTheme { viewModel?.let { shown -> LibraryScreen(shown, thumbnails, {}, {}) } } }
            }
        }
    }

    /** The app's own setting for this needs Android 13. */
    @Composable
    private fun InLanguage(language: String, content: @Composable () -> Unit) {
        val configuration = Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(language)) }
        val resources = LocalContext.current.createConfigurationContext(configuration).resources
        CompositionLocalProvider(LocalConfiguration provides configuration, LocalResources provides resources, content = content)
    }

    private fun select(vararg names: String) {
        Screen.await("Select").click()
        Screen.await("Select photos")
        names.forEachIndexed { index, name ->
            Screen.await(name).click()
            Screen.await("${index + 1} selected")
        }
    }

    private fun button(name: String) = Screen.awaitThat("the button $name") { Screen.find(name)?.control()?.takeIf { it.enabled } }

    private fun photo(name: String) = engine { it.photo(ids.getValue(name)) }
    private fun exposure(name: String) = engine { it.sliders(ids.getValue(name)).getValue("light.exposure").value }
    private fun steps(name: String) = engine { (it.history(ids.getValue(name)).labels.size - 1).coerceAtLeast(0) }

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
        // Android's copy of the screen can have the new bar already and still the old photo
        fun awaitOffer(name: String) = Screen.awaitThat("a photo that offers \"$name\"") { Screen.find("one.png")?.takeIf { it.control().clickLabel == name } }
        show()
        awaitOffer("Open")
        Screen.await("Select").click()
        Screen.await("Select photos")
        awaitOffer("Select").click()
        Screen.await("1 selected")
        awaitOffer("Remove from selection")
    }

    @Test
    fun favoritesHaveAHeartAndAViewOfTheirOwn() {
        show(photos = listOf("one.png", "two.png", "three.png"))
        Screen.await("Favorites").click()
        Screen.await("No favorites yet. Select photos and tap the heart to add them here.")
        Screen.awaitGone("Select")
        Screen.await("All").click()

        select("one.png", "three.png")
        button("Add to favorites").click()
        Screen.await("Added to favorites")
        Screen.await("one.png, Favorite")
        Screen.await("three.png, Favorite")
        Screen.await("two.png")
        assertEquals(listOf(true, false, true), listOf("one.png", "two.png", "three.png").map { photo(it).favorite })

        Screen.await("Favorites").click()
        Screen.awaitGone("two.png")
        Screen.await("one.png, Favorite")
        select("three.png, Favorite")
        button("Remove from favorites").click()
        Screen.await("Removed from favorites")
        Screen.awaitGone("three.png, Favorite")
        assertEquals(listOf(true, false, false), listOf("one.png", "two.png", "three.png").map { photo(it).favorite })
    }

    /** Only when all of them are favorites is there nothing to add. */
    @Test
    fun aMixedSelectionIsAddedToTheFavorites() {
        show(photos = listOf("one.png", "two.png")) { it.setFavorite(ids.getValue("one.png"), true) }
        select("one.png, Favorite")
        button("Remove from favorites")
        Screen.await("two.png").click()
        Screen.await("2 selected")
        button("Add to favorites").click()
        Screen.await("two.png, Favorite")
        assertEquals(true, photo("one.png").favorite)
    }

    /** What is chosen must stay in sight: it can be removed for good. */
    @Test
    fun theViewStaysWhileSelecting() {
        show(photos = listOf("one.png", "two.png"))
        select("one.png")
        assertFalse(Screen.await("Favorites").control().enabled)
        Screen.await("Cancel selection").click()
        button("Favorites").click()
        Screen.awaitGone("one.png")
    }

    @Test
    fun whatIsAddedIsShownAlsoFromTheFavorites() {
        show()
        Screen.await("Favorites").click()
        Screen.awaitGone("one.png")
        scenario.onActivity { viewModel?.import(listOf(android.net.Uri.fromFile(picture("new.png", 30)))) }
        Screen.await("1 photo added.")
        Screen.awaitThat("the new photo") { Screen.nodes().firstOrNull { node -> node.texts.any { it.startsWith("new") } } }
        Screen.await("one.png")
    }

    @Test
    fun copiedSettingsGoToEveryChosenPhoto() {
        show(photos = listOf("one.png", "two.png", "three.png")) {
            it.setControl(ids.getValue("one.png"), "light.exposure", 1.5)
            it.copySettings(ids.getValue("one.png"), listOf("light"))
        }
        Screen.await("one.png, Edited")
        select("two.png", "three.png")
        assertNull("nothing was copied yet", Screen.find("Paste settings"))
        copied.value = true
        button("Paste settings").click()
        Screen.await("Settings pasted")
        Screen.await("two.png, Edited")
        Screen.await("three.png, Edited")
        assertEquals(listOf(1.5, 1.5, 1.5), listOf("one.png", "two.png", "three.png").map(::exposure))
        assertEquals("one step in each", listOf(1, 1, 1), listOf("one.png", "two.png", "three.png").map(::steps))
    }

    /** The photos can still be on their way out when the next ones are chosen. */
    @Test
    fun whatGoesOutOfSightIsNotChosenAnyMore() {
        val (started, goOn) = CountDownLatch(1) to CountDownLatch(1)
        var blocks = false
        show({
            object : EditorInterface by it {
                override fun execute(photoId: ULong?, command: String, paramsJson: String): String {
                    if (command == "photo.flag" && blocks) {
                        started.countDown()
                        goOn.await(20, TimeUnit.SECONDS)
                    }
                    return it.execute(photoId, command, paramsJson)
                }
            }
        }, photos = listOf("one.png", "two.png")) { it.setFavorite(listOf(ids.getValue("one.png"), ids.getValue("two.png")), true) }
        blocks = true
        Screen.await("Favorites").click()
        select("one.png, Favorite")
        button("Remove from favorites").click()
        assertTrue(started.await(8, TimeUnit.SECONDS))
        select("one.png, Favorite", "two.png, Favorite")
        goOn.countDown()
        Screen.awaitGone("one.png, Favorite")
        Screen.await("1 selected")
        button("Remove from favorites").click()
        Screen.await("No favorites yet. Select photos and tap the heart to add them here.")
        assertEquals(listOf(false, false), listOf("one.png", "two.png").map { photo(it).favorite })
    }

    @Test
    fun whatCannotBeSavedIsTold() {
        show({
            object : EditorInterface by it {
                override fun execute(photoId: ULong?, command: String, paramsJson: String) =
                    if (command == "photo.flag") throw EditorException.StorageFull("full") else it.execute(photoId, command, paramsJson)
            }
        })
        select("one.png")
        button("Add to favorites").click()
        Screen.await(context.getString(EditorException.StorageFull("full").text))
        assertNull(Screen.find("Added to favorites"))
    }

    /** With a disk that takes nothing more the engine says something else than on the second time. */
    @Test
    fun aRemovalThatDoesNotReachTheDiskIsTold() {
        show()
        select("one.png")
        File(dir, "library/catalog.log").apply { assertTrue(delete()) }.mkdirs()
        button("Remove").click()
        Screen.await("Remove 1 photo from ColorCanyy?")
        button("Remove").click()
        Screen.await("The photo was removed, but that couldn't be saved. It may be back when you open ColorCanyy again.")
        Screen.awaitGone("one.png")
    }

    /** The engine takes the photo out of the list also when that does not get to the disk: then it can come back. */
    @Test
    fun aRemovalThatIsNotSavedIsTold() {
        show({
            object : EditorInterface by it {
                override fun deletePhotos(photoIds: List<ULong>) = it.deletePhotos(photoIds).also { throw EditorException.NotSaved("full") }
            }
        })
        select("one.png")
        button("Remove").click()
        Screen.await("Remove 1 photo from ColorCanyy?")
        button("Remove").click()
        Screen.await("The photo was removed, but that couldn't be saved. It may be back when you open ColorCanyy again.")
        Screen.awaitGone("one.png")
    }

    @Test
    fun theNewPartsAreInTurkishToo() {
        show(photos = listOf("one.png", "two.png"), language = "tr") {
            it.setFavorite(ids.getValue("one.png"), true)
            it.setControl(ids.getValue("one.png"), "light.exposure", 1.5)
        }
        copied.value = true
        Screen.await("one.png, Favori, Düzenlendi")
        Screen.await("Tümü")
        Screen.await("Favoriler").click()
        Screen.awaitGone("two.png")
        Screen.await("Seç").click()
        Screen.await("Fotoğraf seç")
        Screen.await("one.png, Favori, Düzenlendi").click()
        Screen.await("Ayarları yapıştır")
        button("Favorilerden çıkar").click()
        Screen.await("Favorilerden çıkarıldı")
        Screen.await("Henüz favori yok. Fotoğrafları seçip kalbe dokununca burada görünürler.")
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
        show({
            object : EditorInterface by it {
                override fun importPhoto(path: String): ImportResult {
                    if (!path.endsWith("one.png")) finish.await()
                    return it.importPhoto(path)
                }
            }
        })
        Screen.await("one.png")
        scenario.onActivity { viewModel?.import(listOf(android.net.Uri.fromFile(picture("two.png", 30)))) }
        val bar = Screen.awaitThat("the progress bar") { Screen.nodes().firstOrNull { it.progress != null } }
        val adding = Screen.await("Adding photos")
        finish.countDown()
        assertFalse("the changing value is announced", bar.live)
        assertEquals("the start is not announced", true, adding.live)
    }
}
