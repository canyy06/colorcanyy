package com.mertcan.colorcanyy

import android.net.Uri
import android.system.ErrnoException
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.IMPORTED_GROUP
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.data.PresetImporter
import com.mertcan.colorcanyy.data.presetFileName
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** One preset in the app's own format. [settings] is what it changes. */
fun presetFile(name: String, settings: String = """{"light":{"exposure":0.7}}""", group: String = "") =
    """[{"id":"","name":"$name","group":"$group","settings":$settings}]"""

/** Asks for a color profile that only another app has. */
const val OTHER_PROFILE = """{"light":{"contrast":12.0},"profile":{"id":"lut:mine"}}"""

@RunWith(AndroidJUnit4::class)
class PresetImporterTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "preset-importer-test")
    private val cache = File(dir, "cache")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val engine by lazy { Editor.open(dir.path, (4L shl 30).toULong()) }

    @Before
    fun createFolders() {
        cache.mkdirs()
    }

    @After
    fun removeFolders() {
        engine.close()
        dir.deleteRecursively()
    }

    private fun importer(read: (Uri) -> InputStream? = context.contentResolver::openInputStream, write: (File) -> OutputStream = ::FileOutputStream, wrap: (EditorInterface) -> EditorInterface = { it }) =
        PresetImporter(PickedFiles(context.contentResolver, cache, read, write), EditorHost { wrap(engine) }, scope)

    private fun file(name: String, content: String) = Uri.fromFile(File(dir, name).apply { writeText(content) })

    private fun assertNothingCached() = assertEquals(emptyList<File>(), cache.listFiles().orEmpty().toList())

    @Test
    fun eachFileIsReportedAndNoCopyIsLeft() = runBlocking {
        val summary = importer().import(
            listOf(
                file("My looks.lcpreset", presetFile("Warm")),
                file("again.LCPRESET", presetFile("Warm")),
                file("other.lcpreset", presetFile("Film stock", OTHER_PROFILE, group = "From a friend")),
                file("damaged.lcpreset", "[{"),
                file("photo.jpg", "not a preset"),
                Uri.fromFile(File(dir, "gone.xmp")),
            ),
        )
        assertEquals(listOf("Warm" to IMPORTED_GROUP, "Film stock" to "From a friend"), summary.added.map { it.name to it.group })
        assertEquals(1, summary.alreadyThere)
        assertEquals(listOf("Film stock"), summary.incomplete.map { it.name })
        assertEquals(
            listOf("damaged.lcpreset" to FailureReason.Corrupt, "photo.jpg" to FailureReason.Unsupported, "gone.xmp" to FailureReason.SourceUnavailable),
            summary.failures.map { it.fileName to it.reason },
        )
        assertFalse(summary.notSaved)
        assertEquals(summary.added, engine.presets().filter { !it.builtIn })
        assertNothingCached()
    }

    /** A preset without a name of its own gets the one of the picked file. */
    @Test
    fun aPresetCanBeCalledAsItsFile() = runBlocking {
        assertEquals(listOf("Yaz akşamı"), importer().import(listOf(file("Yaz akşamı.lcpreset", presetFile("")))).added.map { it.name })
    }

    /** Neither is a file of another kind opened, nor one that never ends copied to its end. */
    @Test
    fun aWrongFileIsNotCopied() = runBlocking {
        val opened = mutableListOf<String?>()
        var copied = 0L
        val endless = object : InputStream() {
            override fun read() = 0
            override fun read(b: ByteArray, off: Int, len: Int) = len
        }
        val importer = importer(
            read = { uri -> endless.also { opened += uri.lastPathSegment } },
            write = { file ->
                object : FileOutputStream(file) {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        copied += len
                    }
                }
            },
        )
        val summary = importer.import(listOf(file("film.mp4", ""), file("film.xmp", "")))
        assertEquals(listOf(FailureReason.Unsupported, FailureReason.TooLarge), summary.failures.map { it.reason })
        assertEquals(listOf<String?>("film.xmp"), opened)
        assertTrue("$copied", copied in 1..(64L shl 20))
        assertNothingCached()
    }

    @Test
    fun aFullDiskEndsTheImport() = runBlocking {
        val importer = importer(write = { file ->
            object : FileOutputStream(file) {
                override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("write", ErrnoException("write", OsConstants.ENOSPC))
            }
        })
        val summary = importer.import(listOf(file("a.lcpreset", presetFile("A")), file("b.lcpreset", presetFile("B"))))
        assertEquals(List(2) { FailureReason.StorageFull }, summary.failures.map { it.reason })
        assertNothingCached()
    }

    /** They are in the list then, which has to be told as well. */
    @Test
    fun whatIsNotOnDiskIsCountedToo() = runBlocking {
        val importer = importer { engine ->
            object : EditorInterface by engine {
                override fun importPresets(path: String) = engine.importPresets(path).also { if ("a." in path) throw EditorException.NotSaved("full") }
            }
        }
        val summary = importer.import(listOf(file("a.lcpreset", presetFile("A")), file("b.lcpreset", presetFile("B"))))
        assertEquals(listOf("A", "B"), summary.added.map { it.name })
        assertTrue(summary.notSaved)
        assertTrue(summary.failures.isEmpty())
        assertNothingCached()
    }

    @Test
    fun onlyPresetFilesGetANameAndItIsSafe() {
        assertEquals("b.xmp", presetFileName("../a/b.XMP"))
        assertEquals("a.b.lcpreset", presetFileName("a..b.lcpreset"))
        for (other in listOf(null, "", "xmp", ".xmp", "a.jpg", "a.lcpreset.zip")) assertEquals(null, presetFileName(other))
        assertTrue(presetFileName("ğ".repeat(300) + ".lcpreset")!!.toByteArray().size <= 255)
    }
}
