package com.mertcan.colorcanyy

import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteFullException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.CropRect
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.ExportResult
import com.mertcan.colorcanyy.data.ExportState
import com.mertcan.colorcanyy.data.ExportStep
import com.mertcan.colorcanyy.data.ExportTarget
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.crop
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.setCrop
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportMetadata
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportedFile
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Exports into the real gallery of the test device, and takes everything out again. Before Android 10 that would need a permission. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class ExporterTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val dir = File(context.filesDir, "exporter-test")
    private val work = File(dir, "work")
    private val shared = File(context.cacheDir, "share")
    private val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** In every name, so that a test sees only its own photos in the gallery. */
    private val tag = "cctest" + UUID.randomUUID().toString().take(8)
    private val settings = ExportSettings(ExportFormat.JPEG, 90u, null, ExportMetadata.ALL)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val edits = EditQueue(scope)
    private lateinit var host: EditorHost

    /** The engine lets one editor into a library at a time. */
    private var opened: Editor? = null

    @Before
    fun createFolder() {
        dir.mkdirs()
    }

    @After
    fun removeEverything() {
        inGallery().forEach { resolver.delete(it.uri, null, null) }
        opened?.close()
        dir.deleteRecursively()
        shared.deleteRecursively()
    }

    private class Entry(val uri: Uri, val name: String, val folder: String, val pending: Boolean)

    /** Unfinished entries included. */
    private fun inGallery(): List<Entry> {
        val columns = arrayOf(MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.RELATIVE_PATH, MediaColumns.IS_PENDING)
        val rows = if (Build.VERSION.SDK_INT >= 30) {
            resolver.query(images, columns, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }, null)
        } else {
            @Suppress("DEPRECATION")
            resolver.query(MediaStore.setIncludePending(images), columns, null, null, null)
        }
        return checkNotNull(rows).use {
            generateSequence { if (it.moveToNext()) Entry(ContentUris.withAppendedId(images, it.getLong(0)), it.getString(1), it.getString(2), it.getInt(3) == 1) else null }
                .filter { entry -> tag in entry.name }.toList()
        }
    }

    private fun exporter(
        gallery: Gallery = Gallery(resolver),
        width: Int = 60,
        wrap: (EditorInterface) -> EditorInterface = { it },
    ): Pair<Exporter, ULong> {
        opened?.close()
        host = EditorHost { wrap(Editor.open(dir.path, (4L shl 30).toULong()).also { opened = it }) }
        val source = File(dir, "$tag.png")
        val bitmap = Bitmap.createBitmap(width, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val id = runBlocking { host.call { it.importPhoto(source.path) } }.photo.id
        return Exporter(scope, host, edits, gallery, work, shared) { FileProvider.getUriForFile(context, "${context.packageName}.share", it) } to id
    }

    private fun Exporter.await(condition: (ExportState) -> Boolean): ExportState = runBlocking { withTimeout(10_000) { state.first(condition) } }

    private fun Exporter.result() = (await { it is ExportState.Done } as ExportState.Done).result

    private fun Exporter.export(id: ULong, target: ExportTarget, settings: ExportSettings = this@ExporterTest.settings): ExportResult {
        assertTrue(start(id, settings, target))
        return result().also { resultShown(it) }
    }

    private fun assertNothingLeft() {
        assertEquals(emptyList<String>(), inGallery().map { it.name })
        assertFalse(work.exists())
    }

    @Test
    fun aSavedPhotoIsInTheGalleryAndASecondOneGetsANumber() {
        val (exporter, id) = exporter()
        val saved = exporter.export(id, ExportTarget.Gallery) as ExportResult.Saved
        exporter.export(id, ExportTarget.Gallery)
        val entries = inGallery()
        assertEquals(2, entries.map { it.name }.toSet().size)
        assertTrue(entries.all { it.folder == "Pictures/ColorCanyy/" && !it.pending && it.name.startsWith("${tag}_colorcanyy") && it.name.endsWith(".jpg") })
        val image = resolver.openInputStream(saved.uri).use { BitmapFactory.decodeStream(it) }
        assertEquals(60 to 40, image.width to image.height)
        assertFalse(work.exists())
    }

    /** Android numbers equal names, but gives up after 32 of them. */
    @Test
    fun oneMorePhotoOfTheSameNameAlwaysFits() {
        val (exporter, id) = exporter()
        repeat(36) { assertTrue("photo ${it + 1}", exporter.export(id, ExportTarget.Gallery) is ExportResult.Saved) }
        assertEquals(36, inGallery().map { it.name }.toSet().size)
    }

    @Test
    fun aFullPhoneIsReportedAndLeavesNothing() {
        val full = Gallery(resolver) {
            object : OutputStream() {
                override fun write(b: Int) = throw IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))
            }
        }
        val (whileCopying, id) = exporter(full)
        assertEquals(ExportResult.Failed(ExportResult.Reason.StorageFull), whileCopying.export(id, ExportTarget.Gallery))
        assertNothingLeft()

        val (inEngine, sameId) = exporter { failing(it, EditorException.StorageFull("full")) }
        assertEquals(ExportResult.Failed(ExportResult.Reason.StorageFull), inEngine.export(sameId, ExportTarget.Gallery))
        assertNothingLeft()

        // what Android 15 throws when the disk is full before the copy starts: its answers come from another app, and have no cause
        listOf(FileNotFoundException("open failed: ENOSPC (No space left on device)"), SQLiteFullException("database or disk is full (code 13 SQLITE_FULL)")).forEach { full ->
            val (inGallery, photo) = exporter(Gallery(resolver) { throw full })
            assertEquals("$full", ExportResult.Failed(ExportResult.Reason.StorageFull), inGallery.export(photo, ExportTarget.Gallery))
            assertNothingLeft()
        }
    }

    /** What the app suggests then has to work. */
    @Test
    fun aPhotoTooWideForWebpFitsWhenItIsSmallerOrAJpeg() {
        val (exporter, id) = exporter(width = 16_400)
        val webp = settings.copy(format = ExportFormat.WEBP)
        assertEquals(ExportResult.Failed(ExportResult.Reason.TooLarge), exporter.export(id, ExportTarget.Share, webp))
        assertNothingLeft()
        val smaller = exporter.export(id, ExportTarget.Share, webp.copy(longEdge = 4096u))
        assertTrue("$smaller", smaller is ExportResult.ReadyToShare)
        val jpeg = exporter.export(id, ExportTarget.Share)
        assertTrue("$jpeg", jpeg is ExportResult.ReadyToShare)
    }

    @Test
    fun tooLittleMemoryAndUnknownErrorsAreToldApart() {
        val (memory, id) = exporter { failing(it, EditorException.OutOfMemory("too large")) }
        assertEquals(ExportResult.Failed(ExportResult.Reason.OutOfMemory), memory.export(id, ExportTarget.Share))
        val (other, sameId) = exporter { failing(it, EditorException.Internal("bug")) }
        assertEquals(ExportResult.Failed(ExportResult.Reason.Other), other.export(sameId, ExportTarget.Share))
        assertNothingLeft()
    }

    private fun failing(editor: EditorInterface, error: EditorException) = object : EditorInterface by editor {
        override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile = throw error
    }

    /** The engine is deaf to the cancel until its next stage: a new export has to wait that long. */
    @Test
    fun aCancelledExportKeepsNothingAndBlocksTheNextUntilItEnds() {
        val rendering = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val (exporter, id) = exporter {
            object : EditorInterface by it {
                override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile {
                    rendering.countDown()
                    finish.await()
                    return it.exportPhoto(photoId, settings, outputDir, listener)
                }
            }
        }
        exporter.start(id, settings, ExportTarget.Gallery)
        rendering.await()
        assertFalse(exporter.start(id, settings, ExportTarget.Share))
        exporter.cancel(id)
        assertEquals(ExportState.Cancelling, exporter.state.value)
        assertFalse(exporter.start(id, settings, ExportTarget.Share))
        finish.countDown()
        exporter.await { it == ExportState.Idle }
        assertNothingLeft()
        assertTrue(exporter.export(id, ExportTarget.Gallery) is ExportResult.Saved)
    }

    /** Cancelled while the finished file is on its way into the gallery. */
    @Test
    fun cancellingWhileSavingTakesTheEntryBack() {
        lateinit var exporter: Exporter
        var photo = 0uL
        val gallery = Gallery(resolver) { uri ->
            val real = checkNotNull(resolver.openOutputStream(uri))
            object : OutputStream() {
                override fun write(b: Int) = real.write(b)
                override fun write(b: ByteArray, off: Int, len: Int) {
                    real.write(b, off, len)
                    assertEquals(ExportState.Running(photo, ExportStep.Saving), exporter.state.value)
                    exporter.cancel(photo)
                }
                override fun close() = real.close()
            }
        }
        val made = exporter(gallery)
        exporter = made.first
        photo = made.second
        exporter.start(photo, settings, ExportTarget.Gallery)
        exporter.await { it == ExportState.Idle }
        assertNothingLeft()
    }

    @Test
    fun onlyTheLatestSharedPhotoIsKept() {
        val (exporter, id) = exporter()
        exporter.export(id, ExportTarget.Share)
        settings.format = ExportFormat.PNG
        val second = exporter.export(id, ExportTarget.Share) as ExportResult.ReadyToShare
        assertEquals(listOf("${tag}_colorcanyy.png"), shared.list()?.toList())
        assertEquals("image/png", resolver.getType(second.uri))
        assertEquals(60, resolver.openInputStream(second.uri).use { BitmapFactory.decodeStream(it) }.width)
        assertNothingLeft()
    }

    /** What a process that was killed while saving leaves: an entry nobody else sees. */
    @Test
    fun unfinishedEntriesAreRemovedAndFinishedOnesStay() {
        val (exporter, id) = exporter()
        exporter.export(id, ExportTarget.Gallery)
        val values = ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, "$tag-killed.jpg")
            put(MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaColumns.RELATIVE_PATH, "Pictures/ColorCanyy")
            put(MediaColumns.IS_PENDING, 1)
        }
        checkNotNull(resolver.insert(images, values))
        assertEquals(2, inGallery().size)
        Gallery(resolver).removeUnfinished()
        assertEquals(listOf("${tag}_colorcanyy.jpg"), inGallery().map { it.name })
    }

    @Test
    fun otherAppsGetNothingButTheShareFolder() {
        val provider = checkNotNull(context.packageManager.resolveContentProvider("${context.packageName}.share", 0))
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
        for (outside in listOf(File(context.filesDir, "a.jpg"), File(context.cacheDir, "export/a.jpg"), File(shared, "../a.jpg"))) {
            assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(context, "${context.packageName}.share", outside) }
        }
        @Suppress("DEPRECATION")
        val asked = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse("storage access is only for Android 9 and earlier", "android.permission.WRITE_EXTERNAL_STORAGE" in asked)
    }

    /** Export is pressed as soon as the slider is let go: the photo in the gallery has what the screen shows. */
    @Test
    fun anExportHasTheEditMadeJustBeforeIt() {
        val (exporter, id) = exporter {
            object : EditorInterface by it {
                override fun execute(photoId: ULong?, command: String, paramsJson: String): String {
                    if (command == "develop.set") Thread.sleep(300) // a phone that is busy
                    return it.execute(photoId, command, paramsJson)
                }
            }
        }
        for (target in ExportTarget.entries) {
            val viewModel = editorViewModel(id)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.drag("color.saturation", -50.0)
                viewModel.drag("color.saturation", -100.0)
                viewModel.endDrag("color.saturation")
                assertTrue(exporter.start(id, settings, target))
            }
            val uri = when (val result = exporter.result().also { exporter.resultShown(it) }) {
                is ExportResult.Saved -> result.uri
                is ExportResult.ReadyToShare -> result.uri
                is ExportResult.Failed -> throw AssertionError("$result")
            }
            val color = resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }.getPixel(30, 20)
            assertEquals("$target: a photo without colors, it has ${Integer.toHexString(color)}", Color.red(color).toDouble(), Color.blue(color).toDouble(), 12.0)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.reset("color.saturation") }
            runBlocking { edits.awaitEarlier() }
        }
    }

    /** A render cannot be stopped, so one that nobody wants any more would only keep the next one waiting. */
    @Test
    fun anExportCancelledWhileItWaitsForTheEditsIsNotStarted() {
        var exports = 0
        val (exporter, id) = exporter {
            object : EditorInterface by it {
                override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile {
                    exports++
                    return it.exportPhoto(photoId, settings, outputDir, listener)
                }
            }
        }
        val edit = CompletableDeferred<Unit>()
        edits.add { edit.await() }
        assertTrue(exporter.start(id, settings, ExportTarget.Gallery))
        exporter.cancel(id)
        edit.complete(Unit)
        exporter.await { it == ExportState.Idle }
        assertEquals(0, exports)
        assertNothingLeft()
        assertTrue(exporter.export(id, ExportTarget.Gallery) is ExportResult.Saved)
    }

    private val left = Crop(CropRect(0.0, 0.0, 0.5, 1.0))

    /** A crop makes the photo smaller, so another size can fit. */
    @Test
    fun theLargestSizeIsAskedForWithTheCropMadeJustBefore() = runBlocking {
        var width = 0u
        val (exporter, id) = exporter {
            object : EditorInterface by it {
                override fun maxExportLongEdge(photoId: ULong): UInt? {
                    width = it.renderPreview(PreviewRequest(photoId, 60u, 40u, false)).width
                    return 12u
                }
            }
        }
        edits.add {
            delay(300)
            host.call { it.setCrop(id, left, CropEdit.Frame) }
        }
        assertEquals(12, exporter.maxLongEdge(id))
        assertEquals(30u, width)
    }

    /** The Crop tool takes the crop away for a moment to show the whole photo: an export must never have that. */
    @Test
    fun whatChangesAfterTheExportHasBegunIsNotInTheFile() {
        val (exporter, id) = exporter {
            object : EditorInterface by it {
                override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile {
                    edits.add { host.call { editor -> editor.setCrop(photoId, left, CropEdit.Frame) } }
                    Thread.sleep(300)
                    return it.exportPhoto(photoId, settings, outputDir, listener)
                }
            }
        }
        val saved = exporter.export(id, ExportTarget.Gallery) as ExportResult.Saved
        assertEquals(60, resolver.openInputStream(saved.uri).use { BitmapFactory.decodeStream(it) }.width)
        runBlocking { edits.awaitEarlier() }
        assertEquals(left, opened!!.crop(id))
    }

    private fun editorViewModel(id: ULong): EditorViewModel {
        var viewModel: EditorViewModel? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel = EditorViewModel(id, host, Thumbnails(host, edits), edits, emptyStamps()).also { it.fit(60, 40) } }
        Screen.awaitThat("the photo") { true.takeIf { viewModel!!.state.value.controls.isNotEmpty() } }
        return viewModel!!
    }
}
