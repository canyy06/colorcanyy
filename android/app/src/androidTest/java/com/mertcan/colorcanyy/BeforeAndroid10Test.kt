package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.fakeengine.EditorException
import java.io.File
import java.util.UUID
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

    @After
    fun removeEverything() {
        dir.deleteRecursively()
        context.contentResolver.delete(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "_data LIKE ?", arrayOf("%/$name%"))
        files().forEach { File(folder, it).delete() }
    }

    private fun allowStorage() {
        val command = "pm grant ${context.packageName} android.permission.WRITE_EXTERNAL_STORAGE"
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { while (it.read() >= 0) { /* until the command is done */ } }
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
}
