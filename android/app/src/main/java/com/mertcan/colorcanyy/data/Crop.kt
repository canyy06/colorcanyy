package com.mertcan.colorcanyy.data

import android.graphics.Bitmap
import android.graphics.Matrix
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ImagePoint
import com.mertcan.colorcanyy.engine.PointSpace
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject

/** The engine's slider for straightening, in degrees and clockwise. */
const val CROP_ANGLE = "crop.angle"

/** Labels the engine gives itself. */
const val RESET_CROP_LABEL = "Reset Crop"
const val ROTATE_LABEL = "Rotate"
const val FLIP_LABEL = "Flip"

private const val CROP_PREFIX = "crop:"

/** The shorter side of the photo that a crop keeps at least. The engine refuses 0.02. */
private const val SMALLEST = 0.05

/** The pixels of the photo before the crop, the way it is turned. */
data class PhotoSize(val width: Double, val height: Double)

/** Edges as parts of the photo's width and height. */
data class CropRect(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    companion object {
        val Full = CropRect(0.0, 0.0, 1.0, 1.0)

        fun around(x: Double, y: Double, width: Double, height: Double) = CropRect(x - width / 2, y - height / 2, x + width / 2, y + height / 2)
    }
}

/** Width to height; [Original] is the photo's own, whichever way it is turned. */
data class Ratio(val width: Int, val height: Int) {
    val swapped get() = if (this == Original) this else Ratio(height, width)

    companion object {
        val Original = Ratio(0, 0)
    }
}

/** Which part of the frame a finger holds: −1, 0 and 1 for left, neither and right, and for top, neither and bottom. */
data class Handle(val x: Int, val y: Int) {
    companion object {
        /** All of the frame. */
        val Inside = Handle(0, 0)
        val all = (-1..1).flatMap { x -> (-1..1).map { y -> Handle(x, y) } } - Inside
    }
}

/** What a step in the history did to the crop. */
enum class CropEdit { Frame, Ratio, Straighten }

/**
 * How a photo is cropped, as the engine has it: the photo is turned by [angle] about its middle, [rect] is cut out of that,
 * and what is left is mirrored. The corners of the rectangle stay on the photo.
 */
