package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import kotlin.math.max
import org.json.JSONObject

/** The ways to say where a mask is, by their name in the engine. */
enum class MaskKind(val id: String) { Linear("linear"), Radial("radial") }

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

data class OtherShape(override val kind: MaskKind?) : MaskShape

data class MaskPart(val shape: MaskShape)

data class Mask(
    val id: Long,
    /** Null for the engine's own, which is English and says no more than the [id]. */
    val name: String?,
    val parts: List<MaskPart>,
    /** Its own sliders; those that are not here are at 0. */
    val adjust: Map<String, Double> = emptyMap(),
)

private const val MASK_PREFIX = "mask."

const val MASK_FEATHER = "mask.feather"

/** Stands for the shape of a mask where a slider has the name of its adjustment. */
const val MASK_SHAPE = "mask.shape"

fun isOfMask(control: String) = control.startsWith(MASK_PREFIX)
private fun isOfShape(control: String) = control == MASK_FEATHER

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

private fun MaskShape.with(values: Map<String, Double>): MaskShape = if (this is RadialGradient) copy(feather = values[MASK_FEATHER] ?: feather) else this

/** The masks of a photo and what the Mask tool is at. */
data class Masks(
    val all: List<Mask> = emptyList(),
    val crop: Crop = Crop(),
    /** False until the photo on the screen has this crop. */
    val placed: Boolean = false,
    /** The [Mask.id] that was chosen last. It can be gone, as after an undo. */
    val chosen: Long? = null,
) {
    /** One is selected wherever there are any. */
    val mask get() = all.firstOrNull { it.id == chosen } ?: all.lastOrNull()
    val shape get() = mask?.parts?.lastOrNull()?.shape

    /** What the engine gives the next one. */
    val nextId get() = (all.maxOfOrNull { it.id } ?: 0) + 1

    /** The sliders of the [mask] and its [shape]. */
    val controls: Map<String, Control>
        get() {
            val adjust = mask?.let { mask -> Adjustments.map { Control(it, mask.adjust[it.id] ?: 0.0) } }.orEmpty()
            val feather = (shape as? RadialGradient)?.let { Control(Feather, it.feather) }
            return (adjust + listOfNotNull(feather)).associateBy { it.spec.id }
        }

    private fun changed(change: (Mask) -> Mask) = mask?.let { mask -> copy(all = all.map { if (it === mask) change(it) else it }) } ?: this

    /** With other [values] of its [controls]. */
    fun with(values: Map<String, Double>): Masks =
        if (values.keys.all(::isOfShape)) shape?.let { with(it.with(values)) } ?: this else changed { it.copy(adjust = it.adjust + values) }

    fun with(shape: MaskShape) = changed { mask -> mask.copy(parts = mask.parts.dropLast(1) + mask.parts.takeLast(1).map { it.copy(shape = shape) }) }

    /** What an edit of the [controls] changes in the engine. */
    fun localEdit(controls: Set<String>): LocalEdit? = mask?.let { mask ->
        if (controls.all(::isOfShape)) {
            shape?.let { shape -> LocalEdit { editor, photoId, values, drag -> editor.setShape(photoId, mask.id, mask.parts.lastIndex, shape.with(values), drag) } }
        } else {
            LocalEdit { editor, photoId, values, drag ->
                val named = JSONObject(values.mapKeys { it.key.removePrefix(MASK_PREFIX) })
                editor.execute(photoId, "mask.adjust", JSONObject().put("id", mask.id).put("values", named).putOpt("interaction", drag).toString())
            }
        }
    }

    /** As the engine has it now. */
    fun reloaded(engine: Masks) = copy(all = engine.all, crop = engine.crop, placed = placed && crop == engine.crop)
}

