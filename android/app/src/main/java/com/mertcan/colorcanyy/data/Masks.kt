package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PointSpace
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import org.json.JSONArray
import org.json.JSONObject

/** The ways to say where a mask is, by their name in the engine. */
enum class MaskKind(val id: String) { Brush("brush"), Linear("linear"), Radial("radial"), Sky("sky"), Subject("subject") }

/** Where a mask is. Lengths are parts of the photo's longer side. */
sealed interface MaskShape {
    /** Null for one that this app cannot make: a photo can have it from a preset. */
    val kind: MaskKind?
}

/** All of the effect before [start], none behind [end], and less and less from one to the other. */
data class LinearGradient(val start: PhotoPoint, val end: PhotoPoint) : MaskShape {
    override val kind get() = MaskKind.Linear
}

/** All of the effect in an ellipse and none outside of it, less and less in the outer [feather] percent; with [invert] the other way round. */
data class RadialGradient(
    val center: PhotoPoint,
    val rx: Double,
    val ry: Double,
    /** Clockwise, in degrees. */
    val angle: Double,
    val feather: Double,
    /** This app cannot set it, but keeps it. */
    val invert: Boolean = false,
) : MaskShape {
    override val kind get() = MaskKind.Radial
}

/** Painted by hand, each stroke on top of those before it. */
data class Painted(val strokes: List<BrushStroke> = emptyList()) : MaskShape {
    override val kind get() = MaskKind.Brush
}

data class BrushStroke(
    val points: List<PhotoPoint>,
    /** The radius, in parts of the photo's longer side. */
    val size: Double,
    val feather: Double,
    val flow: Double,
    val erase: Boolean = false,
    // this app cannot set these, but keeps them
    val density: Double = 100.0,
    val autoMask: Boolean = false,
    val pressure: List<Double> = emptyList(),
)

/** What the next stroke is made with. */
data class MaskBrush(val size: Double = radiusOf(BrushSize.default), val feather: Double = BrushFeather.default, val flow: Double = BrushFlow.default)

/** The engine finds it on the photo by itself. */
data class OtherShape(override val kind: MaskKind?) : MaskShape

/** What a further shape does with those before it, by its name in the engine. */
enum class MaskOp(val id: String) { Add("add"), Subtract("subtract"), Intersect("intersect") }

data class MaskPart(val shape: MaskShape, val op: MaskOp = MaskOp.Add)

data class Mask(
    val id: Long,
    /** Null for the engine's own, which is English and says no more than the [id]. */
    val name: String?,
    val parts: List<MaskPart>,
    /** Its own sliders; those that are not here are at 0. */
    val adjust: Map<String, Double> = emptyMap(),
)

const val MASK_NAME_LENGTH = 100

/** What a mask can be called when this [text] is typed. Null when the engine would not take it. */
fun maskName(text: String) = text.trim().takeIf { it.codePointCount(0, it.length) in 1..MASK_NAME_LENGTH }

/** Null for the name the engine gives it itself. */
private fun ownName(id: Long, name: String) = name.takeIf { it != "Mask $id" }

private const val MASK_PREFIX = "mask."

const val MASK_FEATHER = "mask.feather"
const val BRUSH_SIZE = "mask.brush.size"
const val BRUSH_FEATHER = "mask.brush.feather"
const val BRUSH_FLOW = "mask.brush.flow"

/** Stands for the shape of a mask where a slider has the name of its adjustment. */
const val MASK_SHAPE = "mask.shape"

fun isOfMask(control: String) = control.startsWith(MASK_PREFIX)
private fun isOfShape(control: String) = control == MASK_FEATHER
private fun isOfBrush(control: String) = control.startsWith("mask.brush.")

/** By their name in the engine after the [MASK_PREFIX]. It has no list of them: the numbers are the ones its command keeps them in. */
private fun adjustment(name: String, track: String = "plain") = ControlSpec(MASK_PREFIX + name, -100.0, 100.0, 0.0, 1.0, 0, Track(track))
private val Adjustments = listOf(
    ControlSpec(MASK_PREFIX + "exposure", -4.0, 4.0, 0.0, 0.01, 2),
    adjustment("contrast"), adjustment("highlights"), adjustment("shadows"), adjustment("whites"), adjustment("blacks"),
    // the change from the photo's white balance, not kelvin: also for a raw photo
    adjustment("temp", "temp"), adjustment("tint", "tint"), adjustment("saturation"),
    adjustment("texture"), adjustment("clarity"), adjustment("dehaze"),
    adjustment("sharpness"), adjustment("noise"),
)

