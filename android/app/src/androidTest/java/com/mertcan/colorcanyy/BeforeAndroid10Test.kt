package com.mertcan.colorcanyy

import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.ui.export.ExportHost
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Until Android 9 a photo is saved as a plain file, which needs a permission, and then made known to the gallery. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(maxSdkVersion = 28)
@Suppress("DEPRECATION")
class BeforeAndroid10Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "old-gallery-test").apply { mkdirs() }
    private val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "ColorCanyy")
    private val name = "cctest" + UUID.randomUUID().toString().take(8)
    private val gallery = Gallery(context.contentResolver)
    private var opened: Editor? = null
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun removeEverything() {
        scenario?.close()
        opened?.close()
        dir.deleteRecursively()
        context.contentResolver.delete(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "_data LIKE ?", arrayOf("%/$name%"))
        files().forEach { File(folder, it).delete() }
    }

    /** What "Allow" does: Android grants both together, and opens the storage only to an app that has both. */
    private fun allowStorage() {
        for (permission in listOf("READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE")) {
            val command = "pm grant ${context.packageName} android.permission.$permission"
            val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            ParcelFileDescriptor.AutoCloseInputStream(output).use { while (it.read() >= 0) { /* until the command is done */ } }
        }
    }

    private fun photo() = File(dir, "photo.jpg").apply {
        outputStream().use { Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun save(proceed: () -> Boolean = { true }): Uri = gallery.save(photo(), "$name.jpg", "image/jpeg", proceed)

    private fun files() = folder.list().orEmpty().filter { name in it || it == ".unfinished" }.sorted()

    @Test
    fun aSavedPhotoIsInTheGalleryAndASecondOneGetsANumber() {
        allowStorage()
        val uris = listOf(save(), save())
        assertEquals(listOf("$name (1).jpg", "$name.jpg"), files())
        for (uri in uris) assertTrue(context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.contentEquals(photo().readBytes()))
    }

    @Test
    fun aCancelledSaveLeavesNothing() {
        allowStorage()
        assertThrows(EditorException.Cancelled::class.java) { save { false } }
        assertEquals(emptyList<String>(), files())
    }

    /** A file manager deletes the file only; the gallery keeps its entry and allows no second one for the same path. */
    @Test
    fun aPhotoDeletedByAFileManagerCanBeSavedAgain() {
        allowStorage()
        save()
        assertTrue(File(folder, "$name.jpg").delete())
        save()
        assertEquals(listOf("$name.jpg"), files())
    }

    /** The sheet comes back after a turn; a question that comes back behind it could be neither seen nor answered. */
    @Test
    fun theQuestionBeforeThePermissionCanBeAnsweredAfterTurningThePhone() {
        val host = EditorHost { Editor.open(dir.path, (4L shl 30).toULong()).also { opened = it } }
        val photo = runBlocking { host.call { it.importPhoto(photo().path) } }.photo
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val exporter = Exporter(scope, host, EditQueue(scope), gallery, File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) }
        val viewModel = ExportViewModel(photo.id, host, exporter)
        var shown by mutableStateOf(true)
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity { activity ->
            val refusing = object : ContextWrapper(activity) {
                override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_DENIED
            }
            activity.setContent {
                val states = rememberSaveableStateHolder()
                CompositionLocalProvider(LocalContext provides refusing) {
                    if (shown) states.SaveableStateProvider("editor") {
                        ColorCanyyTheme { ExportHost(photo, viewModel, open = true, SnackbarHostState(), onClose = {}) }
                    }
                }
            }
        }
        fun pressSave() = Screen.awaitThat("the button") { Screen.find("Save to gallery")?.control()?.takeIf { it.enabled } }.click()
        pressSave()
        Screen.await("Continue")
        scenario?.onActivity { shown = false }
        Screen.awaitGone("Continue")
        scenario?.onActivity { shown = true }
        Thread.sleep(1000) // time for the sheet, and for a question on top of it
        if (Screen.find("Continue") == null) pressSave()
        Screen.await("Continue")
    }
}
