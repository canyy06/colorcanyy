package com.mertcan.colorcanyy

import android.content.Context
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.OwnColor
import com.mertcan.colorcanyy.data.STAMP_LENGTH
import com.mertcan.colorcanyy.data.Stamp
import com.mertcan.colorcanyy.data.StampColors
import com.mertcan.colorcanyy.data.StampFormat
import com.mertcan.colorcanyy.data.StampOnPhoto
import com.mertcan.colorcanyy.data.StampStore
import com.mertcan.colorcanyy.data.StampStyle
import com.mertcan.colorcanyy.data.letters
import com.mertcan.colorcanyy.data.toCaptureDate
import com.mertcan.colorcanyy.data.writable
import com.mertcan.colorcanyy.engine.StampCorner
import com.mertcan.colorcanyy.engine.StampFont
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StampTest {
    private val turkish = Locale.forLanguageTag("tr")
    private val date = LocalDateTime.of(2026, 12, 26, 14, 31, 5)
    private val on = Stamp(on = true)
    private val preferences = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("test-stamps", Context.MODE_PRIVATE)

    private fun shown(stamp: Stamp, capturedAt: LocalDateTime? = date, language: Locale = turkish) = StampOnPhoto(stamp, capturedAt, language)

    @Test
    fun theDateIsWrittenAsOldCamerasDid() {
        assertEquals(
            listOf("26.12.2026", "26 12 2026", "26.12.2026 14:31", "26/12/2026", "26 ARALIK 2026"), StampFormat.entries.map { it.write(date, turkish) },
        )
        assertEquals("26 DECEMBER 2026", StampFormat.Month.write(date, Locale.ENGLISH))
        // the capital of i has its dot in Turkish only, whatever the phone's language is
        assertEquals("4 NİSAN 2026", StampFormat.Month.write(LocalDateTime.of(2026, 4, 4, 0, 0), turkish))
        assertEquals("4 APRIL 2026", StampFormat.Month.write(LocalDateTime.of(2026, 4, 4, 0, 0), Locale.ENGLISH))
    }

    @Test
    fun aFontGetsOnlyWhatItCanWrite() {
        val monthly = on.copy(style = StampStyle(StampFont.TERMINAL, StampFormat.Month))
        assertEquals("26 ARALIK 2026", shown(monthly).text)
        // the clock has no letters: the plain date instead, and the month again with the other font
        val clock = monthly.copy(style = monthly.style.copy(font = StampFont.SEGMENT))
        assertEquals("26.12.2026", shown(clock).text)
        assertEquals("26 ARALIK 2026", shown(clock.copy(style = clock.style.copy(font = StampFont.PIXEL))).text)

        val own = monthly.copy(own = "Çeşme '26", isOwn = true)
        assertEquals("Çeşme '26", shown(own).drawn?.text)
        assertNull(shown(own.copy(style = own.style.copy(font = StampFont.SEGMENT))).drawn)
        assertNull(shown(own.copy(own = "  ")).drawn)
    }

    @Test
    fun aDateIsNeverMadeUp() {
        assertNull(shown(on, capturedAt = null).drawn)
        assertEquals("26.12.2026", shown(on.copy(date = date), capturedAt = null).text)
        // what the photo says goes first
        assertEquals("01.05.2020", shown(on.copy(date = date), LocalDateTime.of(2020, 5, 1, 9, 0)).text)
        assertNull(shown(on.copy(on = false)).drawn)
        assertEquals(date, "2026-12-26T14:31:05".toCaptureDate())
        assertNull("".toCaptureDate())
    }

    @Test
    fun whatIsTypedIsCutToWhatTheFontHas() {
        assertEquals("26.12 14:31-", "a26.12 14:31-ğ".writable(StampFont.SEGMENT))
        assertEquals("Yaz ", "Yaz 🌞日".writable(StampFont.PIXEL))
        // some keyboards send the dot of İ as a character of its own
        assertEquals("İ", "I\u0307".writable(StampFont.TERMINAL))
        assertEquals(STAMP_LENGTH, "x".repeat(100).writable(StampFont.TERMINAL).length)
        assertTrue("ĞğİıŞşÇçÖöÜü/'".all { it in StampFont.TERMINAL.letters })
    }

    @Test
    fun aColorOfOnesOwnBeginsAsTheLastOne() {
        StampColors.forEach { rgb ->
            val own = OwnColor.of(rgb).rgb
            for (shift in listOf(16, 8, 0)) assertEquals("%06X".format(rgb), ((rgb shr shift) and 255).toDouble(), ((own shr shift) and 255).toDouble(), 4.0)
        }
        val own = StampStyle(color = 0x6CC8FF).withOwnColor()
        assertNull(own.color)
        // a ready-made color in between does not take it away
        assertEquals(own, own.copy(color = 0xFFFFFF).withOwnColor())
    }

    @Test
    fun everyPhotoKeepsItsStampAndTheNextOneGetsTheStyle() {
        val store = emptyStamps()
        assertEquals(Stamp(), store.of(1uL))
        val orange = Stamp(on = true, own = "Yaz", isOwn = true, date = date)
        store.save(1uL, orange, before = Stamp())
        val white = StampStyle(StampFont.PIXEL, StampFormat.Month, StampColors.last(), size = 6.5, corner = StampCorner.TOP_LEFT)
        store.save(2uL, Stamp(on = true, style = white), before = store.of(2uL))

        // as after the app was ended
        val again = StampStore(preferences)
        assertEquals(orange, again.of(1uL))
        // off, without the words and the date of another photo
        assertEquals(Stamp(style = white), again.of(3uL))
        // a stamp that is only turned off says nothing about the next one
        again.save(1uL, orange.copy(on = false), before = orange)
        assertEquals(white, again.of(3uL).style)

        val mine = white.withOwnColor().copy(own = OwnColor(200.0, 0.0, 0.0))
        again.save(2uL, Stamp(on = true, style = mine), before = again.of(2uL))
        assertEquals(mine, StampStore(preferences).of(2uL).style)

        again.remove(listOf(1uL))
        assertEquals(Stamp(style = mine), again.of(1uL))
        assertTrue(again.of(2uL).on)
    }

    @Test
    fun whatCannotBeReadIsAsIfItWasNotThere() {
        val store = emptyStamps()
        preferences.edit { putString("1", "{\"on\":tru").putString("2", """{"on":true,"style":{"font":"GOTHIC","size":900,"color":-1,"corner":7},"date":"yesterday"}""") }
        assertEquals(Stamp(), store.of(1uL))
        val stamp = store.of(2uL)
        assertNull(stamp.date)
        assertEquals(StampStyle(color = 0xFFFFFF, size = 15.0), stamp.style)
    }

    @Test
    fun aRemovedPhotoTakesItsStampAlong() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ColorCanyyApplication
        val id = 999_999_999uL // the app's own library has no such photo
        val before = app.stamps.of(id)
        app.stamps.save(id, before.copy(on = true, own = "Yaz"), before)
        app.photosRemoved(listOf(id))
        assertFalse(app.stamps.of(id).on)
        assertEquals("", app.stamps.of(id).own)
    }
}
