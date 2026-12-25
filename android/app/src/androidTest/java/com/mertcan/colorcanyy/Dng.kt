package com.mertcan.colorcanyy

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * An uncompressed raw photo of one grey, as its camera saw it: the least a DNG reader needs, after Adobe's public DNG specification.
 * A [tint] says how much of the red, green and blue of that grey is somewhere else.
 * It can carry an [xmp], as other apps leave their edits in it.
 * With a [bend] it comes with the correction of its lens: what belongs r from the middle, 1 in the corners, was recorded at r × (1 + bend × r²).
 */
fun dng(width: Int, height: Int, bend: Double = 0.0, xmp: String? = null, tint: (x: Int, y: Int) -> List<Double> = { _, _ -> listOf(1.0, 1.0, 1.0) }): ByteArray {
    val (short, long, rational, signedRational) = listOf(3, 4, 5, 10)
    // what a neutral grey is in the camera's red, green and blue
    val neutral = listOf(5, 10, 7)
    val matrix = listOf(70, -10, -5, -40, 120, 20, -10, 20, 60)
    class Tag(val id: Int, val type: Int, val count: Int, val data: ByteArray)

    fun bytes(size: Int, fill: ByteBuffer.() -> Unit) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()
    fun shorts(id: Int, vararg values: Int) = Tag(id, short, values.size, bytes(values.size * 2) { values.forEach { putShort(it.toShort()) } })
    fun long(id: Int, value: Int) = Tag(id, long, 1, bytes(4) { putInt(value) })
    fun rationals(id: Int, type: Int, values: List<Int>, by: Int) = Tag(id, type, values.size, bytes(values.size * 8) { values.forEach { putInt(it).putInt(by) } })
    fun raw(id: Int, type: Int, data: ByteArray) = Tag(id, type, data.size, data)

    val pixels = bytes(width * height * 2) {
        for (y in 0 until height) for (x in 0 until width) (y % 2 + x % 2).let { putShort((64 + 200 * neutral[it] * tint(x, y)[it]).toInt().toShort()) }
    }
    // one opcode, WarpRectilinear, for all colors: these numbers are always big-endian
    val lens = ByteBuffer.allocate(4 + 16 + 68).putInt(1).putInt(1).putInt(0x01030000).putInt(0).putInt(68).putInt(1)
        .apply { listOf(1.0, bend, 0.0, 0.0, 0.0, 0.0, 0.5, 0.5).forEach { putDouble(it) } }.array()
    fun tags(pixelsAt: Int) = listOfNotNull(
        long(254, 0), long(256, width), long(257, height), shorts(258, 16), shorts(259, 1), shorts(262, 32803), // a color filter array
        long(273, pixelsAt), shorts(274, 1), shorts(277, 1), long(278, height), long(279, pixels.size), shorts(284, 1), xmp?.let { raw(700, 1, it.toByteArray()) },
        shorts(33421, 2, 2), raw(33422, 1, byteArrayOf(0, 1, 1, 2)), // red green, green blue
        raw(50706, 1, byteArrayOf(1, 4, 0, 0)), raw(50708, 2, "ColorCanyy test\u0000".toByteArray()),
        shorts(50714, 64), long(50717, 4095), rationals(50721, signedRational, matrix, 100), rationals(50728, rational, neutral, 10), shorts(50778, 21),
    ) + if (bend == 0.0) emptyList() else listOf(raw(51022, 7, lens))

    val listAt = 8
    val dataAt = listAt + 2 + tags(0).size * 12 + 4
    val pixelsAt = dataAt + tags(0).sumOf { if (it.data.size > 4) it.data.size else 0 }
    return bytes(pixelsAt + pixels.size) {
        put("II".toByteArray()).putShort(42).putInt(listAt)
        val tags = tags(pixelsAt)
        putShort(tags.size.toShort())
        var next = dataAt
        for (tag in tags) {
            putShort(tag.id.toShort()).putShort(tag.type.toShort()).putInt(tag.count)
            if (tag.data.size > 4) putInt(next).also { next += tag.data.size } else put(tag.data.copyOf(4))
        }
        putInt(0)
        tags.filter { it.data.size > 4 }.forEach { put(it.data) }
        put(pixels)
    }
}
