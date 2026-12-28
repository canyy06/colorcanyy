package com.mertcan.colorcanyy

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.PresetInfo
import com.mertcan.colorcanyy.engine.StampFont
import com.mertcan.colorcanyy.ui.editor.DeletePresetDialog
import com.mertcan.colorcanyy.ui.editor.StampTextDialog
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

    /** By the button that has to be in sight. */
    private val dialogs: Map<String, @Composable () -> Unit> = mapOf(
        "Delete" to { DeletePresetDialog(PresetInfo("a", long, "", favorite = false, builtIn = false), {}, {}) },
        "Delete album" to { DeleteAlbumDialog(long, {}, {}) },
        "Remove" to { RemoveDialog(3, {}, {}) },
        "OK" to { StampTextDialog("Çeşme", StampFont.SEGMENT, { _, _ -> }, {}) },
        "Close" to { MessageDialog("$long\n\n$long\n\n$long", {}) },
    )

    @Test
    fun theButtonsStayInSightAndTheTextScrolls() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        Language.set("en")
        shell("settings put system font_scale 2.0")
        // one after the other: Android can drop a turn that comes while the size of the text changes
        Screen.awaitThat("large text") { true.takeIf { instrumentation.targetContext.applicationContext.resources.configuration.fontScale == 2f } }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Screen.turned {
                Screen.awaitThat("a turned phone with large text") {
                    var isReady = false
                    scenario.onActivity {
                        it.resources.run { isReady = configuration.fontScale == 2f && displayMetrics.widthPixels > displayMetrics.heightPixels }
                    }
                    true.takeIf { isReady } ?: null.also { instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90) }
                }
                for ((button, dialog) in dialogs) {
                    scenario.onActivity { it.setContent { ColorCanyyTheme { dialog() } } }
                    Screen.await(button)
                    Screen.awaitStill()
                    assertTrue("the text above \"$button\" scrolls", Screen.scroll(forward = true))
                    Screen.awaitStill()
                    Screen.await(button)
                }
            }
        }
    }
}
