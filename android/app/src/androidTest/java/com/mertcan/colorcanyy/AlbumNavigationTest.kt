package com.mertcan.colorcanyy

import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.addToAlbum
import com.mertcan.colorcanyy.data.createAlbum
import com.mertcan.colorcanyy.data.deleteAlbum
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Albums in the app as it is, with its own library. The phone is in English, as for most tests. */
@RunWith(AndroidJUnit4::class)
class AlbumNavigationTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ColorCanyyApplication
    private var photos = emptyList<ULong>()
    private var albums = emptyList<ULong>()
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun fill() {
        photos = List(45) { index ->
            val named = File(app.cacheDir, "album-photo-${index + 10}.png")
            named.outputStream().use { Bitmap.createBitmap(20 + index, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
            runBlocking { app.editor.call { it.importPhoto(named.path) } }.photo.id.also { named.delete() }
        }
        runBlocking {
            app.editor.call { editor ->
                albums = List(16) { editor.createAlbum("Album ${it + 10}") }
                editor.addToAlbum(albums.last(), photos)
            }
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun leaveNothing() {
        scenario?.close()
        runBlocking {
            app.editor.call { editor ->
                albums.forEach(editor::deleteAlbum)
                editor.deletePhotos(photos)
            }
        }
    }

    private fun scrollTo(text: String) = Screen.awaitThat("\"$text\"", 20_000) { Screen.find(text) ?: null.also { if (Screen.scroll(forward = true)) Screen.awaitStill() } }

    private fun place(text: String) = Screen.awaitThat("the place of \"$text\"") { Screen.find(text)?.bounds?.takeIf { it.height() > 0 } }

    @Test
    fun backGoesFromThePhotoToTheAlbumAndToTheAlbumsWhereTheyWere() {
        Screen.click("Albums")
        scrollTo("Album 25")
        Screen.awaitStill()
        val card = place("Album 25")
        Screen.click("Album 25")
        Screen.await("album-photo-54.png")
        scrollTo("album-photo-10.png")
        Screen.awaitStill()
        val tile = place("album-photo-10.png")
        Screen.click("album-photo-10.png")
        Screen.await("Export")

        Screen.back()
        Screen.await("Select")
        assertEquals("the album is where it was", tile, place("album-photo-10.png"))
        assertNull("not the library", Screen.find("Favorites"))

        // and by the button in the bar
        Screen.click("album-photo-10.png")
        Screen.await("Export")
        Screen.click("Back")
        Screen.await("Select")
        assertEquals(tile, place("album-photo-10.png"))

        Screen.back()
        Screen.await("Favorites")
        assertEquals("the albums are where they were", card, place("Album 25"))
    }

    /** As when the phone turns, or the language changes. */
    @Test
    fun aNewActivityIsInTheSameAlbum() {
        Screen.click("Albums")
        Screen.click("Album 10")
        Screen.await("This album is empty.")
        scenario!!.recreate()
        Screen.await("This album is empty.")
        Screen.await("Album 10")
        Screen.back()
        Screen.await("New album")
    }
}