data class Crop(
    val rect: CropRect = CropRect.Full,
    /** Degrees, clockwise. */
    val angle: Double = 0.0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    /** The photo lies on its side, by the button that turns it. */
    val turned: Boolean = false,
    /** What the frame keeps while it is dragged; null when nothing. */
    val ratio: Ratio? = null,
) {
    /** Mirrored once: left turns and angles look the other way round. Mirrored both ways a photo is only turned by half. */
    val mirrored get() = flipH != flipV

    /** The angle as it looks. */
    val shownAngle get() = (if (mirrored) -angle else angle) + 0.0

    /** The photo's size before the crop. */
    fun size(width: Int, height: Int) = if (turned) PhotoSize(height.toDouble(), width.toDouble()) else PhotoSize(width.toDouble(), height.toDouble())

    /** After a finger on [handle] has moved by [x] and [y], in parts of the photo: as far as the frame stays on the photo. */
    fun dragged(handle: Handle, x: Double, y: Double, size: PhotoSize): Crop {
        fun fits(rect: CropRect) = rect.isOn(angle, size)
        if (handle == Handle.Inside) {
            fun moved(x: Double, y: Double) = CropRect(rect.left + x, rect.top + y, rect.right + x, rect.bottom + y)
            val (farX, farY) = farthest(x, y) { toX, toY -> fits(moved(toX, toY)) }
            return copy(rect = moved(farX, farY))
        }
        if (ratio != null) {
            val (width, height) = rect.width * size.width to rect.height * size.height
            // along the diagonal from the corner that stays, or away from the side that stays
            val along = handle.x * x * size.width * width + handle.y * y * size.height * height
            val across = (if (handle.x == 0) 0.0 else width * width) + (if (handle.y == 0) 0.0 else height * height)
            val wanted = (1 + along / across).coerceAtLeast(rect.smallestScale(size))
            // a side grows both ways across, and where one of them is at an edge the other goes on
            val ways = when {
                handle.x == 0 -> listOf(handle, Handle(-1, handle.y), Handle(1, handle.y))
                handle.y == 0 -> listOf(handle, Handle(handle.x, -1), Handle(handle.x, 1))
                else -> listOf(handle)
            }
            return copy(
                rect = ways.fold(rect) { grown, way ->
                    val rest = wanted * rect.width / grown.width - 1
                    grown.scaled(1 + farthest(rest) { fits(grown.scaled(1 + it, way)) }, way)
                },
            )
        }
        val least = SMALLEST * min(size.width, size.height)
        val leastWidth = min(rect.width, least / size.width)
        val leastHeight = min(rect.height, least / size.height)
        fun resized(x: Double, y: Double) = CropRect(
            if (handle.x < 0) min(rect.left + x, rect.right - leastWidth) else rect.left,
            if (handle.y < 0) min(rect.top + y, rect.bottom - leastHeight) else rect.top,
            if (handle.x > 0) maxOf(rect.right + x, rect.left + leastWidth) else rect.right,
            if (handle.y > 0) maxOf(rect.bottom + y, rect.top + leastHeight) else rect.bottom,
        )
        val (farX, farY) = farthest(x, y) { toX, toY -> fits(resized(toX, toY)) }
        return copy(rect = resized(farX, farY))
    }

    /** Larger or smaller on all sides, by a part of the photo. At an edge only the other sides grow. */
    fun resized(by: Double, size: PhotoSize): Crop =
        listOf(-1 to -1, 1 to 1, -1 to 1, 1 to -1).fold(this) { crop, (x, y) -> crop.dragged(Handle(x, y), x * by / 4, y * by / 4, size) }

    /**
     * Turned to what looks like [shown] degrees. Like with the engine, the largest frame of its shape stays the largest, and
     * another keeps its place and gets smaller only where it would leave the photo. The smallest one moves to the middle instead.
     */
    fun straightened(shown: Double, size: PhotoSize): Crop {
        val angle = (if (mirrored) -shown else shown) + 0.0
        val aspect = rect.width * size.width / (rect.height * size.height)
        if (rect.isAt(largest(aspect, this.angle, size))) return copy(rect = largest(aspect, angle, size), angle = angle)
        if (rect.isOn(angle, size)) return copy(angle = angle)
        val smallest = rect.smallestScale(size)
        fun at(scale: Double, toMiddle: Double) = CropRect.around(
            rect.centerX + (0.5 - rect.centerX) * toMiddle, rect.centerY + (0.5 - rect.centerY) * toMiddle, rect.width * scale, rect.height * scale,
        )
        val turned = when {
            at(smallest, 0.0).isOn(angle, size) -> at(smallest + farthest(1 - smallest) { at(smallest + it, 0.0).isOn(angle, size) }, 0.0)
            at(smallest, 1.0).isOn(angle, size) -> at(smallest, 1 - farthest(1.0) { at(smallest, 1 - it).isOn(angle, size) })
            else -> largest(aspect, angle, size)
        }
        return copy(rect = turned, angle = angle)
    }

    /** The largest frame of this shape; without one the frame stays and may take any. */
    fun withRatio(ratio: Ratio?, size: PhotoSize): Crop = when (ratio) {
        null -> copy(ratio = null)
        Ratio.Original -> copy(ratio = ratio, rect = largest(size.width / size.height, angle, size))
        else -> copy(ratio = ratio, rect = largest(ratio.width.toDouble() / ratio.height, angle, size))
    }

    /** To the eye: at an edge the frame gives way by a millionth. */
    fun looksLike(other: Crop) = angle == other.angle && with(other.rect) {
        listOf(left - rect.left, top - rect.top, right - rect.right, bottom - rect.bottom).all { abs(it) < 5e-6 }
    }

    /** By a quarter, to what looks like the left. */
    fun rotatedLeft(): Crop {
        val turned = with(rect) {
            // the engine turns to the left by three turns to the right: with its rounding, or the crop put back would be another one
            if (mirrored) CropRect(1 - bottom, left, 1 - top, right) else CropRect(1 - (1 - top), 1 - right, 1 - (1 - bottom), 1 - left)
        }
        return copy(rect = turned, turned = !this.turned, ratio = ratio?.swapped)
    }

    /** Where on the whole photo is what shows at [x], [y] of the cropped one; all from 0 to 1. */
    fun onPhoto(x: Double, y: Double, size: PhotoSize): Pair<Double, Double> {
        val dx = (rect.left + (if (flipH) 1 - x else x) * rect.width - 0.5) * size.width
        val dy = (rect.top + (if (flipV) 1 - y else y) * rect.height - 0.5) * size.height
        val (sin, cos) = sin(angle / 180 * PI) to cos(angle / 180 * PI)
        return 0.5 + (dx * cos + dy * sin) / size.width to 0.5 + (dy * cos - dx * sin) / size.height
    }

    /** The other way round. What the crop cut off lies outside of 0 to 1. */
    fun onShown(x: Double, y: Double, size: PhotoSize): Pair<Double, Double> {
        val (dx, dy) = (x - 0.5) * size.width to (y - 0.5) * size.height
        val (sin, cos) = sin(angle / 180 * PI) to cos(angle / 180 * PI)
        val shownX = (0.5 + (dx * cos - dy * sin) / size.width - rect.left) / rect.width
        val shownY = (0.5 + (dy * cos + dx * sin) / size.height - rect.top) / rect.height
        return (if (flipH) 1 - shownX else shownX) to (if (flipV) 1 - shownY else shownY)
    }

    /** Says what a step did, and the ratio: the engine keeps only what came of that. */
    fun label(edit: CropEdit) = CROP_PREFIX + listOfNotNull(edit.name, ratio?.width, ratio?.height).joinToString(" ")
}

