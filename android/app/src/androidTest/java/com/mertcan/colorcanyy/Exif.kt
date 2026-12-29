package com.mertcan.colorcanyy

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes into a JPEG how the camera was held and when the photo was taken, "2026:12:26 14:31:05". Android 8.0 cannot write either into
 * one that comes from a Bitmap.
 */
fun File.addExif(orientation: Int = 1, takenAt: String? = null) {
    val date = takenAt?.let { "$it\u0000".toByteArray() }
    val entries = if (date == null) 1 else 2
    val second = 8 + 2 + entries * 12 + 4
    val tiff = ByteBuffer.allocate(second + if (date == null) 0 else 2 + 12 + 4 + date.size).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("II".toByteArray()).putShort(42).putInt(8)
        putShort(entries.toShort())
        putShort(0x0112).putShort(3).putInt(1).putInt(orientation)
        if (date != null) putShort(0x8769.toShort()).putShort(4).putInt(1).putInt(second)
        putInt(0)
        if (date != null) {
            putShort(1)
            putShort(0x9003.toShort()).putShort(2).putInt(date.size).putInt(second + 2 + 12 + 4)
            putInt(0)
            put(date)
        }
    }.array()
    val head = ByteBuffer.allocate(10).putShort(0xFFE1.toShort()).putShort((2 + 6 + tiff.size).toShort()).put("Exif\u0000\u0000".toByteArray()).array()
    val jpeg = readBytes()
    writeBytes(jpeg.copyOf(2) + head + tiff + jpeg.copyOfRange(2, jpeg.size))
}
