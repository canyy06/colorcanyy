package com.mertcan.colorcanyy

import android.app.Instrumentation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StartupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** The app was killed while it exported, imported or shared: a new process finds the files and removes them. */
    @Test
    fun whatAKilledProcessLeftInTheCacheIsRemoved() {
        val left = listOf("export/.export.part", "import/1/holiday.jpg", "share/holiday_colorcanyy.jpg").map { File(context.cacheDir, it) }
        left.forEach {
            it.parentFile?.mkdirs()
            it.writeText("half a photo")
        }
        val app = Instrumentation.newApplication(ColorCanyyApplication::class.java, context) as ColorCanyyApplication
        try {
            runBlocking { app.editor.call { (it as Editor).close() } }
        } catch (_: EditorException.LibraryInUse) {
            // another test shows the app itself, which has the library open; the files go before that is found out
        }
        assertEquals(emptyList<File>(), left.filter { it.exists() })
    }
}
