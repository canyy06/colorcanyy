package com.mertcan.colorcanyy

import android.app.LocaleManager
import android.graphics.Bitmap
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.history
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val NAME = "language-test.png"

/** The language of the app, in the app as it is and with its own library. The phone is in English, as for most tests. */
@RunWith(AndroidJUnit4::class)
class LanguageTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as ColorCanyyApplication
    private var scenario: ActivityScenario<MainActivity>? = null
    private var id = 0uL

    @Before
    fun addAPhoto() {
        val file = File(app.cacheDir, NAME)
        file.outputStream().use { Bitmap.createBitmap(61, 43, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        id = runBlocking { app.editor.call { it.importPhoto(file.path) } }.photo.id
        file.delete()
        choose("")
        launch()
        Screen.await("Settings")
    }

    @After
    fun leaveNothing() {
        choose("")
        // while there is an activity: without one it would not be written down
        if (Build.VERSION.SDK_INT < 33) Screen.awaitThat("no language in the file") { true.takeIf { !stored.exists() } }
        scenario?.close()
        runBlocking { app.editor.call { it.deletePhotos(listOf(id)) } }
    }

    private fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    /** Not by the app's own setting: from Android 13 as the phone's settings do it. */
    private fun choose(tag: String) {
        if (Build.VERSION.SDK_INT >= 33) app.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        else instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }
    }

    private fun choice(name: String) = Screen.awaitThat("the choice $name") {
        // one look for all chips: one for each can take a slow computer longer than the wait
        val seen = Screen.nodes().map { it to it.control().bounds }
        // the words of a chip are in it or below it
        val row = seen.filter { it.first.checkable }.map { (chip) -> chip to seen.filter { it.second == chip.bounds }.flatMap { it.first.texts } }
        // the theme has a "System" too; this one is with the two languages
        val english = row.indexOfFirst { "English" in it.second }
        val at = row.indexOfFirst { name in it.second && english >= 0 && row.indexOf(it) >= english - 1 }
        row.getOrNull(at)?.first ?: null.also { Screen.scroll(forward = true) }
    }

    private fun awaitChosen(name: String) = Screen.awaitThat("$name is chosen") {
        Screen.lookAgain()
        true.takeIf { choice(name).checked }
    }

    private fun activity(): MainActivity {
        lateinit var activity: MainActivity
        scenario!!.onActivity { activity = it }
        return activity
    }

    @Test
    fun theAppSpeaksWhatIsChosen() {
        Screen.click("Settings")
        awaitChosen("System")
        choice("Türkçe").click()
        // the same screen, at the same place
        Screen.await("Ayarlar")
        Screen.await("Uygulama dili")
        awaitChosen("Türkçe")
        choice("Sistem")
        choice("English").click()
        Screen.await("App language")
        awaitChosen("English")
        choice("Türkçe").click()
        awaitChosen("Türkçe")
        choice("Sistem").click()
        Screen.await("App language")
        awaitChosen("System")
        // and back to where the settings were opened
        Screen.click("Back")
        Screen.await(NAME)
    }

    /** The phone speaks it already: nothing on the screen changes but the mark. */
    @Test
    fun theLanguageOfThePhoneCanBeChosenToo() {
        Screen.click("Settings")
        choice("English").click()
        awaitChosen("English")
        Screen.click("Back")
        Screen.click("Settings")
        awaitChosen("English")
        assertStored("en")
    }

    /** Before Android 13: a file of AppCompat. */
    private val stored get() = app.getFileStreamPath("androidx.appcompat.app.AppCompatDelegate.application_locales_record_file")

    /** For a new process. */
    private fun assertStored(tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            assertEquals(tag, app.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags())
        } else {
            Screen.awaitThat("$tag in the file") { true.takeIf { stored.exists() && "\"$tag\"" in stored.readText() } }
        }
    }

    @Test
    fun itIsKeptForTheNextStart() {
        Screen.click("Settings")
        choice("Türkçe").click()
        Screen.await("Ayarlar")
        assertStored("tr")
        scenario?.close()
        if (Build.VERSION.SDK_INT < 33) {
            // as in a new process, which knows only the file
            AppCompatDelegate::class.java.getDeclaredMethod("resetStaticRequestedAndStoredLocales").apply { isAccessible = true }.invoke(null)
        }
        launch()
        Screen.click("Ayarlar")
        awaitChosen("Türkçe")
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun thePhonesOwnSettingIsTheSame() {
        val manager = app.getSystemService(LocaleManager::class.java)
        Screen.click("Settings")
        choose("tr")
        Screen.await("Ayarlar")
        awaitChosen("Türkçe")
        choice("English").click()
        Screen.await("App language")
        assertEquals("en", manager.applicationLocales.toLanguageTags())
        choose("")
        awaitChosen("System")
        choice("Türkçe").click()
        Screen.await("Uygulama dili")
        choice("Sistem").click()
        Screen.await("App language")
        assertEquals("", manager.applicationLocales.toLanguageTags())
    }

    /** As when the phone turns: the photo, its settings and what can be undone. Numbers are written as the language does it. */
    @Test
    fun anOpenPhotoStaysAsItIs() {
        fun awaitExposure(name: String, value: String) = Screen.awaitThat("$name at $value") { Screen.find(name)?.takeIf { it.state == value } }
        fun labels() = runBlocking { app.editor.call { it.history(id) } }.labels
        Screen.click(NAME)
        Screen.click("Light")
        Screen.await("Exposure").setProgress(0.5f)
        awaitExposure("Exposure", "+0.50")
        val before = labels()
        val shown = activity()

        choose("tr")
        awaitExposure("Pozlama", "+0,50")
        assertNotSame(shown, activity())
        Screen.await(NAME)
        assertEquals(before, labels())
        Screen.click("Geri al")
        awaitExposure("Pozlama", "0,00")
        Screen.click("Yinele")
        awaitExposure("Pozlama", "+0,50")

        choose("en")
        awaitExposure("Exposure", "+0.50")
        assertEquals(before, labels())
        Screen.back()
        Screen.await("Settings")
    }

    /** Also what is shown for a moment, and how it is counted. */
    @Test
    fun messagesAreInTheChosenLanguage() {
        Screen.click("Settings")
        choice("Türkçe").click()
        Screen.await("Ayarlar")
        Screen.click("Geri")
        Screen.click(NAME)
        Screen.click("Diğer seçenekler")
        Screen.click("Favorilere ekle")
        Screen.await("Favorilere eklendi")
    }
}
