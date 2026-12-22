package com.mertcan.colorcanyy

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.ImportFailure
import com.mertcan.colorcanyy.data.ImportSummary
import com.mertcan.colorcanyy.ui.library.sentence
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The sentences of docs/arayuz-tasarimi.md section 10. */
@RunWith(AndroidJUnit4::class)
class ImportMessagesTest {
    private fun check(language: String, added: Int, alreadyThere: Int, failed: Int, expected: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        val summary = ImportSummary(added, alreadyThere, List(failed) { ImportFailure("$it.jpg", FailureReason.Corrupt) })
        assertEquals(expected, summary.sentence(context.createConfigurationContext(configuration).resources))
    }

    @Test
    fun english() {
        check("en", 3, 0, 0, "3 photos added.")
        check("en", 1, 1, 0, "1 photo added, 1 was already in your library.")
        check("en", 3, 2, 0, "3 photos added, 2 were already in your library.")
        check("en", 3, 0, 1, "3 photos added, 1 couldn't be added.")
        check("en", 3, 2, 1, "3 photos added, 2 were already in your library, 1 couldn't be added.")
        check("en", 0, 2, 1, "No new photos added, 2 were already in your library, 1 couldn't be added.")
        check("en", 0, 0, 4, "No new photos added, 4 couldn't be added.")
        check("en", 0, 1, 0, "This photo is already in your library.")
        check("en", 0, 2, 0, "These photos are already in your library.")
    }

    @Test
    fun turkish() {
        check("tr", 3, 0, 0, "3 fotoğraf eklendi.")
        check("tr", 3, 2, 0, "3 fotoğraf eklendi, 2 fotoğraf zaten kütüphanendeydi.")
        check("tr", 3, 0, 1, "3 fotoğraf eklendi, 1 fotoğraf eklenemedi.")
        check("tr", 3, 2, 1, "3 fotoğraf eklendi, 2 fotoğraf zaten kütüphanendeydi, 1 fotoğraf eklenemedi.")
        check("tr", 0, 2, 1, "Yeni fotoğraf eklenmedi, 2 fotoğraf zaten kütüphanendeydi, 1 fotoğraf eklenemedi.")
        check("tr", 0, 0, 4, "Yeni fotoğraf eklenmedi, 4 fotoğraf eklenemedi.")
        check("tr", 0, 1, 0, "Bu fotoğraf zaten kütüphanende.")
        check("tr", 0, 2, 0, "Bu fotoğraflar zaten kütüphanende.")
    }
}
