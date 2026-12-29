package com.mertcan.colorcanyy

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mertcan.colorcanyy.data.CurveChannel
import com.mertcan.colorcanyy.data.CurvePoint
import com.mertcan.colorcanyy.data.Spline
import com.mertcan.colorcanyy.data.ToneCurve
import com.mertcan.colorcanyy.data.curveLabel
import com.mertcan.colorcanyy.data.history
import com.mertcan.colorcanyy.data.looks
import com.mertcan.colorcanyy.data.setCurve
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.engine.PreviewRequest
import com.mertcan.colorcanyy.ui.editor.Section
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The curves with points: that they are drawn as the engine makes them, and how points are put on them. */
@RunWith(AndroidJUnit4::class)
class CurveTest : EditorOnScreen() {
    private fun points(vararg at: Pair<Double, Double>) = at.map { (x, y) -> CurvePoint(x, y) }
    private fun engineCurve(channel: CurveChannel = CurveChannel.Red) = engine.looks(id).curves.getValue(channel)

    private fun awaitPoints(count: Int, channel: CurveChannel = CurveChannel.Red) =
        Screen.awaitThat("$count points, there are ${engineCurve(channel).points}") {
            // the engine can read the last digit of a number another way
            engineCurve(channel).points.takeIf { it.size == count && viewModel.state.value.curves[channel]?.points?.map(::levels) == it.map(::levels) }
        }

    private fun levels(point: CurvePoint) = Math.round(point.x * 255) to Math.round(point.y * 255)

    private fun awaitSteps(count: Int) = Screen.awaitThat("$count steps, there are ${engine.history(id).labels}") { true.takeIf { steps() == count } }

    /** Opens the curve of the channel called [name]. */
    private fun openCurve(name: String = "Red", photo: Bitmap = halves()) {
        open(Section.Curve, photo)
        Screen.click(name)
        square(name)
    }

    /** All of the square with the curve, which is below the panel's edge on a small screen. */
    private fun square(name: String = "Red"): Screen.Node {
        val node = Screen.awaitThat("the whole square") {
            Screen.find("Curve, $name")?.let { node -> node.takeIf { abs(it.bounds.width() - it.bounds.height()) < 3 } ?: null.also { node.show() } }
        }
        Screen.awaitStill()
        return node
    }

    /** Where [x] and [y] of the curve are on the screen. */
    private fun at(x: Double, y: Double, name: String = "Red"): PointF {
        val square = square(name).bounds
        val margin = 12 * density
        val side = square.width() - 2 * margin
        return PointF(square.left + margin + side * x.toFloat(), square.bottom - margin - side * y.toFloat())
    }

    private fun tap(at: PointF) = Screen.tap(at.x.toInt(), at.y.toInt())

    private fun tapTwice(at: PointF) {
        tap(at)
        SystemClock.sleep(80)
        tap(at)
    }

    /** The values come from the engine's own code, run with these points. */
    @Test
    fun theCurveIsTheEngines() {
        val at = listOf(0.0, 0.1, 0.25, 0.305, 0.5, 0.62, 0.8, 0.97, 1.0)
        val curves = mapOf(
            points() to listOf(0.0, 0.1, 0.25, 0.30499999999999994, 0.5, 0.62, 0.8, 0.9699999999999999, 1.0),
            points(0.4 to 0.9) to listOf(0.0, 0.1, 0.25, 0.30499999999999994, 0.5, 0.62, 0.8, 0.9699999999999999, 1.0),
            points(0.0 to 0.1, 1.0 to 0.8) to listOf(0.1, 0.17, 0.275, 0.3135, 0.45000000000000007, 0.534, 0.66, 0.7789999999999999, 0.8),
            points(0.0 to 0.0, 64.0 / 255 to 40.0 / 255, 190.0 / 255 to 220.0 / 255, 1.0 to 1.0) to
                listOf(0.0, 0.05286979675292969, 0.15585916382925852, 0.2191565801713934, 0.5156924768152072, 0.7055830086048462, 0.9073500227583068, 0.9852326000715261, 1.0),
            points(0.0 to 0.0, 0.3 to 0.02, 0.31 to 0.95, 1.0 to 1.0) to
                listOf(0.0, 0.0007534800866735676, 0.01157607101101716, 0.48497826094244295, 0.9809617861025856, 0.9916223369347129, 0.9987482239976315, 0.9999865987705983, 1.0),
            points(0.0 to 1.0, 0.25 to 0.2, 0.5 to 0.7, 0.75 to 0.7, 1.0 to 0.0) to listOf(1.0, 0.6032, 0.2, 0.26195199999999996, 0.7, 0.7, 0.6496, 0.09287040000000008, 0.0),
            points(0.2 to 0.3, 0.6 to 0.35, 0.9 to 0.9) to
                listOf(0.3, 0.3, 0.3019320255841539, 0.30367774694483773, 0.3221539397902481, 0.36120666448600436, 0.6841921740892913, 0.9, 0.9),
            points(1.0 to 0.9, 0.5 to 0.6, 0.5 to 0.2, 0.0 to 0.05) to listOf(0.05, 0.164, 0.340625, 0.4036398749999999, 0.6, 0.6893279999999999, 0.792, 0.882423, 0.9),
        )
        for ((points, values) in curves) {
            val spline = Spline(points)
            for ((x, value) in at.zip(values)) assertEquals("$points at $x", value, spline.valueAt(x), 1e-12)
        }
    }

