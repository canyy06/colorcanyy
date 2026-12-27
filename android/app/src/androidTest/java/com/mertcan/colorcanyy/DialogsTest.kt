package com.mertcan.colorcanyy

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.PresetInfo
import com.mertcan.colorcanyy.ui.editor.DeletePresetDialog
import com.mertcan.colorcanyy.ui.library.DeleteAlbumDialog
import com.mertcan.colorcanyy.ui.library.MessageDialog
import com.mertcan.colorcanyy.ui.library.RemoveDialog
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test

/** On a turned phone with Android's largest text, where a dialog has hardly any room. Android gives that text to the dialog's own window. */
class DialogsTest {
    private val long = "Summer holiday in Rome, Florence and Venice with the whole family, by the sea and in the evening sun".take(100)

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    @After
    fun restore() {
        shell("settings put system font_scale 1.0")
        Language.set(null)
    }

    /** The [button] is in sight, and the rest of the text can be scrolled to. */
    private fun assertUsable(button: String, dialog: @Composable () -> Unit) {
        Language.set("en")
        shell("settings put system font_scale 2.0")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Screen.turned {
                Screen.awaitThat("large text on a turned phone") {
                    var is2 = false
                    scenario.onActivity { it.resources.run { is2 = configuration.fontScale == 2f && displayMetrics.widthPixels > displayMetrics.heightPixels } }
                    // Android can drop the turn while the size of the text changes
                    true.takeIf { is2 } ?: null.also { InstrumentationRegistry.getInstrumentation().uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90) }
                }
                scenario.onActivity { it.setContent { ColorCanyyTheme { dialog() } } }
                Screen.await(button)
                Screen.awaitStill()
                assertTrue("the text scrolls", Screen.scroll(forward = true))
                Screen.awaitStill()
                Screen.await(button)
            }
        }
    }

    @Test
    fun aPresetWithALongNameCanBeDeleted() = assertUsable("Delete") { DeletePresetDialog(PresetInfo("a", long, "", favorite = false, builtIn = false), {}, {}) }

    @Test
    fun whatBecomesOfTheAlbumsPhotosCanBeRead() = assertUsable("Delete album") { DeleteAlbumDialog(long, {}, {}) }

    @Test
    fun thatARemovalIsForGoodCanBeRead() = assertUsable("Remove") { RemoveDialog(3, {}, {}) }

    @Test
    fun aLongMessageCanBeRead() = assertUsable("Close") { MessageDialog("$long\n\n$long\n\n$long", {}) }
}