private val Feather = ControlSpec(MASK_FEATHER, 0.0, 100.0, 50.0, 1.0, 0)
private val BrushSize = ControlSpec(BRUSH_SIZE, 1.0, 100.0, 45.0, 1.0, 0)
private val BrushFeather = ControlSpec(BRUSH_FEATHER, 0.0, 100.0, 50.0, 1.0, 0)
private val BrushFlow = ControlSpec(BRUSH_FLOW, 1.0, 100.0, 100.0, 1.0, 0)

private fun MaskShape.with(values: Map<String, Double>): MaskShape = if (this is RadialGradient) copy(feather = values[MASK_FEATHER] ?: feather) else this

/** The masks of a photo and what the Mask tool is at. */
data class Masks(
    val all: List<Mask> = emptyList(),
    val frame: PhotoFrame = PhotoFrame(),
    /** False until the photo on the screen has this [frame]. */
    val placed: Boolean = false,
    /** The [Mask.id] that was chosen last. It can be gone, as after an undo. */
    val chosen: Long? = null,
    /** Which of its parts was; null for the last one. */
    val chosenPart: Int? = null,
    val brush: MaskBrush = MaskBrush(),
    /** The next stroke takes away, where there is something to take away. */
    val erasing: Boolean = false,
    /** What the [mask] takes in is red on the photo, for as long as the tool is open. */
    val shown: Boolean = false,
) {
    /** One is selected wherever there are any. */
    val mask get() = all.firstOrNull { it.id == chosen } ?: all.lastOrNull()
    val partIndex get() = mask?.parts.orEmpty().lastIndex.let { min(chosenPart ?: it, it) }
    val shape get() = mask?.parts?.getOrNull(partIndex)?.shape

    /** The one the engine paints red. */
    val overlay get() = mask?.id?.takeIf { shown }

    /** The engine takes the first part as it is: one that takes away from others would be all of the mask. */
    val canDeletePart get() = mask?.parts.orEmpty().run { partIndex > 0 || getOrNull(1)?.op.let { it == null || it == MaskOp.Add } }

    /** What a finger on the photo changes. */
    val target get() = Triple(mask?.id, partIndex, shape)

    /** What the engine gives the next one. */
    val nextId get() = (all.maxOfOrNull { it.id } ?: 0) + 1

    /** The sliders of the [mask] and its [shape]. */
    val controls: Map<String, Control>
        get() {
            val adjust = mask?.let { mask -> Adjustments.map { Control(it, mask.adjust[it.id] ?: 0.0) } }.orEmpty()
            val shaped = when (val shape = shape) {
                is RadialGradient -> listOf(Control(Feather, shape.feather))
                is Painted -> listOf(Control(BrushSize, sizeOf(brush.size)), Control(BrushFeather, brush.feather), Control(BrushFlow, brush.flow))
                else -> emptyList()
            }
            return (adjust + shaped).associateBy { it.spec.id }
        }

    val erases get() = erasing && (shape as? Painted)?.strokes?.isNotEmpty() == true

    /** The next one, from there on. */
    fun stroke(from: PhotoPoint) = BrushStroke(listOf(from), brush.size, brush.feather, brush.flow, erases)

    private fun changed(change: (Mask) -> Mask) = mask?.let { mask -> copy(all = all.map { if (it === mask) change(it) else it }) } ?: this

    /** With other [values] of its [controls]. */
    fun with(values: Map<String, Double>): Masks = when {
        values.keys.all(::isOfBrush) -> copy(
            brush = brush.copy(
                size = values[BRUSH_SIZE]?.let(::radiusOf) ?: brush.size, feather = values[BRUSH_FEATHER] ?: brush.feather, flow = values[BRUSH_FLOW] ?: brush.flow,
            ),
        )
        values.keys.all(::isOfShape) -> shape?.let { with(it.with(values)) } ?: this
        else -> changed { it.copy(adjust = it.adjust + values) }
    }

    fun with(shape: MaskShape) = changed { mask -> mask.copy(parts = mask.parts.mapIndexed { index, part -> if (index == partIndex) part.copy(shape = shape) else part }) }

    /** With a new [mask], which is the chosen one. */
    fun plus(shape: MaskShape) = copy(all = all + Mask(nextId, null, listOf(MaskPart(shape))), chosen = nextId, chosenPart = null, erasing = false)

    /** With another part of the chosen one. */
    fun plus(part: MaskPart) = changed { it.copy(parts = it.parts + part) }.copy(chosenPart = null, erasing = false)

    /** Without the chosen part. The last one takes the mask along. */
    fun withoutPart() = (if (mask?.parts.orEmpty().size > 1) changed { it.copy(parts = it.parts.filterIndexed { index, _ -> index != partIndex }) } else withoutMask()).copy(erasing = false)
    fun withoutMask() = copy(all = all.filter { it !== mask }, chosenPart = null, erasing = false)

    fun renamed(id: Long, name: String) = copy(all = all.map { if (it.id == id) it.copy(name = ownName(id, name)) else it })

    /** What an edit of the [controls] changes in the engine. Null for the brush: that is for the next stroke only. */
    fun localEdit(controls: Set<String>): LocalEdit? = mask?.takeUnless { controls.all(::isOfBrush) }?.let { mask ->
        if (controls.all(::isOfShape)) {
            val part = partIndex
            shape?.let { shape -> LocalEdit { editor, photoId, values, drag -> editor.setShape(photoId, mask.id, part, shape.with(values), drag) } }
        } else {
            LocalEdit { editor, photoId, values, drag ->
                val named = JSONObject(values.mapKeys { it.key.removePrefix(MASK_PREFIX) })
                editor.execute(photoId, "mask.adjust", JSONObject().put("id", mask.id).put("values", named).putOpt("interaction", drag).toString())
            }
        }
    }

    /** As the engine has it now. */
    fun reloaded(engine: Masks): Masks {
        val read = copy(all = engine.all, frame = engine.frame, placed = placed && frame == engine.frame)
        val (before, after) = mask?.parts.orEmpty() to read.mask?.takeIf { it.id == mask?.id }?.parts.orEmpty()
        /** Where the chosen part is now: an undo can have brought one back in front of it. Null when it is not there. */
        val part = if (after.size == before.size) partIndex else after.indexOf(before.getOrNull(partIndex)).takeIf { it >= 0 }
        val next = read.copy(chosenPart = if (chosenPart == null || after.isEmpty()) null else part ?: chosenPart)
        // the switch goes where nothing is left to erase, and is not on when it comes back
        return next.copy(erasing = next.erases && next.partIndex == part)
    }
}

