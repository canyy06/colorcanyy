package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.test.filters.SdkSuppress
import com.mertcan.colorcanyy.data.STAMP_HUE
import com.mertcan.colorcanyy.data.STAMP_SIZE
import com.mertcan.colorcanyy.data.StampColors
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.letters
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.engine.DateStamp
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportMetadata
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportStage
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.engine.StampCorner
import com.mertcan.colorcanyy.engine.StampFont
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StampScreenTest : EditorOnScreen() {
    private val orange = StampColors.first()

    @After
    fun resetLanguage() = Language.set(null)

    private fun openDated(photo: Bitmap = halves(), textSize: Float = 1f) {
        val file = File(dir, "dated.jpg")
        file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        file.addExif(takenAt = "2026:12:26 14:31:05")
        open(Section.Stamp, file, textSize) {}
    }

    private fun Int.isNear(rgb: Int) = abs(Color.red(this) - Color.red(rgb)) + abs(Color.green(this) - Color.green(rgb)) + abs(Color.blue(this) - Color.blue(rgb)) < 90

    /** The quarters of the picture with the color of a stamp in them. */
    private fun Bitmap.stamped(rgb: Int = orange): Set<StampCorner> {
        val found = mutableSetOf<StampCorner>()
        for (y in 0 until height) for (x in 0 until width) {
            if (getPixel(x, y).isNear(rgb)) found += StampCorner.entries[(if (y * 2 < height) 0 else 2) + if (x * 2 < width) 0 else 1]
        }
        return found
    }

    private fun awaitStamp(corner: StampCorner?, rgb: Int = orange) = Screen.awaitThat("a stamp: $corner, it is ${viewModel.state.value.stamp}") {
        viewModel.state.value.run { true.takeIf { !loading && image?.stamped(rgb) == setOfNotNull(corner) } }
    }

    private var sweep = 0
    private var down = true

    /** What is called [name] in the panel: it is low, and its rows are longer than the screen is wide. */
    private fun <T : Any> reveal(name: String, look: (Screen.Node) -> T?): T = Screen.awaitThat(name, timeout = 30_000) {
        Screen.find(name)?.let(look) ?: null.also {
            val sideways = if (sweep % 7 < 3) AccessibilityAction.ACTION_SCROLL_RIGHT else AccessibilityAction.ACTION_SCROLL_LEFT
            // along the rows and back, then to the next part of the panel, and from its end up again
            if (sweep++ % 7 < 6) Screen.nodes().forEach { it.perform(sideways) } else if (!Screen.scroll(down)) down = !down
            Screen.awaitStill()
            Screen.lookAgain()
        }
    }

    private fun press(name: String) = reveal(name) { node -> true.takeIf { node.click() } }

    private fun awaitChosen(name: String) = reveal(name) { node -> node.control().takeIf { it.checked } }

    private fun turnOn(corner: StampCorner? = StampCorner.BOTTOM_RIGHT) {
        Screen.click("Date stamp")
        awaitStamp(corner)
    }

    private fun drawn() = viewModel.state.value.stamp?.drawn

    private fun field() = Screen.awaitThat("the text field") { Screen.nodes().firstOrNull { it.editable } }

    private fun awaitText(text: String?) = Screen.awaitThat("\"$text\", it is \"${drawn()?.text}\"") { true.takeIf { drawn()?.text == text } }

    @Test
    fun theStampIsOffUntilItIsWantedAndIsNoEdit() {
        openDated()
        assertFalse(Screen.await("Date stamp").control().checked)
        awaitStamp(null)
        assertNull(Screen.find("Font"))

        turnOn()
        assertEquals(DateStamp("26.12.2026", StampFont.SEGMENT, orange.toUInt(), 0.04, StampCorner.BOTTOM_RIGHT), drawn())
        // the panel begins at its top, however many choices have come into it
        Screen.awaitStill()
        Screen.lookAgain()
        assertTrue(Screen.await("Date stamp").control().checked)
        awaitChosen("Digital clock")
        awaitChosen("26.12.2026")
        assertEquals(0, steps())
        assertFalse(engine.photo(id).edited)

        // the photo's settings go, the stamp stays
        set("light.exposure", 1.0)
        instrumentation.runOnMainSync { viewModel.resetAll() }
        awaitValue("light.exposure", 0.0)
        awaitStamp(StampCorner.BOTTOM_RIGHT)

        press("Date stamp")
        awaitStamp(null)
    }

    @Test
    fun theClockHasNoFormatsWithLetters() {
        openDated(halves(400)) // the month makes the stamp long, and all of it is to be in one quarter
        turnOn()
        assertNull(Screen.find("26/12/2026"))
        press("Terminal")
        press("26 DECEMBER 2026")
        awaitText("26 DECEMBER 2026")
        press("Digital clock")
        awaitText("26.12.2026")
        awaitChosen("26.12.2026")
        // the choice for the other fonts was not lost
        press("Pixel")
        awaitText("26 DECEMBER 2026")
        awaitStamp(StampCorner.BOTTOM_RIGHT)
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun theMonthIsInTheLanguageTheAppHasNow() {
        openDated(halves(400))
        turnOn()
        press("Pixel")
        press("26 DECEMBER 2026")
        awaitText("26 DECEMBER 2026")
        Language.set("tr")
        scenario!!.recreate()
        show()
        awaitText("26 ARALIK 2026")
        awaitStamp(StampCorner.BOTTOM_RIGHT)
    }

    @Test
    fun aPhotoWithoutADateSaysSo() {
        open(Section.Stamp)
        turnOn(corner = null)
        reveal("This photo doesn’t say when it was taken.") { it }
        assertNull(drawn())
        press("Today’s date")
        awaitText(LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))
        awaitStamp(StampCorner.BOTTOM_RIGHT)
        reveal("This photo doesn’t say when it was taken. The stamp has the date you chose.") { it }
    }

    @Test
    fun aTextOfOnesOwnIsDrawnWhereTheFontCanWriteIt() {
        openDated()
        turnOn()
        press("Your own text")
        field().type("26-12")
        Screen.click("OK")
        awaitText("26-12")

        press("Pixel")
        press("Change text")
        field().type("Çeşme 🌞")
        Screen.click("OK")
        awaitText("Çeşme")

        // the clock cannot write it: nothing is drawn, the reason is there, and the text is not lost
        press("Digital clock")
        reveal("Digital clock can’t write this text. Change the text or choose another font.") { it }
        awaitStamp(null)
        press("Terminal")
        awaitText("Çeşme")
        press("26.12.2026")
        awaitText("26.12.2026")
        press("Your own text")
        awaitText("Çeşme")
    }

    /** The letters get into the field, or it would seem broken; what is wrong with them is said right there. */
    @Test
    fun theClockSaysThatItHasNoLettersAndTerminalWritesThem() {
        val text = "Şile, Iğdır, İzmir, Göçük, Üçtepe"
        val warning = "Digital clock can’t write letters"
        fun awaitOk(enabled: Boolean) = Screen.awaitThat("OK, enabled: $enabled") { true.takeIf { Screen.find("OK")?.control()?.enabled == enabled } }
        fun awaitTyped() = Screen.awaitThat("what was typed, without the emoji") { true.takeIf { text in field().texts } }
        openDated()
        turnOn()
        press("Your own text")
        field().type("26-12")
        awaitOk(true)
        assertNull(Screen.find(warning))

        field().type("$text🌞")
        awaitTyped()
        Screen.await(warning)
        awaitOk(false)
        // the keyboard's button is no way around it
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        Screen.awaitStill()
        Screen.await(warning)

        Screen.click("Write with Terminal")
        Screen.awaitGone(warning)
        awaitTyped()
        awaitOk(true)
        // not before OK
        Screen.click("Cancel")
        Screen.awaitGone("Cancel")
        assertEquals("26.12.2026", drawn()?.text)
        assertEquals(StampFont.SEGMENT, stamps.of(id).style.font)

        press("Your own text")
        field().type(text)
        Screen.click("Write with Terminal")
        awaitOk(true)
        Screen.click("OK")
        awaitText(text)
        assertEquals(StampFont.TERMINAL, drawn()?.font)
        Screen.awaitThat("it on the photo") { true.takeIf { viewModel.state.value.run { !loading && image?.has(orange) == true } } }

        // the same way out for a text that was there before the clock
        press("Digital clock")
        awaitStamp(null)
        press("Change text")
        awaitTyped()
        Screen.await(warning)
        awaitOk(false)
    }

    @Test
    @SdkSuppress(minSdkVersion = 33) // before that a test cannot set the app's language
    fun theClocksWarningIsInTurkishToo() {
        Language.set("tr")
        openDated()
        Screen.click("Tarih damgası")
        awaitStamp(StampCorner.BOTTOM_RIGHT)
        press("Kendi yazım")
        field().type("Çeşme")
        Screen.await("Dijital saat harf yazamaz")
        Screen.click("Terminal ile yaz")
        Screen.awaitGone("Dijital saat harf yazamaz")
        Screen.awaitThat("the button") { Screen.find("Tamam")?.control()?.takeIf { it.enabled } }.click()
        awaitText("Çeşme")
    }

    @Test
    fun colorSizeAndCornerShowOnThePhoto() {
        openDated()
        turnOn()
        press("Green")
        awaitStamp(StampCorner.BOTTOM_RIGHT, StampColors[3])
        assertFalse(STAMP_HUE in viewModel.state.value.controls)

        press("Custom")
        Screen.awaitThat("the sliders of the color") { true.takeIf { STAMP_HUE in viewModel.state.value.controls } }
        // green as before, until the hue moves
        awaitStamp(StampCorner.BOTTOM_RIGHT, StampColors[3])
        instrumentation.runOnMainSync { viewModel.drag(STAMP_HUE, 240.0) }
        assertEquals(240.0, viewModel.state.value.controls.getValue(STAMP_HUE).value, 0.0)
        // not kept before the finger lifts
        assertFalse(stamps.of(id).style.own!!.hue == 240.0)
        instrumentation.runOnMainSync { viewModel.endDrag(STAMP_HUE) }
        assertEquals(240.0, stamps.of(id).style.own!!.hue, 0.0)
        awaitStamp(StampCorner.BOTTOM_RIGHT, stamps.of(id).style.rgb)

        press("Top left")
        awaitStamp(StampCorner.TOP_LEFT, stamps.of(id).style.rgb)

        val small = viewModel.state.value.image!!.height(stamps.of(id).style.rgb)
        instrumentation.runOnMainSync { viewModel.set(STAMP_SIZE, 12.0) }
        Screen.awaitThat("larger digits") { true.takeIf { viewModel.state.value.image!!.height(stamps.of(id).style.rgb) > small * 2 } }
        instrumentation.runOnMainSync { viewModel.reset(STAMP_SIZE) }
        Screen.awaitThat("the size of before") { true.takeIf { !viewModel.state.value.loading && viewModel.state.value.image!!.height(stamps.of(id).style.rgb) == small } }
        assertEquals(0, steps())
    }

    private fun Bitmap.height(rgb: Int) = (0 until height).count { y -> (0 until width).any { x -> getPixel(x, y).isNear(rgb) } }

    @Test
    fun theStampIsInTheZoomedPhotoButNotInTheOneBefore() {
        openDated(halves(3000, 2000))
        turnOn()
        val finger = photoIn("dated.jpg")
        repeat(2) { Screen.tap((finger.right - 30).toInt(), (finger.bottom - 30).toInt()) }
        val detail = Screen.awaitThat("the zoomed corner") { viewModel.state.value.detail?.takeIf { it.image.has(orange) } }
        assertTrue(detail.right - detail.left < 1)

        instrumentation.runOnMainSync { viewModel.compare(true) }
        val before = Screen.awaitThat("the photo before") { viewModel.state.value.before }
        assertFalse(before.image.has(orange))
        assertFalse(Screen.awaitThat("its zoomed corner") { viewModel.state.value.detailBefore }.image.has(orange))
        // what is changed has to be seen
        press("White")
        Screen.awaitThat("the end of the comparison") { true.takeIf { !viewModel.state.value.comparing } }
    }

    private fun Bitmap.has(rgb: Int) = stamped(rgb).isNotEmpty()

    @Test
    fun theFileHasTheStampAndTheSheetSaysSo() {
        openDated()
        Screen.click("Export")
        Screen.await("JPEG")
        assertNull(Screen.nodes().firstOrNull { node -> node.texts.any { "date stamp" in it } })
        Screen.back()
        turnOn()
        Screen.click("Export")
        Screen.await("The date stamp is on: “26.12.2026” will be written on the photo.")

        var asked: ExportSettings? = null
        beforeExport = {
            asked = it
            throw EditorException.Cancelled("the gallery gets nothing from this test")
        }
        Screen.awaitThat("the button") { Screen.find("Save to gallery")?.control()?.takeIf { it.enabled } }.click()
        val settings = Screen.awaitThat("the export") { asked }
        assertEquals(drawn(), settings.stamp)

        // also without any information about the photo
        val folder = File(dir, "out").apply { mkdirs() }
        val listener = object : ExportListener {
            override fun onStage(stage: ExportStage) = true
        }
        val file = engine.exportPhoto(id, settings.copy(format = ExportFormat.PNG, metadata = ExportMetadata.NONE), folder.path, listener)
        assertEquals(setOf(StampCorner.BOTTOM_RIGHT), BitmapFactory.decodeFile(file.path).stamped())
        assertNull(ExifInterface(file.path).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
    }

    @Test
    fun theStampIsThereAgainWhenThePhotoIsOpenedAgain() {
        openDated()
        turnOn()
        press("Pixel")
        press("Red")
        awaitStamp(StampCorner.BOTTOM_RIGHT, StampColors[2])
        val before = drawn()
        instrumentation.runOnMainSync { viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits, stamps) }
        show()
        assertEquals(before, drawn())
        awaitStamp(StampCorner.BOTTOM_RIGHT, StampColors[2])
        awaitChosen("Red")
    }

    @Test
    fun theCropToolShowsThePhotoWithoutIt() {
        openDated()
        turnOn()
        sections = listOf(Section.Crop)
        val whole = Screen.awaitThat("the whole photo") { viewModel.state.value.crop?.image }
        assertFalse(whole.has(orange))
        // in the corner of what is left
        sections = listOf(Section.Stamp)
        awaitStamp(StampCorner.BOTTOM_RIGHT)
    }

    /** What the app takes for writable has to be: the engine refuses the whole photo otherwise. */
    @Test
    fun theEngineCanDrawEveryLetterTheFieldLetsIn() {
        openDated()
        StampFont.entries.forEach { font ->
            font.letters.filter { it != ' ' }.chunked(40).forEach { part ->
                val text = part.joinToString("")
                val stamp = DateStamp(text, font, 0xFFFFFFu, 0.15, StampCorner.TOP_LEFT)
                engine.renderPreview(PreviewRequest(id, 60u, 40u, false, stamp = stamp)).toBitmap()
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 33) // before that a test cannot set the app's language
    fun thePanelIsInTurkishAndFitsLargeText() {
        Language.set("tr")
        openDated(textSize = 2f)
        Screen.click("Tarih damgası")
        awaitStamp(StampCorner.BOTTOM_RIGHT)
        listOf("Yazı tipi", "Dijital saat", "Terminal", "Piksel", "Metin", "Kendi yazım", "Turuncu", "Kendi rengim", "Boyut", "Köşe", "Sol üst", "Sağ alt").forEach { name ->
            assertTrue(name in reveal(name) { it }.texts)
        }
        assertEquals("26.12.2026", drawn()?.text)
    }
}
