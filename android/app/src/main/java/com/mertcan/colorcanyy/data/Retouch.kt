package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/** A place on the whole photo, before the crop: from 0 to 1 along its width and its height. */
data class PhotoPoint(val x: Double, val y: Double)

/** The ways to repair a place; the first three by their name in the engine. */
enum class RetouchMode(val id: String) { Remove("remove"), Heal("heal"), Clone("clone"), RedEye("redeye") }

/** Sizes are radii in parts of the photo's longer side. */
data class Spot(
    val mode: RetouchMode,
    /** One for a dab, more for a stroke. */
    val points: List<PhotoPoint>,
    val size: Double,
    val feather: Double,
    val opacity: Double,
    /** From the first point to where the repair is taken from. Null until the engine has found a place. */
    val source: PhotoPoint? = null,
)

data class RedEye(val center: PhotoPoint, val rx: Double, val ry: Double, val pupil: Double = 50.0, val darken: Double = 50.0, val pet: Boolean = false)

/** What the next spot is made with. */
data class Brush(val size: Double = 0.02, val feather: Double = 50.0, val opacity: Double = 100.0)

const val SPOT_SIZE = "spot.size"
const val SPOT_FEATHER = "spot.feather"
const val SPOT_OPACITY = "spot.opacity"
const val SOURCE_X = "spot.sourceX"
const val SOURCE_Y = "spot.sourceY"
const val EYE_PUPIL = "eye.pupil"
const val EYE_DARKEN = "eye.darken"

/** Belongs to something on the photo, and not to all of it. */
fun isLocal(control: String) = control.startsWith("spot.") || control.startsWith("eye.")

/** The engine has no list of these, as it has of the sliders for all of the photo. The numbers are the ones its commands go by. */
private fun percent(id: String, default: Double) = ControlSpec(id, 0.0, 100.0, default, 1.0, 0)
private val Size = ControlSpec(SPOT_SIZE, 1.0, 100.0, 28.0, 1.0, 0)
private val Feather = percent(SPOT_FEATHER, 50.0)
private val Opacity = percent(SPOT_OPACITY, 100.0)
private val Pupil = percent(EYE_PUPIL, 50.0)
private val Darken = percent(EYE_DARKEN, 50.0)

/** Not on the panel: a finger moves it on the photo. */
private fun source(id: String) = ControlSpec(id, -1.0, 1.0, 0.0, 1e-6, 6)

private const val SMALLEST = 0.001
private const val LARGEST = 0.25

/** Small sizes get more of the slider: most of what is repaired is small. */
fun radiusOf(size: Double) = SMALLEST + (LARGEST - SMALLEST) * ((size - 1) / 99).pow(2)
fun sizeOf(radius: Double) = 1 + 99 * sqrt(((radius - SMALLEST) / (LARGEST - SMALLEST)).coerceIn(0.0, 1.0))

/** What is changed when that is not all of the photo. */
fun interface LocalEdit {
    /** Within a [drag] this only shows, see [setControls]. */
    fun change(editor: EditorInterface, photoId: ULong, values: Map<String, Double>, drag: Long?)
}

