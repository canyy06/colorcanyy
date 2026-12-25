package com.mertcan.colorcanyy

import android.content.res.Configuration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.LicenseEntry
import com.mertcan.colorcanyy.data.LicenseGroup
import com.mertcan.colorcanyy.ui.settings.LicenseTextScreen
import com.mertcan.colorcanyy.ui.settings.LicensesScreen
import com.mertcan.colorcanyy.ui.settings.paragraphs
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val IJG = "This software is based in part on the work of the Independent JPEG Group."

@RunWith(AndroidJUnit4::class)
class LicensesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val entries = (context.applicationContext as ColorCanyyApplication).licenses
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun close() {
        scenario?.close()
    }

    private fun entry(name: String) = entries.first { it.name == name }

    private fun LicenseEntry.says(words: String) = texts.any { words in it }

    @Test
    fun everyComponentHasItsLicenceAndAnAddress() {
        assertEquals("each has its own id", entries.size, entries.map { it.id }.toSet().size)
        assertEquals(LicenseGroup.entries, entries.map { it.group }.distinct())
        for (entry in entries) {
            assertTrue(entry.id, entry.license.isNotEmpty() && entry.texts.isNotEmpty() && entry.texts.all(String::isNotBlank))
            assertTrue(entry.id + entry.source, entry.source.startsWith("http"))
        }
    }

    /** What the licences themselves ask for, and COLORCANYY.md section 5. */
    @Test
    fun whatHasToBeSaidIsSaid() {
        val bridge = entries.filter { it.name.startsWith("uniffi") }
        assertTrue(bridge.isNotEmpty())
        for (entry in bridge) {
            assertEquals("MPL-2.0", entry.license)
            assertEquals("https://github.com/mozilla/uniffi-rs", entry.source)
            assertTrue(entry.says("Mozilla Public License"))
        }
        with(entry("Java Native Access")) {
            assertEquals("Apache-2.0", license)
            assertEquals("Dual-licensed: LGPL-2.1-or-later or Apache-2.0. Used under Apache-2.0.", note)
        }
        assertTrue(entry("libffi").says("Anthony Green"))
        assertEquals(IJG, entry("jpeg-encoder").note)
        assertTrue(entry("jpeg-encoder").says("Independent JPEG Group License"))
        with(entry("Inter")) {
            assertEquals(LicenseGroup.Fonts, group)
            assertTrue(says("The Inter Project Authors") && says("SIL OPEN FONT LICENSE"))
        }
        with(entry("LightCraft")) {
            assertTrue(says("based on LightCraft") && says("Permission is hereby granted") && says("Apache License"))
        }
    }

    @Test
    fun aTextIsReadParagraphByParagraph() {
        assertEquals(listOf("MIT License", "Permission is\ngranted.", "End"), paragraphs("\n      MIT License\r\n\r\n  Permission is\n  granted.\n \n\n\nEnd"))
    }

    private fun show(content: @Composable () -> Unit) {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { it.setContent { ColorCanyyTheme { content() } } }
    }

    private fun text(id: Int) = context.getString(id)

    private fun field() = Screen.awaitThat("the search field") { Screen.nodes().firstOrNull { it.editable } }

    @Test
    fun aSearchFindsNamesAndLicences() {
        show { LicensesScreen(entries, onOpen = {}, onBack = {}) }
        Screen.await("LightCraft")
        field().type(" UNIFFI_core ")
        Screen.await("uniffi_core")
        Screen.awaitGone("LightCraft")
        assertNull("no heading over nothing", Screen.find(text(R.string.licenses_android)))
        field().type("cdla")
        Screen.await("webpki-roots")
        field().type("nothing is called this")
        Screen.await(text(R.string.licenses_none))
        Screen.click(text(R.string.licenses_search_clear))
        Screen.await("LightCraft")
        Screen.awaitGone(text(R.string.licenses_none))
    }

    /** The list keeps the row on top when what is above it changes; a search has to show its first result. */
    @Test
    fun aSearchStartsAtTheTop() {
        show { LicensesScreen(entries, onOpen = {}, onBack = {}) }
        Screen.await("LightCraft")
        repeat(3) { Screen.awaitThat<Boolean>("a page further") { true.takeIf { Screen.scroll(forward = true) } } }
        Screen.awaitGone("LightCraft")
        field().type("a")
        Screen.await(text(R.string.licenses_app))
    }

    @Test
    fun aLinkThatNothingCanOpenIsTold() {
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) = throw IllegalArgumentException(uri)
        }
        show { CompositionLocalProvider(LocalUriHandler provides noBrowser) { LicenseTextScreen(entry("uniffi"), onBack = {}) } }
        Screen.await("github.com/mozilla/uniffi-rs")
        Screen.click(text(R.string.license_source))
        Screen.await(text(R.string.error_no_browser))
    }

    @Test
    fun theScreensAreInTurkishToo() {
        val turkish = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("tr")) })
        var opened: LicenseEntry? = null
        show {
            CompositionLocalProvider(LocalContext provides turkish, LocalResources provides turkish.resources) {
                LicensesScreen(entries, onOpen = { opened = it }, onBack = {})
            }
        }
        listOf("Açık kaynak lisansları", "Ara", "Uygulama", "Rust kütüphaneleri").forEach(Screen::await)
        field().type("jpeg-encoder")
        Screen.await(IJG)
        Screen.awaitStill()
        Screen.click(IJG)
        Screen.awaitThat("the entry") { opened?.takeIf { it.name == "jpeg-encoder" } }
        field().type("böyle bir şey yok")
        Screen.await("Eşleşme yok.")
    }

    /** From Settings to a text and back, in the app itself. */
    @Test
    fun aTextIsOpenedAndLeft() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Screen.click(text(R.string.settings))
        Screen.awaitThat("the licences") {
            Screen.find(text(R.string.settings_licenses))?.takeIf { it.control().click() } ?: run {
                Screen.nodes().firstOrNull { it.scrollable }?.perform(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                null
            }
        }
        // its version has a "+", which an address could turn into a space
        field().type("spirv")
        Screen.await(entry("spirv").detail)
        Screen.awaitStill()
        Screen.click(entry("spirv").detail)
        Screen.await("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION")
        scenario!!.recreate()
        Screen.await("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION")
        assertTrue(Screen.back())
        Screen.await(entry("spirv").detail)
        assertEquals("the search is still there", "spirv", field().texts.first { it == "spirv" })
        assertFalse(Screen.nodes().any { "LightCraft" in it.texts })
        Screen.awaitStill()
        Screen.click(text(R.string.back))
        Screen.await(text(R.string.settings_licenses))
        Screen.awaitGone(text(R.string.licenses_search))
    }
}
