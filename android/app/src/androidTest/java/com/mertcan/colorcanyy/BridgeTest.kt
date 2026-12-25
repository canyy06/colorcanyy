package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.AlbumInfo
import com.mertcan.colorcanyy.engine.DateStamp
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportMetadata
import com.mertcan.colorcanyy.engine.ExportSettings
import com.mertcan.colorcanyy.engine.ExportStage
import com.mertcan.colorcanyy.engine.ImagePoint
import com.mertcan.colorcanyy.engine.PixelImage
import com.mertcan.colorcanyy.engine.PointSpace
import com.mertcan.colorcanyy.engine.PresetAmount
import com.mertcan.colorcanyy.engine.PresetImportResult
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.engine.RegionRequest
import com.mertcan.colorcanyy.engine.StampCorner
import com.mertcan.colorcanyy.engine.StampFont
import com.mertcan.colorcanyy.engine.engineVersion
import java.io.File
import java.time.LocalDateTime
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The engine on a real device: it loads, writes a library into the app's storage and reports errors as exceptions. */
@RunWith(AndroidJUnit4::class)
class BridgeTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "bridge-test")

    private fun open() = Editor.open(dir.path, (256L shl 20).toULong())

    @After
    fun removeLibrary() {
        dir.deleteRecursively()
    }

    @Test
    fun engineVersionIsRead() {
        assertTrue(engineVersion(), Regex("""\d+\.\d+\.\d+""").matches(engineVersion()))
    }

    @Test
    fun aLibraryCanBeClosedAndOpenedAgain() {
        open().use { it.execute(null, "album.create", """{"name": "Holiday"}""") }
        open().use { assertTrue("light.exposure" in it.execute(null, "develop.controls", "{}")) }
    }

    /** Rust's file lock is platform code: without it two editors could overwrite each other's edits. */
    @Test
    fun aLibraryThatIsAlreadyOpenIsRefused() {
        open().use { assertThrows(EditorException.LibraryInUse::class.java) { open() } }
    }

    /** The whole path on Android's file system, with the library's copy gone at the end. */
    @Test
    fun aPhotoGoesFromImportToExportAndIsDeleted() {
        val source = File(dir, "picked/holiday.png")
        source.parentFile!!.mkdirs()
        source.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val out = File(dir, "out").apply { mkdirs() }
        val listener = object : ExportListener {
            override fun onStage(stage: ExportStage) = true
        }
        open().use { editor ->
            val id = editor.importPhoto(source.path).photo.id
            val preview = editor.renderPreview(PreviewRequest(id, 32u, 32u, false))
            assertEquals((preview.width * preview.height * 4u).toInt(), preview.rgba.size)
            assertTrue(editor.thumbnail(id, 128u).rgba.isNotEmpty())
            editor.trimMemory()
            for (format in ExportFormat.values()) {
                val settings = ExportSettings(format, 90u, null, ExportMetadata.ALL, true)
                assertTrue(File(editor.exportPhoto(id, settings, out.path, listener).path).length() > 0)
            }
            editor.deletePhotos(listOf(id))
            assertTrue(editor.photos().isEmpty())
        }
        assertFalse(File(dir, "library/Originals").walk().any { it.isFile })
        assertTrue(source.exists())
    }

    /** A Kotlin exception crossing into Rust through the listener: only a device runs that path. */
    @Test
    fun aListenerThatThrowsFailsTheExportAndTheNextOneRuns() {
        val source = File(dir, "picked/holiday.png")
        source.parentFile!!.mkdirs()
        source.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val out = File(dir, "out").apply { mkdirs() }
        val settings = ExportSettings(ExportFormat.JPEG, 90u, null, ExportMetadata.ALL, true)
        open().use { editor ->
            val id = editor.importPhoto(source.path).photo.id
            val throwing = object : ExportListener {
                override fun onStage(stage: ExportStage): Boolean = throw IllegalStateException("listener")
            }
            assertThrows(EditorException.Internal::class.java) { editor.exportPhoto(id, settings, out.path, throwing) }
            assertTrue(out.list()!!.isEmpty())
            val fine = object : ExportListener {
                override fun onStage(stage: ExportStage) = true
            }
            assertTrue(File(editor.exportPhoto(id, settings, out.path, fine).path).length() > 0)
        }
    }

    @Test
    fun aDownloadCommandIsRefused() {
        open().use { editor ->
            assertThrows(EditorException.InvalidRequest::class.java) { editor.execute(null, "lens.downloadDatabase", "{}") }
        }
    }

    private fun importGray(editor: Editor): ULong {
        val source = File(dir, "picked/gray.png")
        source.parentFile!!.mkdirs()
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return editor.importPhoto(source.path).photo.id
    }

    private fun Editor.masks(photo: ULong): JSONArray = JSONObject(execute(photo, "develop.get", "{}")).getJSONArray("masks")

    private fun assertNear(expected: ImagePoint, actual: ImagePoint?) {
        assertTrue("$expected came as $actual", actual != null && abs(expected.x - actual.x) < 1e-3 && abs(expected.y - actual.y) < 1e-3)
    }

    /** The list of nullable records is what only this binding has: a null must stay in its place between two points. */
    @Test
    fun pointsGoToThePhotoAndComeBack() {
        open().use { editor ->
            val photo = importGray(editor)
            editor.execute(photo, "crop.set", """{"rect": [0.1, 0.2, 0.7, 0.9]}""")
            editor.execute(photo, "develop.set", """{"control": "optics.distortion", "value": 30}""")
            val shown = listOf(ImagePoint(0.0, 0.0), ImagePoint(0.8, 0.3), ImagePoint(-0.2, 1.2))
            val onPhoto = PointSpace.values().associateWith { editor.toPhoto(photo, shown, it) }
            for ((space, points) in onPhoto) {
                val back = editor.toScreen(photo, points, space)
                assertEquals(shown.size, back.size)
                shown.zip(back).forEach { (from, to) -> assertNear(from, to) }
            }
            // only mask points also undo the lens correction
            assertTrue(abs(onPhoto.getValue(PointSpace.MASK)[0].x - onPhoto.getValue(PointSpace.RETOUCH)[0].x) > 1e-3)

            val near = onPhoto.getValue(PointSpace.MASK)[1]
            val mixed = editor.toScreen(photo, listOf(near, ImagePoint(9.0, 9.0), near), PointSpace.MASK)
            assertEquals(3, mixed.size)
            assertNear(shown[1], mixed[0])
            assertNull(mixed[1])
            assertNear(shown[1], mixed[2])

            assertThrows(EditorException.InvalidRequest::class.java) { editor.toPhoto(photo + 1u, shown, PointSpace.MASK) }
            assertThrows(EditorException.InvalidRequest::class.java) { editor.toScreen(photo, listOf(ImagePoint(Double.NaN, 0.0)), PointSpace.MASK) }
        }
    }

    @Test
    fun aMaskIsShownInRedNamedAndTakenApart() {
        open().use { editor ->
            val photo = importGray(editor)
            val added = JSONObject(editor.execute(photo, "mask.add", """{"kind": "linear", "start": [0.5, 0.4], "end": [0.5, 0.6]}"""))
            val mask = added.getInt("activeMask")
            fun preview(overlay: UInt?) = editor.renderPreview(PreviewRequest(photo, 32u, 32u, false, maskOverlay = overlay))
            fun region(overlay: UInt?) =
                editor.renderRegion(RegionRequest(photo, 0.0, 0.0, 1.0, 1.0, 32u, 32u, maskOverlay = overlay)).image
            for (render in listOf(::preview, ::region)) {
                val (without, with) = render(null) to render(mask.toUInt())
                val last = without.rgba.size - 4
                assertTrue(with.redness(0) > without.redness(0) + 50)
                assertEquals(without.redness(last), with.redness(last))
            }

            editor.execute(photo, "mask.rename", """{"id": $mask, "name": " Gökyüzü "}""")
            assertEquals("Gökyüzü", editor.masks(photo).getJSONObject(0).getString("name"))
            assertThrows(EditorException.InvalidRequest::class.java) { editor.execute(photo, "mask.rename", """{"id": $mask, "name": " "}""") }

            editor.execute(photo, "mask.addComponent", """{"id": $mask, "op": "subtract", "kind": "radial"}""")
            assertEquals(2, editor.masks(photo).getJSONObject(0).getJSONArray("components").length())
            editor.execute(photo, "mask.component", """{"id": $mask, "component": 1, "action": "delete"}""")
            assertEquals(1, editor.masks(photo).getJSONObject(0).getJSONArray("components").length())
        }
    }

    @Test
    fun aPresetIsShownAppliedFoundAndTakenBack() {
        open().use { editor ->
            val photo = importGray(editor)
            val (warm, cool) = listOf("lc.warm-glow", "lc.cool-morning").map { id -> editor.presets().single { it.id == id } }
            assertTrue(warm.builtIn && !warm.favorite)
            fun shown(preset: PresetAmount?) = listOf(
                editor.renderPreview(PreviewRequest(photo, 32u, 32u, false, preset = preset)),
                editor.renderRegion(RegionRequest(photo, 0.0, 0.0, 1.0, 1.0, 32u, 32u, preset = preset)).image,
            )
            val strong = PresetAmount(warm.id, 150u)
            val (plain, warmed) = shown(null) to shown(strong)
            plain.zip(warmed).forEach { (without, with) -> assertTrue(with.redness(0) > without.redness(0)) }
            val thumbnail = editor.presetThumbnail(photo, warm.id, 64u)
            assertNull(editor.appliedPreset(photo))

            editor.applyPreset(photo, cool.id, 100u)
            editor.applyPreset(photo, warm.id, 150u)
            assertEquals(strong, editor.appliedPreset(photo))
            shown(null).zip(warmed).forEach { (now, before) -> assertArrayEquals(before.rgba, now.rgba) }
            assertArrayEquals(thumbnail.rgba, editor.presetThumbnail(photo, warm.id, 64u).rgba)
            assertThrows(EditorException.InvalidRequest::class.java) { editor.applyPreset(photo, warm.id, 201u) }

            editor.execute(photo, "history.previous", "{}")
            assertNull(editor.appliedPreset(photo))
            shown(null).zip(plain).forEach { (now, before) -> assertArrayEquals(before.rgba, now.rgba) }
        }
    }

    @Test
    fun anAlbumListsItsPhotosAndAnEditedPhotoItsTime() {
        open().use { editor ->
            val photo = importGray(editor)
            val id = JSONObject(editor.execute(null, "album.create", """{"name": "Ada", "ids": [$photo]}""")).getLong("id").toULong()
            editor.execute(null, "album.rename", """{"id": $id, "name": " Çeşme "}""")
            assertEquals(listOf(AlbumInfo(id, "Çeşme", 1u, photo)), editor.albums())
            assertEquals(listOf(editor.photo(photo)), editor.albumPhotos(id))

            assertNull(editor.photo(photo).editedAt)
            val before = System.currentTimeMillis() / 1000
            editor.execute(photo, "develop.set", """{"control": "light.exposure", "value": 1.0}""")
            // the engine reads the phone's time zone to store the time, and again to give it back
            assertTrue(editor.photo(photo).editedAt!!.toLong() in before..System.currentTimeMillis() / 1000)

            editor.execute(null, "album.delete", """{"id": $id}""")
            assertEquals(emptyList<AlbumInfo>(), editor.albums())
            assertThrows(EditorException.InvalidRequest::class.java) { editor.albumPhotos(id) }
            assertEquals(1, editor.photos().size)
        }
    }

    @Test
    fun aPresetFileIsImportedAndItsPresetsRenamedAndDeleted() {
        val file = File(dir, "picked/looks.lcpreset")
        file.parentFile!!.mkdirs()
        file.writeText(
            """{"format": "lightcraft.preset", "version": 1, "presets": [
            {"id": "", "name": "Akşam", "group": "Gezi", "settings": {"light": {"exposure": -0.5}}},
            {"id": "", "name": "Noiseless", "group": "Gezi", "settings": {"enhance": {"denoise": 50}}}]}""",
        )
        open().use { editor ->
            val before = editor.presets()
            val result = editor.importPresets(file.path)
            val (evening, incomplete) = result.imported
            assertEquals(listOf("Akşam", "Noiseless"), result.imported.map { it.name })
            assertEquals(listOf(incomplete.id), result.incomplete)
            assertEquals(PresetImportResult(emptyList(), 2u, emptyList()), editor.importPresets(file.path))

            editor.execute(null, "preset.favorite", """{"id": "${evening.id}", "favorite": true}""")
            editor.execute(null, "preset.rename", """{"id": "${evening.id}", "name": " Gece "}""")
            editor.execute(null, "preset.delete", """{"id": "${incomplete.id}"}""")
            assertEquals(before + evening.copy(name = "Gece", favorite = true), editor.presets())

            file.writeText("{")
            assertThrows(EditorException.Corrupt::class.java) { editor.importPresets(file.path) }
            val zip = File(dir, "picked/looks.zip").apply { writeText("PK") }
            assertThrows(EditorException.Unsupported::class.java) { editor.importPresets(zip.path) }
        }
    }

    @Test
    fun aDigitalPresetBringsItsFlashAndTheNextOneTakesItOff() {
        open().use { editor ->
            val photo = importGray(editor)
            val digital = editor.presets().filter { it.group == "Digital" }
            assertEquals(listOf("Party Flash", "Night Flash", "Pocket Digital", "Cold Sensor", "Low Light"), digital.map { it.name })
            assertTrue(digital.all { it.builtIn })
            val flashes = digital.associate { preset ->
                assertTrue(editor.presetThumbnail(photo, preset.id, 64u).rgba.isNotEmpty())
                editor.applyPreset(photo, preset.id, 100u)
                // another change makes the next preset go on top of these settings
                editor.execute(photo, "develop.set", """{"control": "light.exposure", "value": 0.1}""")
                val masks = editor.masks(photo)
                preset.name to List(masks.length()) { masks.getJSONObject(it).getString("name") }
            }
            val flash = listOf("Flash")
            assertEquals(
                mapOf("Party Flash" to flash, "Night Flash" to flash, "Pocket Digital" to listOf(), "Cold Sensor" to listOf(), "Low Light" to flash),
                flashes,
            )
        }
    }

    @Test
    fun aStampIsOnThePreviewTheRegionAndTheFile() {
        val out = File(dir, "out").apply { mkdirs() }
        val listener = object : ExportListener {
            override fun onStage(stage: ExportStage) = true
        }
        open().use { editor ->
            val photo = importGray(editor)
            for (font in StampFont.values()) {
                for (corner in StampCorner.values()) {
                    val stamp = DateStamp("2026", font, 0xFF0000u, 0.15, corner)
                    val shown = editor.renderPreview(PreviewRequest(photo, 64u, 48u, false, stamp = stamp))
                    val region = editor.renderRegion(RegionRequest(photo, 0.0, 0.0, 1.0, 1.0, 64u, 48u, stamp = stamp)).image
                    val settings = ExportSettings(ExportFormat.PNG, 90u, null, ExportMetadata.NONE, true, stamp)
                    val file = BitmapFactory.decodeFile(editor.exportPhoto(photo, settings, out.path, listener).path)
                    assertEquals(64 to 48, file.width to file.height)
                    val red = (0 until 64 * 48).filter { shown.redness(it * 4) > 60 }
                    assertTrue("$font $corner", red.isNotEmpty())
                    val atRight = corner == StampCorner.TOP_RIGHT || corner == StampCorner.BOTTOM_RIGHT
                    val atBottom = corner == StampCorner.BOTTOM_LEFT || corner == StampCorner.BOTTOM_RIGHT
                    assertEquals("$font $corner", atRight, red.maxOf { it % 64 } > 50)
                    assertEquals("$font $corner", atBottom, red.minOf { it / 64 } > 24)
                    for (i in 0 until 64 * 48) {
                        val pixel = file.getPixel(i % 64, i / 64)
                        assertTrue("$font $corner", abs(shown.redness(i * 4) - (Color.red(pixel) - Color.green(pixel))) <= 4)
                        assertTrue("$font $corner", abs(shown.redness(i * 4) - region.redness(i * 4)) <= 4)
                    }
                }
            }
            assertEquals(listOf("gray_colorcanyy.png"), out.list()!!.toList())
            val slash = DateStamp("26/12", StampFont.SEGMENT, 0xFF0000u, 0.05, StampCorner.TOP_LEFT)
            assertThrows(EditorException.InvalidRequest::class.java) { editor.renderPreview(PreviewRequest(photo, 64u, 48u, false, stamp = slash)) }
        }
    }

    @Test
    fun aPhotoSaysWhenItWasTaken() {
        val source = File(dir, "picked/dated.jpg")
        source.parentFile!!.mkdirs()
        source.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(source.path).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:07:04 12:30:05")
            saveAttributes()
        }
        open().use { editor ->
            assertNull(editor.photo(importGray(editor)).capturedAt)
            val taken = editor.importPhoto(source.path).photo.capturedAt
            assertEquals(LocalDateTime.of(2026, 7, 4, 12, 30, 5), LocalDateTime.parse(taken!!))
        }
    }

    /** How much redder than green the pixel at a byte offset is. */
    private fun PixelImage.redness(at: Int) = (rgba[at].toInt() and 0xff) - (rgba[at + 1].toInt() and 0xff)
}