/** The repairs of a photo and what the Retouch tool is at. */
data class Retouch(
    val spots: List<Spot> = emptyList(),
    val eyes: List<RedEye> = emptyList(),
    val crop: Crop = Crop(),
    /** False until the photo on the screen has this crop. */
    val placed: Boolean = false,
    val mode: RetouchMode = RetouchMode.Remove,
    val brush: Brush = Brush(),
    /** Counts the [eyes] while the mode is [RetouchMode.RedEye], else the [spots]. */
    val selected: Int? = null,
) {
    val spot get() = if (mode == RetouchMode.RedEye) null else selected?.let(spots::getOrNull)
    val eye get() = if (mode == RetouchMode.RedEye) selected?.let(eyes::getOrNull) else null

    /** The sliders for what is selected, or for the next spot. */
    val controls: Map<String, Control>
        get() {
            if (mode == RetouchMode.RedEye) return eye?.run { listOf(Control(Pupil, pupil), Control(Darken, darken)) }.orEmpty().associateBy { it.spec.id }
            val (size, feather, opacity) = spot?.run { Brush(size, feather, opacity) } ?: brush
            val source = spot?.source?.let { listOf(Control(source(SOURCE_X), it.x), Control(source(SOURCE_Y), it.y)) }.orEmpty()
            return (listOf(Control(Size, sizeOf(size)), Control(Feather, feather), Control(Opacity, opacity)) + source).associateBy { it.spec.id }
        }

    /** With other [values] of its [controls]. The next spot is made like the one that was changed last. */
    fun with(values: Map<String, Double>): Retouch {
        // the engine cannot change a red eye: it goes, and a new one comes after the others
        eye?.let { return copy(eyes = eyes.filterIndexed { index, _ -> index != selected } + it.with(values), selected = eyes.lastIndex) }
        val brush = brush.copy(
            size = values[SPOT_SIZE]?.let(::radiusOf) ?: brush.size, feather = values[SPOT_FEATHER] ?: brush.feather, opacity = values[SPOT_OPACITY] ?: brush.opacity,
        )
        val changed = spot?.run {
            copy(
                size = values[SPOT_SIZE]?.let(::radiusOf) ?: size, feather = values[SPOT_FEATHER] ?: feather, opacity = values[SPOT_OPACITY] ?: opacity,
                source = source?.run { PhotoPoint(values[SOURCE_X] ?: x, values[SOURCE_Y] ?: y) },
            )
        }
        return copy(brush = brush, spots = if (changed == null) spots else spots.mapIndexed { index, spot -> if (index == selected) changed else spot })
    }

    /** What an edit of the [controls] changes in the engine. Null when nothing is selected: then they are for the next spot only. */
    fun localEdit(): LocalEdit? {
        val index = selected ?: return null
        return if (eye != null) EyeEdit(eyes, index) else if (spot != null) SpotEdit(index) else null
    }

    /** As the engine has it now. What was selected stays so where it is still there. */
    fun reloaded(engine: Retouch): Retouch {
        fun PhotoPoint.isAt(other: PhotoPoint) = abs(x - other.x) < 1e-9 && abs(y - other.y) < 1e-9
        val stays = when {
            spot != null -> engine.spots.getOrNull(selected!!)?.let { it.points[0].isAt(spot!!.points[0]) }
            eye != null -> engine.eyes.getOrNull(selected!!)?.let { it.center.isAt(eye!!.center) }
            else -> null
        }
        val next = copy(spots = engine.spots, eyes = engine.eyes, crop = engine.crop, placed = placed && crop == engine.crop, selected = selected?.takeIf { stays == true })
        // an undo can have given it back the mode it had
        return next.spot?.let { next.copy(mode = it.mode) } ?: next
    }
}

private fun RedEye.with(values: Map<String, Double>) = copy(pupil = values[EYE_PUPIL] ?: pupil, darken = values[EYE_DARKEN] ?: darken)

private class SpotEdit(private val index: Int) : LocalEdit {
    override fun change(editor: EditorInterface, photoId: ULong, values: Map<String, Double>, drag: Long?) {
        val params = JSONObject().put("index", index).putOpt("interaction", drag)
        values[SPOT_SIZE]?.let { params.put("size", radiusOf(it)) }
        values[SPOT_FEATHER]?.let { params.put("feather", it) }
        values[SPOT_OPACITY]?.let { params.put("opacity", it) }
        val (x, y) = values[SOURCE_X] to values[SOURCE_Y]
        if (x != null && y != null) params.put("source", JSONArray(listOf(x, y)))
        editor.execute(photoId, "spot.update", params.toString())
    }
}

/** See [Retouch.with]: after the first change it is the last one. */
private class EyeEdit(eyes: List<RedEye>, private var index: Int) : LocalEdit {
    private var eye = eyes[index]
    private val last = eyes.lastIndex

    override fun change(editor: EditorInterface, photoId: ULong, values: Map<String, Double>, drag: Long?) {
        editor.execute(photoId, "redeye.delete", JSONObject().put("index", index).putOpt("interaction", drag).toString())
        index = last
        eye = eye.with(values)
        editor.addEye(photoId, eye, drag)
    }
}