/** What [Crop.label] was made of; null for any other label. */
fun readCropLabel(label: String): Pair<CropEdit, Ratio?>? {
    if (!label.startsWith(CROP_PREFIX)) return null
    val parts = label.removePrefix(CROP_PREFIX).split(' ')
    val edit = CropEdit.entries.firstOrNull { it.name == parts[0] } ?: return null
    val (width, height) = parts.getOrNull(1)?.toIntOrNull() to parts.getOrNull(2)?.toIntOrNull()
    return edit to if (width == null || height == null) null else Ratio(width, height)
}

/** The shape the frame was given last. */
private fun History.ratio(): Ratio? = labels.take((current ?: -1) + 1).fold(null as Ratio?) { ratio, label ->
    val named = readCropLabel(label)
    when {
        named != null -> named.second
        label == ROTATE_LABEL -> ratio?.swapped
        label == RESET_CROP_LABEL || label == RESET_ALL_LABEL -> null
        else -> ratio
    }
}

/** How the photo is cropped. */
fun EditorInterface.crop(photoId: ULong): Crop {
    val settings = JSONObject(execute(photoId, "develop.get", "{}"))
    val crop = settings.getJSONObject("crop")
    val geometry = crop.getJSONObject("geometry")
    val rect = with(geometry.getJSONObject("rect")) { CropRect(getDouble("x0"), getDouble("y0"), getDouble("x1"), getDouble("y1")) }
    val turned = settings.getString("orientation") in setOf("Transpose", "Rotate90", "Transverse", "Rotate270")
    val read = Crop(rect, geometry.getDouble("angle"), crop.getBoolean("flip_h"), crop.getBoolean("flip_v"), turned)
    val size = photo(photoId).let { read.size(it.width.toInt(), it.height.toInt()) }
    // another app, or settings from another photo, can have given it another shape since
    return read.copy(
        ratio = history(photoId).ratio()?.takeIf {
            val wanted = if (it == Ratio.Original) size.width / size.height else it.width.toDouble() / it.height
            abs(rect.width * size.width / (rect.height * size.height) / wanted - 1) < 1e-3
        },
    )
}

/** The whole rectangle lies on the photo that is turned by [angle] about its middle. */
private fun CropRect.isOn(angle: Double, size: PhotoSize): Boolean {
    val (sin, cos) = sin(angle / 180 * PI) to cos(angle / 180 * PI)
    // the engine allows a millionth
    val (halfWidth, halfHeight) = size.width * (0.5 + 5e-7) to size.height * (0.5 + 5e-7)
    return listOf(left, right).all { x ->
        listOf(top, bottom).all { y ->
            val (dx, dy) = (x - 0.5) * size.width to (y - 0.5) * size.height
            abs(dx * cos + dy * sin) <= halfWidth && abs(dy * cos - dx * sin) <= halfHeight
        }
    }
}

private fun CropRect.isAt(other: CropRect) =
    listOf(left - other.left, top - other.top, right - other.right, bottom - other.bottom).all { abs(it) < 1e-9 }

/** How much smaller the rectangle can get in its shape; 1 when it is as small as it gets. */
private fun CropRect.smallestScale(size: PhotoSize) =
    min(1.0, SMALLEST * min(size.width, size.height) / min(width * size.width, height * size.height))

/** Bigger or smaller away from the side or corner opposite of [handle]. */
private fun CropRect.scaled(by: Double, handle: Handle): CropRect {
    val (width, height) = width * by to height * by
    val x = when (handle.x) { -1 -> right - width / 2; 1 -> left + width / 2; else -> centerX }
    val y = when (handle.y) { -1 -> bottom - height / 2; 1 -> top + height / 2; else -> centerY }
    return CropRect.around(x, y, width, height)
}

/** The largest rectangle about the middle that is [aspect] times as wide as high, on a photo turned by [angle]. */
private fun largest(aspect: Double, angle: Double, size: PhotoSize): CropRect {
    val width = min(size.width, size.height * aspect)
    val height = width / aspect
    val (sin, cos) = abs(sin(angle / 180 * PI)) to abs(cos(angle / 180 * PI))
    val scale = minOf(1.0, size.width / (width * cos + height * sin), size.height / (width * sin + height * cos))
    return CropRect.around(0.5, 0.5, width * scale / size.width, height * scale / size.height)
}