    /** Greys in the photo come out as light as the curve says, so it would show here if the engine drew its curves another way. */
    @Test
    fun thePhotoIsAsLightAsTheCurveSays() {
        val levels = List(12) { 10 + it * 21 }
        val greys = Bitmap.createBitmap(levels.size * 20, 40, Bitmap.Config.ARGB_8888)
        for (x in 0 until greys.width) for (y in 0 until greys.height) levels[x / 20].let { greys.setPixel(x, y, Color.rgb(it, it, it)) }
        open(Section.Curve, greys)
        fun colors() = engine.renderPreview(PreviewRequest(id, greys.width.toUInt(), greys.height.toUInt(), false)).toBitmap().let { image ->
            levels.indices.map { image.getPixel(it * 20 + 10, 20) }
        }
        val curve = ToneCurve(points(0.0 to 0.1, 0.3 to 0.2, 0.7 to 0.85, 1.0 to 0.95))
        fun check(what: String, before: Int, after: Int, curve: ToneCurve) = assertEquals("$what of $before", curve.valueAt(before / 255.0) * 255, after.toDouble(), 2.5)
        engine.setCurve(id, CurveChannel.Rgb, curve)
        for ((color, level) in colors().zip(levels)) {
            check("red", level, Color.red(color), curve)
            check("green", level, Color.green(color), curve)
            check("blue", level, Color.blue(color), curve)
        }
        // on the line it is left out, although the curve through the same points would end at the outer ones
        val line = ToneCurve(points(0.2 to 0.2, 0.8 to 0.8))
        engine.setCurve(id, CurveChannel.Rgb, line)
        for ((color, level) in colors().zip(levels)) check("green", level, Color.green(color), line)
    }

    @Test
    fun aTapAddsAPointAndAFingerMovesItInOneStep() {
        openCurve()
        assertNull("nothing to reset", Screen.find("Reset curve")!!.control().takeIf { it.enabled })
        tap(at(0.25, 0.75))
        val added = awaitPoints(3)[1]
        assertTrue("$added", abs(added.x - 0.25) < 0.02 && abs(added.y - 0.75) < 0.02)
        awaitSteps(1)
        Screen.await(levels(added).let { (x, y) -> "Input $x\nOutput $y" })

        val from = at(added.x, added.y)
        val side = square().bounds.width() - 24 * density
        val finger = Screen.Finger(from.x, from.y)
        finger.move(dx = side * 0.2f, dy = side * 0.3f)
        Screen.awaitThat("the photo follows") { true.takeIf { engineCurve().points[1].x > added.x + 0.05 } }
        finger.move(dx = side * 0.1f)
        finger.lift()
        awaitSteps(2)
        val moved = awaitPoints(3)[1]
        // less than the finger, by what makes it more than a tap
        assertTrue("$added, $moved", moved.x - added.x in 0.2..0.31 && added.y - moved.y in 0.2..0.31)
        for (channel in CurveChannel.entries - CurveChannel.Red) assertEquals(ToneCurve(), engineCurve(channel))

        engine.history(id).labels.takeLast(2).forEach { assertEquals(curveLabel(CurveChannel.Red), it) }
        awaitButton("Undo").click()
        Screen.awaitThat("the point where it was, on the screen too") { true.takeIf { awaitPoints(3)[1] == added } }
    }

    @Test
    fun aDoubleTapOrAWayOutTakesAPointAwayButNotAnEnd() {
        openCurve()
        // two quick taps beside the points are one new point
        tapTwice(at(0.5, 0.7))
        awaitPoints(3)
        awaitSteps(1)
        SystemClock.sleep(500)
        val first = awaitPoints(3)[1]
        tapTwice(at(first.x, first.y))
        awaitPoints(2)
        awaitSteps(2)

        tap(at(0.5, 0.3))
        val second = awaitPoints(3)[1]
        val from = at(second.x, second.y)
        val square = square().bounds
        val finger = Screen.Finger(from.x, from.y)
        finger.move(dx = square.right + 40 * density - from.x)
        Screen.awaitThat("it is gone") { true.takeIf { engineCurve().points.size == 2 } }
        finger.move(dx = from.x - square.right - 40 * density)
        Screen.awaitThat("it is back") { true.takeIf { engineCurve().points.size == 3 } }
        finger.move(dx = square.right + 40 * density - from.x)
        finger.lift()
        awaitPoints(2)
        awaitSteps(4)

        // an end stays, at the edge
        tapTwice(at(1.0, 1.0))
        SystemClock.sleep(500)
        awaitSteps(4)
        val end = at(1.0, 1.0)
        Screen.Finger(end.x, end.y).apply {
            move(dx = 60 * density, dy = 40 * density)
            lift()
        }
        awaitSteps(5)
        val last = awaitPoints(2).last()
        assertTrue("$last", last.x == 1.0 && last.y < 0.95)
    }

