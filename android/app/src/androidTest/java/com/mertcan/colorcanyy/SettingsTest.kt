package com.mertcan.colorcanyy

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.core.content.edit
import androidx.core.content.res.use
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.children
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.ui.export.ExportChoice
import com.mertcan.colorcanyy.ui.export.SizeOption
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.settings.PanelSize
import com.mertcan.colorcanyy.ui.settings.Settings
import com.mertcan.colorcanyy.ui.settings.SettingsScreen
import com.mertcan.colorcanyy.ui.settings.SettingsStore
import com.mertcan.colorcanyy.ui.settings.ThemeChoice
import com.mertcan.colorcanyy.ui.theme.Accent
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import com.mertcan.colorcanyy.ui.theme.colorScheme
import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val preferences = context.getSharedPreferences("settings-test", Context.MODE_PRIVATE)
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun empty() = preferences.edit(commit = true) { clear() }

    @After
    fun close() {
        scenario?.close()
        context.deleteSharedPreferences("settings-test")
    }

    @Test
    fun whatWasSetIsThereAfterARestart() {
        assertEquals(Settings(), SettingsStore(preferences).state.value)
        val other = Settings(
            ThemeChoice.Light, Accent.Leaf, dynamicColor = true, PanelSize.Large, haptics = false,
            ExportChoice(ExportFormat.PNG, SizeOption.Medium, quality = 71, removeLocation = false, removeCamera = true),
        )
        SettingsStore(preferences).update { other }
        assertEquals(other, SettingsStore(preferences).state.value)
    }

    @Test
    fun whatCannotBeReadIsAtItsDefault() {
        preferences.edit(commit = true) {
            putString("theme", "Sepia").putString("accent", "").putString("export.size", "Poster").putInt("export.quality", 900)
        }
        assertEquals(Settings(export = ExportChoice(quality = 100)), SettingsStore(preferences).state.value)
    }

    /** 4.5 to 1 for text and 3 to 1 for the edges of controls, on everything they are put on. */
    @Test
    fun everyAccentCanBeReadInBothThemes() {
        fun check(what: String, front: Color, back: Color, least: Double) {
            val contrast = ColorUtils.calculateContrast(front.toArgb(), back.toArgb())
            assertTrue("$what: $contrast", contrast >= least)
        }
        for (dark in listOf(true, false)) for (accent in Accent.entries) with(colorScheme(dark, accent)) {
            val name = "$accent, dark $dark"
            for (back in listOf(background, surface, surfaceContainer, surfaceContainerHigh)) {
                for (text in listOf(primary, onSurface, onSurfaceVariant, error)) check(name, text, back, 4.5)
                check(name, outline, back, 3.0)
            }
            check(name, onPrimary, primary, 4.5)
            check(name, onSecondaryContainer, secondaryContainer, 4.5)
            check(name, inverseOnSurface, inverseSurface, 4.5)
            check(name, inversePrimary, inverseSurface, 4.5)
        }
    }

    private lateinit var store: SettingsStore
    private lateinit var scheme: ColorScheme

    /** In this [language], or in the one of the tests. */
    private fun open(language: String? = null, onLink: (String) -> Unit = { throw IllegalArgumentException(it) }) {
        store = SettingsStore(preferences)
        val browser = object : UriHandler {
            override fun openUri(uri: String) = onLink(uri)
        }
        var title = ""
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { activity ->
            val shown = if (language == null) activity else activity.createConfigurationContext(
                Configuration(activity.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
            )
            title = shown.getString(R.string.theme)
            activity.setContent {
                val settings by store.state.collectAsState()
                CompositionLocalProvider(
                    LocalSettings provides settings,
                    LocalUriHandler provides browser,
                    LocalContext provides shown,
                    LocalResources provides shown.resources,
                ) {
                    ColorCanyyTheme {
                        scheme = MaterialTheme.colorScheme
                        SettingsScreen(store, onLicenses = {}, onBack = {})
                    }
                }
            }
        }
        Screen.await(title)
    }

    private fun text(id: Int) = context.getString(id)

    private fun choose(name: String) {
        Screen.awaitThat(name) {
            Screen.find(name)?.takeIf { it.control().enabled } ?: run {
                // further down
                Screen.nodes().firstOrNull { it.scrollable }?.perform(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                Thread.sleep(300)
                null
            }
        }.click()
    }

    @Test
    fun aChoiceShowsAtOnce() {
        open()
        choose(text(R.string.theme_light))
        Screen.awaitThat("the light theme") { true.takeIf { scheme.background == colorScheme(false, Accent.Amber).background } }
        choose(text(R.string.accent_teal))
        Screen.awaitThat("the accent") { true.takeIf { scheme.primary == Accent.Teal.color(false) } }
        Screen.awaitThat("teal is marked") { true.takeIf { Screen.find(text(R.string.accent_teal))?.control()?.checked == true } }
        assertFalse(Screen.await(text(R.string.accent_amber)).control().checked)
        choose(text(R.string.panel_large))
        choose(text(R.string.haptics))
        choose(text(R.string.format_png))
        Screen.awaitGone(text(R.string.export_quality))
        choose(text(R.string.export_remove_location))
        assertEquals(
            Settings(ThemeChoice.Light, Accent.Teal, panel = PanelSize.Large, haptics = false, export = ExportChoice(ExportFormat.PNG, removeLocation = false)),
            store.state.value,
        )
    }

    @Test
    fun theWallpapersAccentTakesTheChoiceAway() {
        assumeTrue(Build.VERSION.SDK_INT >= 31)
        open()
        choose(text(R.string.dynamic_color))
        Screen.await(text(R.string.accent_from_wallpaper))
        assertFalse(Screen.await(text(R.string.accent_teal)).control().enabled)
        assertEquals("the greys stay", colorScheme(true, Accent.Amber).surface, scheme.surface)
        choose(text(R.string.dynamic_color))
        Screen.awaitGone(text(R.string.accent_from_wallpaper))
        choose(text(R.string.accent_teal))
    }

    @Test
    fun aLinkThatNothingCanOpenIsTold() {
        open()
        choose(text(R.string.source_code))
        Screen.await(text(R.string.error_no_browser))
    }

    /** Not to the policy in the other language. */
    @Test
    fun thePrivacyPolicyIsInTheLanguageOfTheApp() {
        for ((language, name, file) in listOf(Triple("en", "Privacy policy", "privacy-policy.md"), Triple("tr", "Gizlilik politikası", "gizlilik-politikasi.md"))) {
            var opened: String? = null
            open(language) { opened = it }
            choose(name)
            Screen.awaitThat("the policy in $language") { opened }
            assertEquals("https://github.com/canyy06/colorcanyy/blob/android/docs/$file", opened)
            scenario?.close()
        }
    }

    /** What scrolls away goes under the title. */
    @Test
    fun theKeyboardIsNeverUnderTheTitle() {
        open()
        val list = Screen.awaitThat("the list") { Screen.nodes().firstOrNull { it.scrollable } }
        while (list.perform(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)) Thread.sleep(300)
        val title = Screen.await(text(R.string.settings)).bounds
        val now = SystemClock.uptimeMillis()
        repeat(16) {
            // backwards
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                instrumentation.sendKeySync(KeyEvent(now, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_TAB, 0, KeyEvent.META_SHIFT_ON))
            }
            Thread.sleep(300)
            Screen.lookAgain()
            val focused = Screen.nodes().firstOrNull { it.focused && !it.scrollable } ?: return@repeat
            // the button beside the title
            if (focused.bounds.right <= title.left) return
            assertTrue("${focused.texts} at ${focused.bounds}, the title at $title", focused.bounds.top >= title.bottom)
        }
    }

    /** Material's own mark of where the keyboard is can hardly be seen. */
    @Test
    fun theKeyboardIsMarkedWithTheAccent() {
        open()
        fun accents(name: String): Int {
            val picture = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
            val part = Screen.await(name).control().bounds
            val accent = Accent.Amber.color(true).toArgb()
            return (part.left until part.right).sumOf { x -> (part.top until part.bottom).count { y -> picture.getPixel(x, y) == accent } }
        }
        for (name in listOf(R.string.theme_light, R.string.haptics).map(::text)) {
            val before = accents(name)
            Screen.awaitThat("the keyboard on $name") {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
                Thread.sleep(200)
                true.takeIf { Screen.find(name)?.control()?.focused == true }
            }
            Thread.sleep(300)
            val after = accents(name)
            assertTrue("$name: $before accent pixels, with the keyboard $after", after > before + 100)
        }
    }

    @Test
    fun theQualityIsReadOnce() {
        open()
        val quality = Screen.awaitThat("the quality") {
            Screen.nodes().firstOrNull { it.progress != null } ?: run {
                Screen.nodes().firstOrNull { it.scrollable }?.perform(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                Thread.sleep(300)
                null
            }
        }
        assertEquals(listOf(text(R.string.export_quality), "90"), quality.texts)
        assertEquals(1, Screen.nodes().count { text(R.string.export_quality) in it.texts || "90" in it.texts })
        quality.setProgress(40f)
        Screen.awaitThat("the new quality") { true.takeIf { store.state.value.export.quality == 40 } }
    }

    /** Behind the editor the window is dark too, or it would flash while the phone turns. A long press in a window of its own does not tick either. */
    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun theEditorIsDarkAndQuietInAllItsWindows() {
        val app = context.applicationContext as ColorCanyyApplication
        val before = app.settings.state.value
        val file = File(context.cacheDir, "settings-test.png")
        file.outputStream().use { Bitmap.createBitmap(60, 41, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val id = runBlocking { app.editor.call { it.importPhoto(file.path) } }.photo.id
        try {
            instrumentation.runOnMainSync { app.settings.update { Settings(ThemeChoice.Light, haptics = false) } }
            scenario = ActivityScenario.launch(MainActivity::class.java)
            Screen.await("settings-test.png").click()
            Screen.await(text(R.string.tool_light)).click()
            val slider = Screen.await(text(R.string.control_exposure))
            scenario!!.onActivity {
                val background = (it.window.decorView.background as ColorDrawable).color
                assertEquals(colorScheme(true, Accent.Amber).background.toArgb(), background)
            }
            slider.act(text(R.string.type_value))
            Screen.awaitThat("the number field") { Screen.nodes().firstOrNull { it.editable } }
            instrumentation.runOnMainSync {
                fun composed(view: View): List<View> =
                    if (view.javaClass.simpleName == "AndroidComposeView") listOf(view) else (view as? ViewGroup)?.children.orEmpty().flatMap(::composed).toList()
                val views = WindowInspector.getGlobalWindowViews().flatMap(::composed)
                assertTrue("a window for the dialog", views.size > 1)
                assertTrue(views.none { it.isHapticFeedbackEnabled })
            }
        } finally {
            instrumentation.runOnMainSync { app.settings.update { before } }
            runBlocking { app.editor.call { it.deletePhotos(listOf(id)) } }
            file.delete()
        }
    }

    /** Before the app runs Android draws its window, by the theme that MainActivity gave it last. */
    @Test
    fun theFirstWindowLooksLikeTheApp() {
        fun background(theme: ThemeChoice, night: Boolean) = context.createConfigurationContext(
            Configuration().apply { uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO },
        ).run {
            setTheme(theme.launch)
            obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).use { Color(it.getColor(0, 0)) }
        }
        for (night in listOf(true, false)) {
            assertEquals(colorScheme(true, Accent.Amber).background, background(ThemeChoice.Dark, night))
            assertEquals(colorScheme(false, Accent.Amber).background, background(ThemeChoice.Light, night))
            assertEquals(colorScheme(night, Accent.Amber).background, background(ThemeChoice.System, night))
        }
    }

    /** The app itself, with its own settings. */
    @Test
    fun theWholeAppFollowsTheSettings() {
        val own = (context.applicationContext as ColorCanyyApplication).settings
        val before = own.state.value
        try {
            instrumentation.runOnMainSync { own.update { Settings(ThemeChoice.Light, haptics = false) } }
            scenario = ActivityScenario.launch(MainActivity::class.java)
            fun await(light: Boolean) = Screen.awaitThat("light $light") {
                var now = !light
                scenario!!.onActivity {
                    val content = (it.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0)
                    // dark icons on a light screen; and no ticks while they are off
                    now = WindowCompat.getInsetsController(it.window, it.window.decorView).run { isAppearanceLightStatusBars && isAppearanceLightNavigationBars } &&
                        !content.isHapticFeedbackEnabled
                }
                true.takeIf { now == light }
            }
            await(light = true)
            instrumentation.runOnMainSync { own.update { Settings() } }
            await(light = false)
        } finally {
            instrumentation.runOnMainSync { own.update { before } }
        }
    }
}
