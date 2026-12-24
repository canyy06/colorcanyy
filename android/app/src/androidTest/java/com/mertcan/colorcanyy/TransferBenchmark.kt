package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.engine.benchImage
import java.nio.ByteBuffer
import kotlin.system.measureNanoTime
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** How long an image takes from Rust to a Bitmap. Prints to logcat (tag TransferBenchmark); a slow result does not fail. */
@RunWith(AndroidJUnit4::class)
class TransferBenchmark {
    @Test
    fun rgbaFromRustToBitmap() {
        for ((width, height) in listOf(1920 to 1080, 1080 to 2400, 540 to 1200)) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val bridge = mutableListOf<Double>()
            val copy = mutableListOf<Double>()
            repeat(60) { round ->
                val pixels: ByteArray
                val bridgeNanos = measureNanoTime { pixels = benchImage(width.toUInt(), height.toUInt()).rgba }
                val copyNanos = measureNanoTime { bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels)) }
                // the first rounds load the library and warm the runtime up
                if (round >= 10) {
                    bridge += bridgeNanos / 1e6
                    copy += copyNanos / 1e6
                }
            }
            assertNotEquals(0, bitmap.getPixel(width - 1, height - 1))
            Log.i("TransferBenchmark", "${width}x$height bridge ${summary(bridge)}, bitmap ${summary(copy)}")
        }
    }

    private fun summary(millis: List<Double>): String {
        val sorted = millis.sorted()
        return "median %.1f ms, worst %.1f ms".format(sorted[sorted.size / 2], sorted.last())
    }
}
