package com.mertcan.colorcanyy

import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.ImportFailure
import com.mertcan.colorcanyy.data.ImportSummary
import com.mertcan.colorcanyy.ui.library.Notice
import com.mertcan.colorcanyy.ui.library.NoticeHost
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoticeTest {
    private val snackbars = SnackbarHostState()
    private var onScreen by mutableStateOf(true)
    private var notice by mutableStateOf<Notice?>(Notice.Imported(ImportSummary(2, 0, listOf(ImportFailure("a.jpg", FailureReason.Corrupt)))))
    private var timesShown by mutableIntStateOf(0)
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun showImportResult() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity {
            it.setContent {
                ColorCanyyTheme {
                    val saved = rememberSaveableStateHolder() // what Android gives back to a restored screen
                    if (onScreen) saved.SaveableStateProvider("library") { NoticeHost(notice, snackbars, onShown = { timesShown++ }) }
                }
            }
        }
        waitFor("the snackbar") { snackbars.currentSnackbarData != null }
    }

    @After
    fun close() = scenario.close()

    /** Opening a photo while the message is up: it must not be there again on the way back. */
    @Test
    fun leavingTheScreenUsesTheMessageUp() {
        scenario.onActivity { onScreen = false }
        waitFor("the message to count as shown") { timesShown == 1 }
    }

    /** Details needs the import result after the snackbar is gone. */
    @Test
    fun detailsKeepsTheResult() {
        scenario.onActivity { snackbars.currentSnackbarData?.performAction() }
        waitFor("the snackbar to go") { snackbars.currentSnackbarData == null }
        Thread.sleep(300) // time for a wrong call to arrive
        scenario.onActivity { assertEquals(0, timesShown) }
    }

    /** Android ended the app while the list was open; the import result is gone with it. */
    @Test
    fun theNextImportDoesNotOpenAnOldList() {
        scenario.onActivity { snackbars.currentSnackbarData?.performAction() }
        Screen.await("a.jpg")
        scenario.onActivity { onScreen = false }
        Screen.awaitGone("a.jpg")
        scenario.onActivity {
            notice = null
            onScreen = true
        }
        Thread.sleep(300) // the restored screen is drawn long before anybody can import again
        scenario.onActivity { notice = Notice.Imported(ImportSummary(1, 0, emptyList())) }
        waitFor("the message about the new import") { snackbars.currentSnackbarData?.visuals?.message == "1 photo added." }
    }

    /** A cloud photo while offline, say: nothing the user has to answer to. */
    @Test
    fun aPassingFailureOfOnePhotoIsNoDialog() {
        scenario.onActivity { notice = Notice.Imported(ImportSummary(0, 0, listOf(ImportFailure("a.jpg", FailureReason.SourceUnavailable)))) }
        waitFor("the message") { snackbars.currentSnackbarData?.visuals?.message == "The photo couldn't be copied from the gallery." }
    }

    /** One of several came without its retouched spots and masks: the list says which. */
    @Test
    fun aPhotoWithoutItsMarksIsNamed() {
        scenario.onActivity { notice = Notice.Imported(ImportSummary(2, 0, emptyList(), listOf("b.dng"))) }
        waitFor("the message") { snackbars.currentSnackbarData?.visuals?.message?.startsWith("2 photos added. 1 photo had too many") == true }
        scenario.onActivity { snackbars.currentSnackbarData?.performAction() }
        Screen.await("b.dng")
        Screen.await("Added without its retouched spots and masks, because there were too many. The original file hasn't changed.")
        assertNull("nothing failed", Screen.find("Photos that couldn't be added"))
        // of a single photo everything is in the message
        scenario.onActivity { notice = Notice.Imported(ImportSummary(1, 0, emptyList(), listOf("b.dng"))) }
        Screen.awaitGone("b.dng")
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        var met = false
        while (!met && System.currentTimeMillis() < end) {
            scenario.onActivity { met = condition() }
            if (!met) Thread.sleep(20)
        }
        assertTrue("waited for $what", met)
    }
}
