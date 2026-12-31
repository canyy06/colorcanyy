package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/** The curves that points can be put on. The [id] is the engine's name. */
enum class CurveChannel(val id: String) { Rgb("master"), Red("red"), Green("green"), Blue("blue") }

/** What is as light as [x] in the photo becomes as light as [y], both from 0 to 1. */
data class CurvePoint(val x: Double, val y: Double)

/** Points move from one level to the next, and their numbers are written in these. */
const val LEVELS = 255

/** Two points are at least so many levels apart, which is as near as the engine's own app lets them come. */
private const val APART = 3.0 / LEVELS

private fun Double.onLevel() = round(coerceIn(0.0, 1.0) * LEVELS) / LEVELS

/** The curve of one channel. The [points] go from dark to light, and there are always the two at its ends. */
data class ToneCurve(val points: List<CurvePoint> = listOf(CurvePoint(0.0, 0.0), CurvePoint(1.0, 1.0))) {
    /** Then the engine leaves the curve out, wherever on the line the points are. */
    private val isStraight = points.all { abs(it.x - it.y) < 1e-9 }
    private val spline by lazy { Spline(points) }

    fun valueAt(x: Double) = if (isStraight) x else spline.valueAt(x)

    fun isEnd(index: Int) = index == 0 || index == points.lastIndex

    /** With another point; null where there is one next to it already. */
    fun with(point: CurvePoint): ToneCurve? {
        val new = CurvePoint(point.x.onLevel(), point.y.onLevel())
        if (points.any { abs(it.x - new.x) < APART - 1e-9 }) return null
        return ToneCurve((points + new).sortedBy { it.x })
    }

    /** With one more where there is most room for it, on the curve as it is. Null where there is no room. */
    fun withOneMore(): ToneCurve? {
        val (from, to) = points.zipWithNext().maxBy { (from, to) -> to.x - from.x }
        val middle = ((from.x + to.x) / 2).onLevel()
        return with(CurvePoint(middle, valueAt(middle)))
    }

    /** With the point at [index] at [to], or as near as the points beside it let it come. */
    fun moved(index: Int, to: CurvePoint): ToneCurve {
        val low = points.getOrNull(index - 1)?.let { (it.x + APART).onLevel() } ?: 0.0
        val high = points.getOrNull(index + 1)?.let { (it.x - APART).onLevel() } ?: 1.0
        // those of a preset can be nearer to each other
        val x = if (low <= high) to.x.onLevel().coerceIn(low, high) else points[index].x
        return ToneCurve(points.toMutableList().also { it[index] = CurvePoint(x, to.y.onLevel()) })
    }

    /** Null for an end: these two stay. */
    fun without(index: Int): ToneCurve? = if (isEnd(index)) null else ToneCurve(points.filterIndexed { at, _ -> at != index })
}

/** The engine's curve through [given] points: a port of MonotoneCurve in crates/color/src/spline.rs, which has to give the same values. */
class Spline(given: List<CurvePoint>) {
    /** In their order, and only the first of those at the same place. */
    val points: List<CurvePoint>
    private val slopes: DoubleArray

    init {
        val apart = mutableListOf<CurvePoint>()
        for (point in given.filter { it.x.isFinite() && it.y.isFinite() }.sortedBy { it.x }) {
            if (apart.isEmpty() || abs(point.x - apart.last().x) >= 1e-9) apart += point
        }
        points = if (apart.size < 2) ToneCurve().points else apart
        val last = points.lastIndex
        val rises = DoubleArray(last) { (points[it + 1].y - points[it].y) / (points[it + 1].x - points[it].x) }
        slopes = DoubleArray(last + 1) {
            when {
                it == 0 -> rises[0]
                it == last -> rises[last - 1]
                rises[it - 1] * rises[it] <= 0 -> 0.0
                else -> (rises[it - 1] + rises[it]) / 2
            }
        }
        // no steeper than lets the curve rise or fall all the way from one point to the next
        for (i in 0 until last) {
            if (rises[i] == 0.0) {
                slopes[i] = 0.0
                slopes[i + 1] = 0.0
                continue
            }
            val a = slopes[i] / rises[i]
            val b = slopes[i + 1] / rises[i]
            val sum = a * a + b * b
            if (sum > 9) {
                val t = 3 / sqrt(sum)
                slopes[i] = t * a * rises[i]
                slopes[i + 1] = t * b * rises[i]
            }
        }
    }

    fun valueAt(x: Double): Double {
        if (x <= points.first().x) return points.first().y
        if (x >= points.last().x) return points.last().y
        val i = points.indexOfLast { it.x <= x }
        val (from, to) = points[i] to points[i + 1]
        if (x == from.x) return from.y
        val width = to.x - from.x
        val t = (x - from.x) / width
        val t2 = t * t
        val t3 = t * t * t
        return (2 * t3 - 3 * t2 + 1) * from.y + (t3 - 2 * t2 + t) * width * slopes[i] + (-2 * t3 + 3 * t2) * to.y + (t3 - t2) * width * slopes[i + 1]
    }
}

/** What the engine has besides the [sliders]. */
class Looks(val blackAndWhite: Boolean, val curves: Map<CurveChannel, ToneCurve>)

fun EditorInterface.looks(photoId: ULong): Looks {
    val settings = JSONObject(execute(photoId, "develop.get", "{}"))
    val curves = settings.getJSONObject("curve")
    return Looks(
        blackAndWhite = settings.getString("treatment") == "bw",
        curves = CurveChannel.entries.associateWith { channel ->
            val points = curves.getJSONArray(channel.id)
            // it has none where nothing was changed, and those of a preset can be in any order
            ToneCurve(Spline(List(points.length()) { points.getJSONObject(it).run { CurvePoint(getDouble("x"), getDouble("y")) } }).points)
        },
    )
}

/** Within a [drag] this only shows, see [setControls]. */
fun EditorInterface.setCurve(photoId: ULong, channel: CurveChannel, curve: ToneCurve, drag: Long? = null) {
    // without points it is as new, and a photo with nothing else is one without edits
    val points = if (curve == ToneCurve()) emptyList() else curve.points
    val params = JSONObject().put("channel", channel.id).put("points", JSONArray(points.map { JSONArray(listOf(it.x, it.y)) }))
    execute(photoId, "develop.curve", params.putOpt("interaction", drag).toString())
}

private const val CURVE_PREFIX = "point curve "
private const val CURVE_RESET_PREFIX = "reset point curve "

fun curveLabel(channel: CurveChannel, reset: Boolean = false) = (if (reset) CURVE_RESET_PREFIX else CURVE_PREFIX) + channel.id

/** What [curveLabel] was made of. */
fun readCurveLabel(label: String): Pair<CurveChannel, Boolean>? = CurveChannel.entries.firstNotNullOfOrNull { channel ->
    listOf(false, true).firstOrNull { label == curveLabel(channel, it) }?.let { channel to it }
}