/** A new one in the middle of [seen], the part of the photo that is on the screen. */
fun newShape(kind: MaskKind, frame: PhotoFrame, seen: CropRect): MaskShape {
    fun at(x: Double, y: Double) = frame.onPhoto(seen.left + x * seen.width, seen.top + y * seen.height)
    fun distance(from: PhotoPoint, to: PhotoPoint) = frame.size.run { hypot((to.x - from.x) * width, (to.y - from.y) * height) / max(width, height) }
    val (wide, high) = distance(at(0.0, 0.5), at(1.0, 0.5)) to distance(at(0.5, 0.0), at(0.5, 1.0))
    // on a small piece of the photo it is still so large that it can be held and changed
    val least = 0.012
    return when (kind) {
        MaskKind.Brush -> Painted()
        MaskKind.Sky, MaskKind.Subject -> OtherShape(kind)
        // where the engine has them on a photo that is not cropped
        MaskKind.Linear -> if (0.35 * high > least) LinearGradient(at(0.5, 0.25), at(0.5, 0.6)) else LinearGradient(at(0.5, 0.5 - least / 2 / high), at(0.5, 0.5 + least / 2 / high))
        MaskKind.Radial -> RadialGradient(
            at(0.5, 0.5), max(0.23 * wide, least), max(0.23 * high, least),
            // upright on the screen
            angle = -frame.crop.angle, feather = Feather.default,
        )
    }
}

/** Only what the engine has: [Masks.reloaded] takes it over. */
fun EditorInterface.masks(photoId: ULong): Masks {
    val masks = JSONObject(execute(photoId, "develop.get", "{}")).getJSONArray("masks").objects().map { mask ->
        val adjust = mask.getJSONObject("adjust")
        Mask(
            mask.getLong("id"),
            ownName(mask.getLong("id"), mask.getString("name")),
            mask.getJSONArray("components").objects().map { part ->
                MaskPart(part.getJSONObject("shape").maskShape(), MaskOp.entries.firstOrNull { it.id == part.getString("op") } ?: MaskOp.Add)
            },
            Adjustments.associate { it.id to adjust.getDouble(it.id.removePrefix(MASK_PREFIX)) }.filterValues { it != 0.0 },
        )
    }
    return Masks(masks, frame(photoId, PointSpace.MASK))
}

private fun JSONObject.maskShape(): MaskShape = when (val kind = MaskKind.entries.firstOrNull { it.id == getString("kind") }) {
    MaskKind.Brush -> Painted(getJSONArray("strokes").objects().map { it.stroke() })
    MaskKind.Linear -> LinearGradient(point("start"), point("end"))
    // one without a width could not be held
    MaskKind.Radial -> RadialGradient(point("center"), getDouble("rx").coerceAtLeast(0.001), getDouble("ry").coerceAtLeast(0.001), getDouble("angle"), getDouble("feather"), getBoolean("invert"))
    MaskKind.Sky, MaskKind.Subject, null -> OtherShape(kind)
}

