package com.mertcan.colorcanyy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.data.PresetImporter
import com.mertcan.colorcanyy.data.PresetPictures
import com.mertcan.colorcanyy.data.StampStore
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.sliders
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportedFile
import com.mertcan.colorcanyy.engine.PresetAmount
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.engine.RegionImage
import com.mertcan.colorcanyy.engine.RegionRequest
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.PresetsViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After

/** With what runs [beforeFile], a picked one, is opened. */
fun presetImporterOf(host: EditorHost, beforeFile: (Uri) -> Unit = {}): PresetImporter {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val picked = PickedFiles(context.contentResolver, File(context.cacheDir, "preset-test"), read = { uri -> beforeFile(uri).let { context.contentResolver.openInputStream(uri) } })
    return PresetImporter(picked, host, CoroutineScope(SupervisorJob() + Dispatchers.Default))
}

/** No photo of an earlier test has a stamp in it: they all have the same numbers. */
fun emptyStamps() = StampStore(
    InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("test-stamps", Context.MODE_PRIVATE).apply { edit { clear() } },
)

/** The presets as the app has them, on the photo with this [id]. */
fun presetsOf(id: ULong, host: EditorHost, edits: EditQueue, importer: PresetImporter = presetImporterOf(host)) =
    PresetsViewModel(id, host, edits, PresetPictures(host, edits), importer)

/** The editing screen on a photo in the real engine. */
abstract class EditorOnScreen {
    protected val instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val context = instrumentation.targetContext
    protected val dir = File(context.filesDir, "photo-tools-test").apply {
        deleteRecursively()
        mkdirs()
    }
    protected val engine = Editor.open(dir.path, (4L shl 30).toULong())
    /** Runs before a part of a photo is rendered. */
    @Volatile
    protected var beforeRegion: () -> Unit = {}
    protected val regions = CopyOnWriteArrayList<RegionRequest>()

    /** What the engine does while something else needs its memory. */
    @Volatile
    protected var short = false

    /** Runs before a preview is rendered. */
    @Volatile
    protected var beforePreview: (PreviewRequest) -> Unit = {}

    /** Runs before the engine gets a command, to make it fail. */
    @Volatile
    protected var beforeCommand: (String) -> Unit = {}

    /** Runs once the engine is done with a command, to make it fail then. */
    @Volatile
    protected var afterCommand: (String) -> Unit = {}

    /** Runs before the picture of a preset is made. */
    @Volatile
    protected var beforePicture: (String) -> Unit = {}

    /** Runs before a picked file is opened. */
    @Volatile
    protected var beforeFile: (Uri) -> Unit = {}

    /** Runs before a preset is put on a photo, to make it fail or wait. */
    @Volatile
    protected var beforePreset: (PresetAmount) -> Unit = {}

    /** Those the engine got. */
    protected val applied = CopyOnWriteArrayList<PresetAmount>()

    /** Holds an export until it is counted down. */
    @Volatile
    protected var exportGoesOn: CountDownLatch? = null
    protected var beforeExport: (ExportSettings) -> Unit = {}
    protected val host = EditorHost {
        object : EditorInterface by engine {
            override fun renderRegion(request: RegionRequest): RegionImage {
                regions += request
                beforeRegion()
                return engine.renderRegion(request).let { if (short) it.copy(reduced = true) else it }
            }

            override fun execute(photoId: ULong?, command: String, paramsJson: String) =
                beforeCommand(command).let { engine.execute(photoId, command, paramsJson) }.also { afterCommand(command) }

            override fun presetThumbnail(photoId: ULong, presetId: String, longEdge: UInt) = beforePicture(presetId).let { engine.presetThumbnail(photoId, presetId, longEdge) }

            override fun applyPreset(photoId: ULong, presetId: String, amount: UInt) {
                applied += PresetAmount(presetId, amount)
                beforePreset(applied.last())
                engine.applyPreset(photoId, presetId, amount)
            }

            override fun renderPreview(request: PreviewRequest) = beforePreview(request).let { engine.renderPreview(request) }

            override fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile {
                exportGoesOn?.await()
                beforeExport(settings)
                return engine.exportPhoto(photoId, settings, outputDir, listener)
            }
        }
    }
    protected val density = context.resources.displayMetrics.density
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    protected val edits = EditQueue(scope)
    protected val stamps = emptyStamps()
    protected var scenario: ActivityScenario<MainActivity>? = null
    protected var sections by mutableStateOf(emptyList<Section>())
    protected var id = 0uL
    protected var left = false
    protected lateinit var viewModel: EditorViewModel
    protected lateinit var presets: PresetsViewModel
    protected val importer by lazy { presetImporterOf(host) { beforeFile(it) } }
    protected val exporter by lazy { Exporter(scope, host, edits, Gallery(context.contentResolver), File(dir, "work"), File(dir, "shared")) { Uri.fromFile(it) } }