/** As far towards [x] and [y] as [fits] allows, and from there as far as one of them goes on alone, along an edge. */
private fun farthest(x: Double, y: Double, fits: (Double, Double) -> Boolean): Pair<Double, Double> {
    val along = farthest(1.0) { fits(x * it, y * it) }
    val farX = x * along + farthest(x - x * along) { fits(x * along + it, y * along) }
    return farX to y * along + farthest(y - y * along) { fits(farX, y * along + it) }
}

/** As far from 0 to [wanted] as [fits] allows; what fits begins at 0 and has no gaps, as the photo has no holes or dents. */
private fun farthest(wanted: Double, fits: (Double) -> Boolean): Double {
    if (fits(wanted)) return wanted
    var (good, bad) = 0.0 to wanted
    repeat(50) {
        val middle = (good + bad) / 2
        if (fits(middle)) good = middle else bad = middle
    }
    return good
}

/** Within a [drag] this only shows; the engine refuses it as an invalid request when something else has ended the drag. */
fun EditorInterface.setCrop(photoId: ULong, crop: Crop, drag: Long? = null) {
    val rect = with(crop.rect) { JSONArray(listOf(left, top, right, bottom)) }
    execute(photoId, "crop.set", JSONObject().put("rect", rect).put("angle", crop.angle).putOpt("interaction", drag).toString())
}

/** One step with the name [label]. */
private fun EditorInterface.setCropAs(photoId: ULong, crop: Crop, label: String) {
    beginDrag(photoId, label)
    try {
        setCrop(photoId, crop)
    } finally {
        endDrag(photoId)
    }
}

fun EditorInterface.setCrop(photoId: ULong, crop: Crop, edit: CropEdit) = setCropAs(photoId, crop, crop.label(edit))

/**
 * Runs [look] with the photo uncropped. The engine has no command for that: the crop goes and comes back within one drag, which
 * is no step and is not saved.
 */
fun <T> EditorInterface.uncropped(photoId: ULong, crop: Crop, look: () -> T): T {
    if (crop.rect == CropRect.Full && crop.angle == 0.0) return look()
    fun once() = borrowing(photoId, crop) { drag ->
        setCrop(photoId, Crop(), drag)
        look()
    }
    return try {
        once()
    } catch (_: EditorException.InvalidRequest) {
        // removing another photo has ended the drag before it began; if this photo is gone it is the same error again
        once()
    }
}

/** The angle that levels the photo; null when it has no lines to go by. The photo stays as it is. */
fun EditorInterface.levelAngle(photoId: ULong, crop: Crop): Double? = borrowing(photoId, crop) {
    val answer = JSONObject(execute(photoId, "crop.autoStraighten", "{}"))
    if (answer.getBoolean("changed")) answer.getDouble("angle") else null
}

/** Runs [work], which may change the crop, and puts [crop] back. */
private fun <T> EditorInterface.borrowing(photoId: ULong, crop: Crop, work: (drag: Long) -> T): T {
    val label = crop.label(CropEdit.Frame)
    val drag = beginDrag(photoId, label)
    try {
        return work(drag)
    } finally {
        try {
            setCrop(photoId, crop, drag)
            endDrag(photoId)
        } catch (_: EditorException.InvalidRequest) {
            // removing another photo has ended the drag, and made a step of what the crop was then
            setCropAs(photoId, crop, label)
        }
    }
}

/** Gives the photo the white balance that makes grey what is at [x], [y] of the cropped photo; both from 0 to 1. */
fun EditorInterface.pickNeutral(photoId: ULong, x: Double, y: Double) {
    val at = toPhoto(photoId, listOf(ImagePoint(x, y)), PointSpace.MASK).single()
    // as a drag: one that changes nothing, as for the same point again, is no step
    beginDrag(photoId, editLabel(setOf(TEMPERATURE, TINT)))
    try {
        execute(photoId, "develop.wbPick", JSONObject().put("x", at.x).put("y", at.y).toString())
    } finally {
        endDrag(photoId)
    }
}

fun EditorInterface.resetCrop(photoId: ULong) {
    execute(photoId, "crop.reset", "{}")
}

fun EditorInterface.rotate(photoId: ULong, left: Boolean) {
    execute(photoId, if (left) "photo.rotateLeft" else "photo.rotateRight", "{}")
}

/** By quarters, to the right where [degrees] are positive. */
fun Bitmap.turned(degrees: Float): Bitmap = Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { setRotate(degrees) }, false)

fun Bitmap.mirrored(horizontally: Boolean, vertically: Boolean): Bitmap {
    if (!horizontally && !vertically) return this
    return Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { setScale(if (horizontally) -1f else 1f, if (vertically) -1f else 1f) }, false)
}

fun EditorInterface.flip(photoId: ULong, horizontally: Boolean) {
    execute(photoId, if (horizontally) "photo.flipHorizontal" else "photo.flipVertical", "{}")
}
