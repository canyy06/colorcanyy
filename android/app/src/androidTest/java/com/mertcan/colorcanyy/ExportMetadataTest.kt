package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.ExportListener
import com.mertcan.colorcanyy.engine.ExportStage
import com.mertcan.colorcanyy.ui.export.ExportChoice
import com.mertcan.colorcanyy.ui.export.ExportSizes
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the privacy switches of the export sheet leave in the file. The photos carry what phones and photo apps write; the exports
 * are read with Android's own parser, and searched for the words as well. Android writes Exif into PNG and WebP since version 11.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 30)
class ExportMetadataTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "metadata-test").apply {
        deleteRecursively()
        mkdirs()
    }
    private val out = File(dir, "out").apply { mkdirs() }
    private val listener = object : ExportListener {
        override fun onStage(stage: ExportStage) = true
    }

    @After
    fun removeFolder() {
        dir.deleteRecursively()
    }

    private val camera = mapOf(
        ExifInterface.TAG_MAKE to "Qzxmake",
        ExifInterface.TAG_MODEL to "Qzxmodel",
        ExifInterface.TAG_F_NUMBER to "1.8",
        ExifInterface.TAG_EXPOSURE_TIME to "0.01",
        ExifInterface.TAG_FOCAL_LENGTH to "50/10",
        ExifInterface.TAG_ISO_SPEED_RATINGS to "200",
    )
    private val position = mapOf(
        ExifInterface.TAG_GPS_LATITUDE to "41/1,1/1,0/1",
        ExifInterface.TAG_GPS_LATITUDE_REF to "N",
        ExifInterface.TAG_GPS_LONGITUDE to "28/1,58/1,0/1",
        ExifInterface.TAG_GPS_LONGITUDE_REF to "E",
        ExifInterface.TAG_GPS_ALTITUDE to "40/1",
        ExifInterface.TAG_GPS_ALTITUDE_REF to "0",
        ExifInterface.TAG_GPS_DATESTAMP to "2026:05:01",
        ExifInterface.TAG_GPS_TIMESTAMP to "10:20:30",
    )

    /** Only some of what is in the photos is kept at all: these words and tags show whether an export still tells where, or with what. */
    private val cameraTags = camera.keys
    private val positionTags = position.keys

    /** Serial numbers are never exported, whatever the switches say. */
    private val serial = "Qzxserial"
    private val place = "Qzxcity"
    private val kept = "Qzxartist"

    private fun source(name: String, format: Bitmap.CompressFormat, seed: Int): File {
        val file = File(dir, name)
        val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt() or seed * 4321) }
        file.outputStream().use { bitmap.compress(format, 100, it) }
        ExifInterface(file.path).apply {
            (camera + position).forEach { (tag, value) -> setAttribute(tag, value) }
            setAttribute(ExifInterface.TAG_ARTIST, kept)
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:05:01 13:20:30")
        }.saveAttributes()
        return file
    }

    /** Position once more in XMP, where photo apps put it, with the place name, lens and serial number Android's writer has no tag for. */
    private fun File.addXmp() = apply {
        val xmp = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description rdf:about=""
            xmlns:exif="http://ns.adobe.com/exif/1.0/" xmlns:photoshop="http://ns.adobe.com/photoshop/1.0/" xmlns:aux="http://ns.adobe.com/exif/1.0/aux/"
            exif:GPSLatitude="41,1.0N" exif:GPSLongitude="28,58.0E" photoshop:City="$place" aux:Lens="Qzxlens" aux:SerialNumber="$serial"/></rdf:RDF></x:xmpmeta>"""
        val body = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray() + xmp.toByteArray()
        val size = body.size + 2
        val photo = readBytes()
        writeBytes(photo.copyOfRange(0, 2) + byteArrayOf(-1, 0xE1.toByte(), (size shr 8).toByte(), size.toByte()) + body + photo.copyOfRange(2, photo.size))
    }

    private data class Found(val camera: Boolean, val position: Boolean, val place: Boolean, val artist: Boolean, val serial: Boolean)

    private fun read(file: File): Found {
        val exif = ExifInterface(file.path)
        val raw = file.readBytes().toString(Charsets.ISO_8859_1)
        fun has(tags: Set<String>) = tags.any { exif.getAttribute(it) != null }
        return Found(
            camera = has(cameraTags) || listOf("Qzxmake", "Qzxmodel", "Qzxlens").any { it in raw },
            position = has(positionTags) || exif.getLatLong(FloatArray(2)) || "GPSL" in raw,
            place = place in raw,
            artist = kept in raw,
            serial = serial in raw,
        )
    }

    @Test
    fun theSwitchesTakeOutWhatTheySay() {
        val sources = listOf(
            source("a.jpg", Bitmap.CompressFormat.JPEG, 1).addXmp(),
            source("b.png", Bitmap.CompressFormat.PNG, 2),
            source("c.webp", Bitmap.CompressFormat.WEBP_LOSSLESS, 3),
        )
        val sizes = ExportSizes(120, null)
        Editor.open(dir.path, (4L shl 30).toULong()).use { editor ->
            for (source in sources) {
                val city = source.extension == "jpg"
                assertEquals("${source.name} itself", Found(camera = true, position = true, place = city, artist = true, serial = city), read(source))
                val id = editor.importPhoto(source.path).photo.id
                val expected = mapOf(
                    ExportChoice(removeLocation = false) to Found(camera = true, position = true, place = city, artist = true, serial = false),
                    ExportChoice() to Found(camera = true, position = false, place = false, artist = true, serial = false),
                    ExportChoice(removeLocation = false, removeCamera = true) to Found(camera = false, position = true, place = city, artist = true, serial = false),
                    ExportChoice(removeCamera = true) to Found(camera = false, position = false, place = false, artist = true, serial = false),
                    ExportChoice(noMetadata = true) to Found(camera = false, position = false, place = false, artist = false, serial = false),
                    ExportChoice(removeLocation = false, noMetadata = true) to Found(camera = false, position = false, place = false, artist = false, serial = false),
                )
                for (format in ExportFormat.entries) for ((choice, found) in expected) {
                    val settings = checkNotNull(sizes.settings(choice.copy(format = format)))
                    val file = editor.exportPhoto(id, settings, out.path, listener)
                    assertEquals("${source.name} as $format, $choice", found, read(File(file.path)))
                }
            }
        }
    }
}