    @After
    fun close() {
        scenario?.close()
        engine.close()
        dir.deleteRecursively()
    }

    /** Left half warm, right half cold, neither far from grey. */
    protected fun halves(width: Int = 300, height: Int = 200) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.rgb(150, 130, 112))
        for (x in width / 2 until width) for (y in 0 until height) setPixel(x, y, Color.rgb(112, 130, 150))
    }

    /** With [thumbnail] the photo is known from the library, and this does not wait until it is open. */
    protected fun open(section: Section, photo: Bitmap = halves(), textSize: Float = 1f, thumbnail: Boolean = false, prepare: () -> Unit = {}) {
        val source = File(dir, "photo.png")
        source.outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        open(section, source, textSize, thumbnail, prepare)
    }

    protected fun openRaw(section: Section, photo: ByteArray, prepare: () -> Unit = {}) = open(section, File(dir, "photo.dng").apply { writeBytes(photo) }, prepare = prepare)

    protected fun open(section: Section, source: File, textSize: Float = 1f, thumbnail: Boolean = false, prepare: () -> Unit) {
        sections = listOf(section)
        id = runBlocking { host.call { it.importPhoto(source.path) } }.photo.id
        prepare()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        val thumbnails = Thumbnails(host, edits)
        if (thumbnail) runBlocking { thumbnails.load(engine.photo(id)) }
        viewModel = EditorViewModel(id, host, thumbnails, edits, stamps)
        presets = presetsOf(id, host, edits, importer)
        show(textSize, opened = !thumbnail)
    }

    protected fun show(textSize: Float = 1f, opened: Boolean = true) {
        val exports = ExportViewModel(id, exporter)
        scenario!!.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
                    ColorCanyyTheme { EditorScreen(viewModel, exports, presets, sections, onSections = { sections = it }, onBack = { left = true }) }
                }
            }
        }
        // it asks for the photo once it has been drawn: a button pressed before belongs to the last one
        if (opened) Screen.awaitThat("the photo") { true.takeIf { viewModel.state.value.opened } }
    }

    protected fun value(control: String) = engine.sliders(id).getValue(control).value
    protected fun steps() = (engine.history(id).labels.size - 1).coerceAtLeast(0)

    protected fun awaitValue(control: String, value: Double) =
        Screen.awaitThat("$control at $value, it is at ${value(control)}") { true.takeIf { value(control) == value && viewModel.state.value.controls[control]?.value == value } }

    protected fun set(control: String, value: Double) {
        instrumentation.runOnMainSync { viewModel.set(control, value) }
        awaitValue(control, value)
    }

    /** The button named [name] once it can be pressed, or cannot. */
    protected fun awaitButton(name: String, enabled: Boolean = true) =
        Screen.awaitThat("$name, enabled: $enabled, ${engine.history(id)}") { Screen.find(name)?.control()?.takeIf { it.enabled == enabled } }

    /** Where the photo is on the screen: as large as fits, in the middle of what [name] covers. */
    protected fun photoIn(name: String): android.graphics.RectF {
        Screen.await(name)
        Screen.awaitStill()
        val area = Screen.await(name).bounds
        val image = viewModel.state.value.image!!
        val scale = minOf(area.width().toFloat() / image.width, area.height().toFloat() / image.height)
        val (width, height) = image.width * scale to image.height * scale
        return android.graphics.RectF(0f, 0f, width, height).apply { offset(area.exactCenterX() - width / 2, area.exactCenterY() - height / 2) }
    }
}