/** A new one in the middle of [seen], the part of the cropped photo that is on the screen. */
fun newShape(kind: MaskKind, crop: Crop, size: PhotoSize, seen: CropRect): MaskShape {
    fun at(x: Double, y: Double) = crop.onPhoto(seen.left + x * seen.width, seen.top + y * seen.height, size).let { (x, y) -> PhotoPoint(x, y) }
    return when (kind) {
        // where the engine has them on a photo that is not cropped
        MaskKind.Linear -> LinearGradient(at(0.5, 0.25), at(0.5, 0.6))
        MaskKind.Radial -> {
            val long = max(size.width, size.height)
            RadialGradient(
                at(0.5, 0.5), 0.23 * seen.width * crop.rect.width * size.width / long, 0.23 * seen.height * crop.rect.height * size.height / long,
                // upright on the screen
                angle = -crop.angle, feather = Feather.default,
            )
        }
    }
}

/** Only what the engine has: [Masks.reloaded] takes it over. */
fun EditorInterface.masks(photoId: ULong): Masks {
    val masks = JSONObject(execute(photoId, "develop.get", "{}")).getJSONArray("masks").objects().map { mask ->
        val adjust = mask.getJSONObject("adjust")
        Mask(
            mask.getLong("id"),
            mask.getString("name").takeIf { it != "Mask ${mask.getLong("id")}" },
            mask.getJSONArray("components").objects().map { MaskPart(it.getJSONObject("shape").maskShape()) },
            Adjustments.associate { it.id to adjust.getDouble(it.id.removePrefix(MASK_PREFIX)) }.filterValues { it != 0.0 },
        )
    }
    return Masks(masks, crop(photoId))
}

private fun JSONObject.maskShape(): MaskShape = when (val kind = MaskKind.entries.firstOrNull { it.id == getString("kind") }) {
    MaskKind.Linear -> LinearGradient(point("start"), point("end"))
    // one without a width could not be held
    MaskKind.Radial -> RadialGradient(point("center"), getDouble("rx").coerceAtLeast(0.001), getDouble("ry").coerceAtLeast(0.001), getDouble("angle"), getDouble("feather"), getBoolean("invert"))
    null -> OtherShape(kind)
}

private fun JSONObject.point(name: String) = getJSONObject(name).run { PhotoPoint(getDouble("x"), getDouble("y")) }
private fun PhotoPoint.json() = JSONObject().put("x", x).put("y", y)

/** Null where the engine needs no more than the kind. */
private fun MaskShape.json(): JSONObject? = when (this) {
    is LinearGradient -> JSONObject().put("start", start.json()).put("end", end.json())
    is RadialGradient ->
        JSONObject().put("center", center.json()).put("rx", rx).put("ry", ry).put("angle", angle).put("feather", feather).put("invert", invert)
    is OtherShape -> null
}?.put("kind", kind?.id)

private const val ADD_PREFIX = "mask add "
const val MASK_DELETE_LABEL = "mask delete"
const val MASK_SHAPE_LABEL = "mask shape"

fun readMaskLabel(label: String): MaskKind? = MaskKind.entries.firstOrNull { ADD_PREFIX + it.id == label }

/** One step in the history. The mask gets the number that [Masks.nextId] says. */
fun EditorInterface.addMask(photoId: ULong, kind: MaskKind, shape: MaskShape) = step(photoId, ADD_PREFIX + kind.id) {
    val mask = JSONObject(execute(photoId, "mask.add", JSONObject().put("kind", kind.id).toString())).getLong("activeMask")
    if (shape.json() != null) setShape(photoId, mask, 0, shape)
}

/** Within a [drag] this only shows, see [setControls]. */
fun EditorInterface.setShape(photoId: ULong, mask: Long, part: Int, shape: MaskShape, drag: Long? = null) {
    execute(photoId, "mask.update", JSONObject().put("id", mask).put("component", part).put("shape", shape.json()).putOpt("interaction", drag).toString())
}

fun EditorInterface.deleteMask(photoId: ULong, mask: Long) = step(photoId, MASK_DELETE_LABEL) {
    execute(photoId, "mask.delete", JSONObject().put("id", mask).toString())
    Unit
}