/** Only what the engine has: [Retouch.reloaded] takes it over. */
fun EditorInterface.retouch(photoId: ULong): Retouch {
    val settings = JSONObject(execute(photoId, "develop.get", "{}"))
    fun JSONObject.point(name: String) = if (isNull(name)) null else getJSONObject(name).run { PhotoPoint(getDouble("x"), getDouble("y")) }
    val spots = settings.getJSONArray("spots").objects().map { spot ->
        Spot(
            RetouchMode.entries.firstOrNull { it.id == spot.getString("mode") } ?: RetouchMode.Remove,
            spot.getJSONArray("points").objects().map { PhotoPoint(it.getDouble("x"), it.getDouble("y")) },
            spot.getDouble("size"), spot.getDouble("feather"), spot.getDouble("opacity"), spot.point("source_offset"),
        )
    }
    val eyes = settings.getJSONArray("red_eye").objects().map {
        RedEye(it.point("center")!!, it.getDouble("rx"), it.getDouble("ry"), it.getDouble("pupil_size"), it.getDouble("darken"), it.getBoolean("pet"))
    }
    return Retouch(spots, eyes, crop(photoId))
}

private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

private const val RETOUCH_PREFIX = "retouch "
const val RETOUCH_DELETE_LABEL = "retouch delete"
const val RETOUCH_SOURCE_LABEL = "retouch source"

/** The label of a step that added a repair of this mode, or changed one to it. */
val RetouchMode.label get() = RETOUCH_PREFIX + id

fun readRetouchLabel(label: String): RetouchMode? = RetouchMode.entries.firstOrNull { it.label == label }

/** Runs a command that is one step, and gives that the name [label]. */
private fun <T> EditorInterface.step(photoId: ULong, label: String, command: () -> T): T {
    beginDrag(photoId, label)
    return try {
        command()
    } finally {
        endDrag(photoId)
    }
}

/** Without a [Spot.source] the engine looks for one. */
fun EditorInterface.addSpot(photoId: ULong, spot: Spot) = step(photoId, spot.mode.label) {
    val params = JSONObject().put("mode", spot.mode.id).put("points", JSONArray(spot.points.map { it.json() }))
        .put("size", spot.size).put("feather", spot.feather).put("opacity", spot.opacity).putOpt("source", spot.source?.json())
    execute(photoId, "spot.add", params.toString())
    Unit
}

fun EditorInterface.setSpotMode(photoId: ULong, index: Int, mode: RetouchMode) = step(photoId, mode.label) {
    execute(photoId, "spot.update", JSONObject().put("index", index).put("mode", mode.id).toString())
    Unit
}

/** An invalid request when there is no other place to take the repair from. */
fun EditorInterface.refreshSource(photoId: ULong, index: Int) = step(photoId, RETOUCH_SOURCE_LABEL) {
    execute(photoId, "spot.refreshSource", JSONObject().put("index", index).toString())
    Unit
}

fun EditorInterface.deleteSpot(photoId: ULong, index: Int) = step(photoId, RETOUCH_DELETE_LABEL) {
    execute(photoId, "spot.delete", JSONObject().put("index", index).toString())
    Unit
}

fun EditorInterface.addEye(photoId: ULong, eye: RedEye) = step(photoId, RetouchMode.RedEye.label) { addEye(photoId, eye, null) }

private fun EditorInterface.addEye(photoId: ULong, eye: RedEye, drag: Long?) {
    val params = JSONObject().put("center", eye.center.json()).put("rx", eye.rx).put("ry", eye.ry)
        .put("pupilSize", eye.pupil).put("darken", eye.darken).put("pet", eye.pet).putOpt("interaction", drag)
    execute(photoId, "redeye.add", params.toString())
}

fun EditorInterface.deleteEye(photoId: ULong, index: Int) = step(photoId, RETOUCH_DELETE_LABEL) {
    execute(photoId, "redeye.delete", JSONObject().put("index", index).toString())
    Unit
}

private fun PhotoPoint.json() = JSONArray(listOf(x, y))
