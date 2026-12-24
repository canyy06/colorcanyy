package com.mertcan.colorcanyy

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.ControlSpec
import com.mertcan.colorcanyy.data.controls
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.ui.editor.Section
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The numbers of the sliders, and that the engine knows every slider there is. */
@RunWith(AndroidJUnit4::class)
class DevelopTest {
    private val turkish = Locale.forLanguageTag("tr")
    private val exposure = ControlSpec("light.exposure", "Exposure", -5.0, 5.0, 0.0, 0.01, 2)
    private val radius = ControlSpec("detail.sharpenRadius", "Radius", 0.5, 3.0, 1.0, 0.1, 1)

    @Test
    fun valuesAreWrittenTheWayTheLanguageDoes() {
        assertEquals("+0.35", exposure.format(0.35, Locale.ENGLISH))
        assertEquals("+0,35", exposure.format(0.35, turkish))
        assertEquals("−1,20", exposure.format(-1.2, turkish))
        assertEquals("0,00", exposure.format(-0.004, turkish))
        assertEquals("1.5", radius.format(1.5, Locale.ENGLISH))
        assertEquals("+0.35", exposure.format(0.35, Locale.forLanguageTag("ar")).replace('٫', '.'))
    }

    @Test
    fun typedNumbersAreReadInBothWaysAndBroughtIntoTheRange() {
        for (text in listOf("-1,25", "−1.25", " -1.25 ")) assertEquals(text, -1.25, exposure.parse(text)!!, 1e-9)
        assertEquals(5.0, exposure.parse("80")!!, 0.0)
        assertEquals(0.5, radius.parse("0")!!, 0.0)
        for (tag in listOf("en", "tr", "ar", "fa", "ar-EG")) {
            val locale = Locale.forLanguageTag(tag)
            for (value in listOf(0.35, -1.2)) assertEquals(tag, value, exposure.parse(exposure.format(value, locale)) ?: Double.NaN, 1e-9)
        }
        // the digits of an Arabic keyboard
        assertEquals(1.5, exposure.parse("١٫٥") ?: Double.NaN, 1e-9)
        for (text in listOf("", "-", "1,2,3", "abc", "NaN", "Infinity")) assertNull(text, exposure.parse(text))
    }

    @Test
    fun aValueLandsOnAStep() {
        assertEquals("+0.13", exposure.format(exposure.snap(0.1263), Locale.ROOT))
        assertEquals(radius.default, radius.snap(1.04), 0.0)
        // as a boxed value too: a negative zero would count as a change
        assertEquals(0.0 as Any, exposure.snap(-0.001) as Any)
    }

    @Test
    fun theEngineHasEverySliderAndBothLanguagesNameIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun texts(language: String) =
            context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }).resources
        val (english, turkish) = texts("en") to texts("tr")
        val dir = File(context.filesDir, "develop-test").apply { mkdirs() }
        try {
            val photo = File(dir, "a.png")
            photo.outputStream().use { Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
            val controls = Editor.open(dir.path, (4L shl 30).toULong()).use { it.controls(it.importPhoto(photo.path).photo.id) }
            for (slider in Section.entries.flatMap { it.choices + it.groups }.flatMap { it.sliders.asList() }) {
                val control = controls[slider.id]
                assertNotNull(slider.id, control)
                val spec = control!!.spec
                assertTrue(slider.id, spec.min < spec.max && spec.step > 0 && spec.default in spec.min..spec.max)
                assertTrue(slider.id, english.getString(slider.name) != turkish.getString(slider.name))
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