    @Test
    fun aFingerBesideThePointsScrollsThePanel() {
        openCurve()
        val from = at(0.3, 0.8)
        val before = square().bounds
        Screen.Finger(from.x, from.y).apply {
            move(dx = 4f, dy = -150f)
            lift()
        }
        Screen.awaitStill()
        assertTrue("it scrolled", Screen.await("Curve, Red").bounds != before)
        assertEquals(0, steps())
        assertEquals(ToneCurve(), engineCurve())
    }

    @Test
    fun theParametricSlidersComeFirstAndHaveNoPicture() {
        open(Section.Curve)
        // the last one is below the panel's edge on a small screen
        for (name in listOf("Highlights", "Lights", "Darks")) Screen.await(name)
        assertFalse(Screen.nodes().any { node -> node.texts.any { it.startsWith("Curve, ") } })
        assertNull(Screen.find("Reset curve"))
        Screen.click("Blue")
        square("Blue")
        assertNull(Screen.find("Highlights"))
    }

    @Test
    fun aScreenReaderAndAKeyboardCanDoIt() {
        openCurve()
        square().act("Add a point")
        assertEquals(128L to 128L, levels(awaitPoints(3)[1]))
        square().act("Move up")
        assertEquals(128L to 133L, Screen.awaitThat("a higher point") { levels(engineCurve().points[1]).takeIf { it.second > 128 } })
        if (Build.VERSION.SDK_INT >= 30) Screen.await("Point 2 of 3. Input 128, output 133")
        awaitSteps(2)

        Screen.awaitThat("the keyboard on the curve") {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            SystemClock.sleep(200)
            true.takeIf { Screen.find("Curve, Red")?.focused == true }
        }
        val down = SystemClock.uptimeMillis()
        repeat(4) { instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, it)) }
        instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, 0))
        awaitSteps(3)
        assertEquals(124L to 133L, levels(awaitPoints(3)[1]))
        // the next one is an end, which stays; the one before it goes
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_FORWARD_DEL)
        instrumentation.waitForIdleSync()
        assertEquals(3, awaitPoints(3).size)
        square().act("Previous point")
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_FORWARD_DEL)
        awaitPoints(2)
        awaitSteps(4)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_PLUS)
        awaitPoints(3)
        // at the top there is no way up: the arrow goes on to another button
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
        Screen.awaitThat("the focus elsewhere") { true.takeIf { Screen.find("Curve, Red")?.focused == false } }
    }

    @Test
    fun aResetIsOneStepAndLeavesNoTrace() {
        openCurve("Green")
        tap(at(0.5, 0.8, "Green"))
        awaitPoints(3, CurveChannel.Green)
        awaitSteps(1)
        assertTrue(engine.photo(id).edited)
        awaitButton("Reset curve").click()
        awaitPoints(2, CurveChannel.Green)
        awaitSteps(2)
        assertFalse("as new", engine.photo(id).edited)
        awaitButton("Reset curve", enabled = false)

        Screen.click("More options")
        Screen.click("History")
        Screen.await("Green reset")
        Screen.awaitThat("the step before it") { Screen.find("Green") ?: null.also { Screen.scroll(forward = true) } }
        Screen.await("Light · Curve")
    }

    /** The panel goes away under the finger: what it did so far is one step. */
    @Test
    fun leavingWithAFingerOnAPointKeepsIt() {
        openCurve()
        tap(at(0.5, 0.7))
        val point = awaitPoints(3)[1]
        awaitSteps(1)
        val from = at(point.x, point.y)
        val finger = Screen.Finger(from.x, from.y)
        finger.move(dx = 0f, dy = 40 * density)
        Screen.awaitThat("the photo follows") { true.takeIf { engineCurve().points[1].y < point.y - 0.05 } }
        instrumentation.runOnMainSync { sections = listOf(Section.Light) }
        awaitSteps(2)
        finger.letGo()
        val kept = awaitPoints(3)
        set("light.exposure", 1.0)
        awaitSteps(3)
        assertEquals(kept, engineCurve().points)
    }
}
