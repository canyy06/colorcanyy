package com.mertcan.colorcanyy

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.addToAlbum
import com.mertcan.colorcanyy.data.createAlbum
import com.mertcan.colorcanyy.data.deleteAlbum
import com.mertcan.colorcanyy.data.setControl
import com.mertcan.colorcanyy.data.sortedFor
import com.mertcan.colorcanyy.engine.AlbumInfo
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ImportResult
import com.mertcan.colorcanyy.ui.library.AlbumScreen
import com.mertcan.colorcanyy.ui.library.LibraryScreen
import com.mertcan.colorcanyy.ui.library.LibraryViewModel
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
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

/** Albums and what was edited last, with a library of their own. Going from screen to screen is in AlbumNavigationTest. */
@RunWith(AndroidJUnit4::class)
class AlbumsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "albums-test").apply {
        deleteRecursively() // a crashed run leaves it
        mkdirs()
    }
    private lateinit var host: EditorHost
    private lateinit var library: LibraryViewModel
    private var album by mutableStateOf<LibraryViewModel?>(null)
    private val albumStore = ViewModelStore()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val ids = mutableMapOf<String, ULong>()

    private fun picture(name: String, side: Int) = File(dir, name).apply {
        outputStream().use { Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun <T> engine(call: (EditorInterface) -> T): T = runBlocking { host.call(call) }

    private fun viewModel(album: ULong? = null) = LibraryViewModel(
        host, PhotoImporter(PickedFiles(context.contentResolver, File(dir, "cache")), host), EditQueue(CoroutineScope(SupervisorJob())), {}, MutableStateFlow(false), album,
    )

    private fun show(vararg photos: String, language: String = "en", fontScale: Float = 1f, wrap: (EditorInterface) -> EditorInterface = { it }, prepare: (EditorInterface) -> Unit = {}) {
        host = EditorHost { wrap(Editor.open(dir.path, (4L shl 30).toULong())) }
        photos.forEachIndexed { index, name -> ids[name] = engine { it.importPhoto(picture(name, 20 + index).path) }.photo.id }
        engine(prepare)
        library = viewModel()
        val thumbnails = Thumbnails(host, EditQueue(CoroutineScope(SupervisorJob())))
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity {
            it.setContent {
                Shown(language, fontScale) {
                    ColorCanyyTheme {
                        // going back finds the library as it was, as in the app
                        val states = rememberSaveableStateHolder()
                        val open = album
                        if (open == null) states.SaveableStateProvider("library") { LibraryScreen(library, thumbnails, {}, {}, onOpenAlbum = ::openAlbum) }
                        else AlbumScreen(open, library, thumbnails, {}, onBack = ::closeAlbum)
                    }
                }
            }
        }
    }

    private fun openAlbum(id: ULong) {
        album = ViewModelProvider.create(albumStore, viewModelFactory { initializer { viewModel(id) } })[LibraryViewModel::class]
    }

    /** As in the app: what the album's view model was doing ends. */
    private fun closeAlbum() {
        album = null
        albumStore.clear()
    }

    /** The app's own setting for the language needs the whole app; see LanguageTest. */
    @Composable
    private fun Shown(language: String, fontScale: Float, content: @Composable () -> Unit) {
        val configuration = Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(language)) }
        val resources = LocalContext.current.createConfigurationContext(configuration).resources
        CompositionLocalProvider(
            LocalConfiguration provides configuration, LocalResources provides resources, LocalDensity provides Density(LocalDensity.current.density, fontScale), content = content,
        )
    }

    private fun name(text: String) {
        Screen.awaitThat("a field to type in") { Screen.nodes().firstOrNull { it.editable && it.type(text) } }
    }

    private fun button(name: String) = Screen.awaitThat("the button $name") { Screen.find(name)?.control()?.takeIf { it.enabled } }

    private fun select(vararg names: String, select: String = "Select", empty: String = "Select photos", count: (Int) -> String = { "$it selected" }) {
        Screen.click(select)
        Screen.await(empty)
        names.forEachIndexed { index, name ->
            Screen.click(name)
            Screen.await(count(index + 1))
        }
    }

    private fun photosOf(album: String) = engine { editor -> editor.albumPhotos(editor.albums().single { it.name == album }.id).map { it.fileName } }

    @After
    fun close() {
        scenario?.close()
        dir.deleteRecursively()
    }

    @Test
    fun namesAreSortedAsTheLanguageOfTheAppDoesIt() {
        fun sorted(language: String, vararg names: String) =
            names.mapIndexed { index, name -> AlbumInfo(index.toULong(), name, 0u, null) }.sortedFor(Locale.forLanguageTag(language))

        val names = arrayOf("Zeytin", "Şile", "Sapanca", "İzmir", "Ilgaz", "deniz", "Çeşme", "Cuma")
        assertEquals(listOf("Cuma", "Çeşme", "deniz", "Ilgaz", "İzmir", "Sapanca", "Şile", "Zeytin"), sorted("tr", *names).map { it.name })
        assertEquals("Turkish has ç after every c", listOf("cz", "ça"), sorted("tr", "ça", "cz").map { it.name })
        assertEquals("English has it as a c", listOf("ça", "cz"), sorted("en", "ça", "cz").map { it.name })
        assertEquals("the older one first", listOf<ULong>(0u, 1u), sorted("en", "Trip", "Trip").map { it.id })
    }

    @Test
    fun whatWasEditedLastComesFirstAndAResetPhotoLeaves() {
        show("one.png", "two.png", "three.png")
        Screen.click("Recently edited")
        Screen.await("Photos you edit will show up here.")
        Screen.awaitGone("Select")

        for (name in listOf("three.png", "one.png")) {
            engine { it.setControl(ids.getValue(name), "light.exposure", 1.0) }
            Thread.sleep(1100) // the engine may count in seconds
        }
        scenario!!.onActivity { library.refresh() }
        val first = Screen.await("one.png, Edited").bounds
        val second = Screen.await("three.png, Edited").bounds
        assertTrue("$first then $second", first.top == second.top && first.left < second.left)
        assertNull(Screen.find("two.png"))

        engine { it.execute(ids.getValue("one.png"), "develop.reset", "{}") }
        scenario!!.onActivity { library.refresh() }
        Screen.awaitGone("one.png, Edited")
        assertNull(Screen.find("one.png"))
        Screen.await("three.png, Edited")
    }

    @Test
    fun aNewAlbumNeedsANameAndIsOpened() {
        show("one.png")
        Screen.click("Albums")
        Screen.await("No albums yet.")
        assertNull("photos are not added here", Screen.find("Add photos"))
        Screen.click("New album")
        Screen.await("Album name")
        assertFalse(Screen.await("OK").control().enabled)
        name("   ")
        Screen.awaitThat("no blank name") { Screen.find("   ")?.takeIf { Screen.find("OK")?.control()?.enabled == false } }
        name("a".repeat(101))
        Screen.awaitThat("no longer name") { Screen.find("a".repeat(101))?.takeIf { Screen.find("OK")?.control()?.enabled == false } }
        name("  Trip ")
        button("OK").click()
        Screen.await("This album is empty.")
        Screen.await("Trip")
        Screen.await("Add photos")
        assertNull("nothing to select", Screen.find("Select"))
        assertEquals(listOf("Trip"), engine { it.albums() }.map { it.name })
        Screen.click("Back")
        Screen.await("0 photos")
    }

    @Test
    fun chosenPhotosGoToANewAlbumAndToOneThatIsThere() {
        show("one.png", "two.png", "three.png")
        select("one.png", "two.png")
        button("Add to album").click()
        Screen.click("New album")
        Screen.await("Album name")
        name("Trip")
        button("OK").click()
        Screen.await("Added to “Trip”")
        assertEquals(listOf("two.png", "one.png"), photosOf("Trip"))
        Screen.awaitGone("Added to “Trip”")

        select("one.png", "three.png")
        button("Add to album").click()
        Screen.await("2 photos")
        Screen.click("Trip")
        Screen.await("Added to “Trip”")
        assertEquals(listOf("three.png", "two.png", "one.png"), photosOf("Trip"))
        Screen.awaitGone("Added to “Trip”")

        select("one.png")
        button("Add to album").click()
        Screen.click("Trip")
        Screen.await("Already in “Trip”")
        assertEquals(3, photosOf("Trip").size)
        Screen.click("Albums")
        Screen.await("3 photos")
    }

    /** Leaving the album is asked nowhere and can be undone; removing a photo for good is somewhere else, and is asked. */
    @Test
    fun leavingAnAlbumIsNotRemovingFromTheLibrary() {
        show("one.png", "two.png", "three.png") {
            it.setControl(ids.getValue("one.png"), "light.exposure", 1.0)
            it.addToAlbum(it.createAlbum("Trip"), ids.values.toList())
        }
        Screen.click("Albums")
        Screen.click("Trip")
        select("one.png, Edited", "two.png")
        val leave = button("Remove from album")
        assertNull("only in the menu, and by its full name", Screen.find("Remove"))
        assertTrue("far from the menu", leave.bounds.top > button("More options").bounds.bottom * 3)
        leave.click()
        Screen.await("2 photos removed from the album")
        assertEquals(listOf("three.png"), photosOf("Trip"))
        assertEquals(3, engine { it.photos() }.size)
        Screen.click("Undo")
        Screen.await("one.png, Edited")
        Screen.await("Added to “Trip”")
        assertEquals(listOf("three.png", "two.png", "one.png"), photosOf("Trip"))

        select("one.png, Edited")
        button("More options").click()
        Screen.click("Remove from library")
        Screen.await("Remove 1 photo from ColorCanyy?")
        Screen.await("Its edits are deleted too, and this can't be undone. The original in your gallery is not touched.")
        Screen.click("Remove")
        // while the question is still open, the screen behind it can't be found and looks as if the photo were gone
        Screen.awaitThat("the photo is removed") { true.takeIf { engine { it.photos() }.size == 2 } }
        Screen.awaitGone("one.png, Edited")
        assertEquals(listOf("three.png", "two.png"), photosOf("Trip"))
        assertEquals(listOf("three.png", "two.png"), engine { it.photos() }.map { it.fileName })
    }

    @Test
    fun anAlbumIsRenamedAndDeletedButItsPhotosStay() {
        show("one.png") { it.addToAlbum(it.createAlbum("Trip"), ids.values.toList()) }
        Screen.click("Albums")
        Screen.click("Trip")
        button("More options").click()
        Screen.click("Rename album")
        Screen.await("Album name")
        name("Sea")
        button("OK").click()
        Screen.awaitGone("Album name")
        Screen.await("Sea")
        assertEquals(listOf("one.png"), photosOf("Sea"))

        button("More options").click()
        Screen.click("Delete album")
        Screen.await("Delete the album “Sea”?")
        Screen.await("Its photos stay in your library. This can't be undone.")
        Screen.click("Cancel")
        Screen.awaitGone("Delete the album “Sea”?")
        assertEquals(1, engine { it.albums() }.size)
        button("More options").click()
        Screen.click("Delete album")
        Screen.await("Delete the album “Sea”?")
        Screen.click("Delete album")
        Screen.await("No albums yet.")
        assertEquals(0, engine { it.albums() }.size)
        Screen.click("All")
        Screen.await("one.png")
    }

    /** It is deleted, but not on the disk: this is told before the screen closes. */
    @Test
    fun aDeletionThatIsNotSavedIsTold() {
        show("one.png", wrap = { real ->
            object : EditorInterface by real {
                override fun execute(photoId: ULong?, command: String, paramsJson: String): String {
                    val answer = real.execute(photoId, command, paramsJson)
                    if (command == "album.delete") throw EditorException.NotSaved("")
                    return answer
                }
            }
        }) { it.createAlbum("Trip") }
        Screen.click("Albums")
        Screen.click("Trip")
        button("More options").click()
        Screen.click("Delete album")
        Screen.await("Delete the album “Trip”?")
        Screen.click("Delete album")
        Screen.await("Your last change couldn't be saved.")
        Screen.click("Close")
        Screen.await("No albums yet.")
    }

    /** As when it was deleted from somewhere else while its screen was away. */
    @Test
    fun anAlbumThatIsGoneClosesItsScreen() {
        show("one.png") { it.createAlbum("Trip") }
        Screen.click("Albums")
        Screen.click("Trip")
        Screen.await("This album is empty.")
        engine { editor -> editor.deleteAlbum(editor.albums().single().id) }
        scenario!!.onActivity { album!!.refresh() }
        Screen.await("No albums yet.")
    }

    /** From the gallery, and what is in the library already goes in there with its edits. */
    @Test
    fun photosAreAddedToTheAlbumThatIsOpen() {
        show("one.png", "two.png") {
            it.setControl(ids.getValue("one.png"), "light.exposure", 1.0)
            it.addToAlbum(it.createAlbum("Trip"), listOf(ids.getValue("two.png")))
        }
        Screen.click("Albums")
        Screen.click("Trip")
        Screen.await("two.png")
        val picked = listOf(File(dir, "one.png"), File(dir, "two.png"), picture("new.png", 50)).map(Uri::fromFile)
        scenario!!.onActivity { library.import(picked, album) }
        Screen.await("2 photos added, 1 was already in this album.")
        Screen.await("one.png, Edited")
        Screen.await("new.png")
        assertEquals(listOf("new.png", "two.png", "one.png"), photosOf("Trip"))
        assertEquals(3, engine { it.photos() }.size)
        scenario!!.onActivity { library.import(picked.take(1), album) }
        Screen.await("This photo is already in this album.")
    }

    /** The library goes on with it, and tells how it ended. */
    @Test
    fun leavingAnAlbumDoesNotStopWhatIsBeingAdded() {
        val go = CountDownLatch(1)
        show("one.png", wrap = { real ->
            object : EditorInterface by real {
                override fun importPhoto(path: String): ImportResult {
                    if (path.contains("late")) go.await()
                    return real.importPhoto(path)
                }
            }
        }) { it.createAlbum("Trip") }
        Screen.click("Albums")
        Screen.click("Trip")
        Screen.await("This album is empty.")
        val picked = listOf(picture("early.png", 50), picture("late-1.png", 51), picture("late-2.png", 52)).map(Uri::fromFile)
        scenario!!.onActivity { library.import(picked, album) }
        Screen.await("Adding photos")
        assertTrue("not deleted under them", Screen.find("More options")?.control()?.enabled == false)
        Screen.click("Back")
        Screen.await("New album")
        go.countDown()
        Screen.await("3 photos added.")
        Screen.await("3 photos")
        assertEquals("not to all photos", null, Screen.find("one.png"))
        assertEquals(listOf("late-2.png", "late-1.png", "early.png"), photosOf("Trip"))
    }

    /** Two of one name, and the longest there can be, with the largest text Android offers. */
    @Test
    fun namesCanBeTheSameAndLong() {
        val long = "Uzun bir yaz tatili ".repeat(5).trim().padEnd(100, 'x')
        show("one.png", fontScale = 2f) {
            it.addToAlbum(it.createAlbum("Trip"), ids.values.toList())
            it.createAlbum("Trip")
            it.createAlbum(long)
        }
        Screen.awaitThat("the last of the wide chips") { Screen.find("Albums") ?: null.also { Screen.scrollOn() } }.click()
        Screen.awaitThat("both") { true.takeIf { Screen.nodes().count { "Trip" in it.texts } >= 2 } }
        fun find(what: String): Screen.Node = Screen.awaitThat("\"$what\"") { Screen.find(what) ?: null.also { Screen.scroll(forward = true) } }
        find(long).click()
        Screen.await("This album is empty.")
        for (name in listOf("Back", "More options", "Add photos")) {
            val bounds = button(name).bounds
            assertTrue("$name at $bounds", bounds.width() > 0 && bounds.right <= context.resources.displayMetrics.widthPixels)
        }
        button("More options").click()
        Screen.click("Delete album")
        Screen.await("Delete the album “$long”?")
        val delete = button("Delete album").bounds
        assertTrue("$delete", delete.bottom <= context.resources.displayMetrics.heightPixels && delete.height() > 0)
        Screen.click("Cancel")
        Screen.awaitGone("Delete the album “$long”?")
        Screen.click("Back")

        Screen.awaitThat("the first of the chips") { Screen.find("All") ?: null.also { Screen.scrollBack() } }.click()
        select("one.png")
        button("Add to album").click()
        find(long).click()
        Screen.await("Added to “$long”")
        assertEquals(listOf("one.png"), photosOf(long))
    }

    @Test
    fun albumsAreInTurkishToo() {
        show("one.png", language = "tr")
        Screen.click("Son düzenlenenler")
        Screen.await("Düzenlediğin fotoğraflar burada görünecek.")
        Screen.click("Albümler")
        Screen.await("Henüz albüm yok.")
        Screen.click("Yeni albüm")
        Screen.await("Albüm adı")
        name("Tatil")
        button("Tamam").click()
        Screen.await("Bu albüm boş.")
        Screen.click("Geri")
        Screen.await("0 fotoğraf")
        Screen.click("Tümü")
        select("one.png", select = "Seç", empty = "Fotoğraf seç") { "$it seçili" }
        button("Albüme ekle").click()
        Screen.click("Tatil")
        Screen.await("“Tatil” albümüne eklendi")
        Screen.click("Albümler")
        Screen.click("Tatil")
        select("one.png", select = "Seç", empty = "Fotoğraf seç") { "$it seçili" }
        button("Diğer seçenekler").click()
        Screen.await("Kütüphaneden kaldır")
        Screen.back()
        Screen.awaitGone("Kütüphaneden kaldır")
        button("Albümden çıkar").click()
        Screen.await("1 fotoğraf albümden çıkarıldı")
        Screen.await("Geri al")
        Screen.await("Bu albüm boş.")
        button("Diğer seçenekler").click()
        Screen.click("Albümü sil")
        Screen.await("“Tatil” albümü silinsin mi?")
        Screen.await("Fotoğrafları kütüphanende kalır. Bu geri alınamaz.")
    }

    @Test
    fun aHurriedSecondTapMakesNoSecondAlbum() {
        show("one.png")
        Screen.click("Albums")
        Screen.click("New album")
        Screen.await("Album name")
        name("Trip")
        Screen.awaitStill()
        Screen.tapTwice(button("OK"))
        Screen.await("This album is empty.")
        assertEquals(listOf("Trip"), engine { editor -> editor.albums().map { it.name } })
    }

    @Test
    fun aHurriedSecondTapDeletesAnAlbumOnlyOnce() {
        show("one.png") { it.createAlbum("Trip") }
        Screen.click("Albums")
        Screen.click("Trip")
        button("More options").click()
        Screen.click("Delete album")
        Screen.await("Delete the album “Trip”?")
        Screen.awaitStill()
        Screen.tapTwice(button("Delete album"))
        Screen.await("No albums yet.")
        assertNull("nothing went wrong", Screen.find("Close"))
    }

    @Test
    fun aHurriedSecondTapAsksForPhotosOnlyOnce() {
        var asked = 0
        val filter = IntentFilter().apply {
            listOf("android.provider.action.PICK_IMAGES", Intent.ACTION_OPEN_DOCUMENT, "androidx.activity.result.contract.action.PICK_IMAGES").forEach(::addAction)
            addDataType("image/*")
        }
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == null || !filter.hasAction(intent.action)) return null
                asked++
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(monitor)
        try {
            show("one.png")
            Screen.await("one.png")
            Screen.awaitStill()
            Screen.tapTwice(button("Add photos"))
            Screen.awaitThat("the photo picker") { asked.takeIf { it > 0 } }
            Screen.awaitStill()
            assertEquals(1, asked)
            // and it can be asked for again
            button("Add photos").click()
            Screen.awaitThat("the photo picker again") { true.takeIf { asked == 2 } }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }
}