private fun JSONObject.stroke() = BrushStroke(
    getJSONArray("points").objects().map { PhotoPoint(it.getDouble("x"), it.getDouble("y")) },
    getDouble("size"), getDouble("feather"), getDouble("flow"), getBoolean("erase"), getDouble("density"), getBoolean("auto_mask"),
    optJSONArray("pressure")?.run { List(length(), ::getDouble) }.orEmpty(),
)

private fun BrushStroke.json() = JSONObject()
    .put("points", JSONArray(points.map { it.json() })).put("size", size).put("feather", feather).put("flow", flow).put("erase", erase)
    .put("density", density).put("auto_mask", autoMask).put("pressure", JSONArray(pressure))

private fun JSONObject.point(name: String) = getJSONObject(name).run { PhotoPoint(getDouble("x"), getDouble("y")) }
private fun PhotoPoint.json() = JSONObject().put("x", x).put("y", y)

/** Null where the engine needs no more than the kind. */
private fun MaskShape.json(): JSONObject? = when (this) {
    is Painted -> JSONObject().put("strokes", JSONArray(strokes.map { it.json() }))
    is LinearGradient -> JSONObject().put("start", start.json()).put("end", end.json())
    is RadialGradient ->
        JSONObject().put("center", center.json()).put("rx", rx).put("ry", ry).put("angle", angle).put("feather", feather).put("invert", invert)
    is OtherShape -> null
}?.put("kind", kind?.id)

private const val NEW_PREFIX = "mask new "
const val MASK_DELETE_LABEL = "mask delete"
const val MASK_RENAME_LABEL = "mask rename"
const val MASK_PART_DELETE_LABEL = "mask part delete"
const val MASK_SHAPE_LABEL = "mask shape"
const val MASK_PAINT_LABEL = "mask paint"
const val MASK_ERASE_LABEL = "mask erase"

private fun partLabel(op: MaskOp, kind: MaskKind) = "mask ${op.id} ${kind.id}"

/** The kind that a step added, and what as; null for a mask of its own. */
fun readMaskLabel(label: String): Pair<MaskKind, MaskOp?>? =
    MaskKind.entries.firstNotNullOfOrNull { kind ->
        if (label == NEW_PREFIX + kind.id) kind to null else MaskOp.entries.firstOrNull { label == partLabel(it, kind) }?.let { kind to it }
    }

/** One step in the history. The mask gets the number that [Masks.nextId] says. */
fun EditorInterface.addMask(photoId: ULong, kind: MaskKind, shape: MaskShape) = step(photoId, NEW_PREFIX + kind.id) {
    val mask = JSONObject(execute(photoId, "mask.add", JSONObject().put("kind", kind.id).toString())).getLong("activeMask")
    if (shape.json() != null) setShape(photoId, mask, 0, shape)
}

/** One step in the history. The [mask] has as many parts as [count] says before it. */
fun EditorInterface.addPart(photoId: ULong, mask: Long, count: Int, op: MaskOp, kind: MaskKind, shape: MaskShape) = step(photoId, partLabel(op, kind)) {
    execute(photoId, "mask.addComponent", JSONObject().put("id", mask).put("op", op.id).put("kind", kind.id).toString())
    if (shape.json() != null) setShape(photoId, mask, count, shape)
}

/** Within a [drag] this only shows, see [setControls]. */
fun EditorInterface.setShape(photoId: ULong, mask: Long, part: Int, shape: MaskShape, drag: Long? = null) {
    execute(photoId, "mask.update", JSONObject().put("id", mask).put("component", part).put("shape", shape.json()).putOpt("interaction", drag).toString())
}

/** The [name] is one that [maskName] gives. */
fun EditorInterface.renameMask(photoId: ULong, mask: Long, name: String) = step(photoId, MASK_RENAME_LABEL) {
    execute(photoId, "mask.rename", JSONObject().put("id", mask).put("name", name).toString())
    Unit
}

/** With its last [part] the mask is gone too. */
fun EditorInterface.deletePart(photoId: ULong, mask: Long, part: Int) = step(photoId, MASK_PART_DELETE_LABEL) {
    execute(photoId, "mask.component", JSONObject().put("id", mask).put("component", part).put("action", "delete").toString())
    Unit
}

fun EditorInterface.deleteMask(photoId: ULong, mask: Long) = step(photoId, MASK_DELETE_LABEL) {
    execute(photoId, "mask.delete", JSONObject().put("id", mask).toString())
    Unit
}
