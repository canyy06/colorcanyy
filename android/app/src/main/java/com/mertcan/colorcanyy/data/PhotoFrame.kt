package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.ImagePoint
import com.mertcan.colorcanyy.engine.PointSpace
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Where the photo on the screen lies on the whole one, which the tools count on: that one is not cropped, turned or bent straight. */
data class PhotoFrame(
    /** What is shown of it: a lens correction can leave less than the photo's own crop. */
    val crop: Crop = Crop(),
    /** Of the whole photo. */
    val size: PhotoSize = PhotoSize(1.0, 1.0),
    /** Null when the crop says it all. */
    private val lens: Lens? = null,
) {
    /** A straight line on the whole photo is none on the screen. */
    val isBent get() = lens != null

    /** Where on the whole photo is what shows at [x], [y]; both from 0 to 1, and beyond that beside the photo. */
    fun onPhoto(x: Double, y: Double): PhotoPoint = lens?.onPhoto(x, y) ?: crop.onPhoto(x, y, size).let { (x, y) -> PhotoPoint(x, y) }

    /** Like [onPhoto], but no farther beside the photo than the [Lens.reach]. */
    fun inReach(x: Double, y: Double): PhotoPoint {
        val reach = lens?.reach ?: return onPhoto(x, y)
        return onPhoto(x.coerceIn(-reach, 1 + reach), y.coerceIn(-reach, 1 + reach))
    }

    /** The other way round. Null where the correction of the lens has no place for it: beside the photo or, with a strong one, in its corners. */
    fun onShown(point: PhotoPoint): PhotoPoint? =
        if (lens != null) lens.onShown(point) else crop.onShown(point.x, point.y, size).let { (x, y) -> PhotoPoint(x, y) }
}

/** What the correction of a lens does to places, which only the engine knows. A finger and a drawing cannot wait for it: they get by with a table. */
data class Lens(
    private val toPhoto: Places,
    private val toShown: Places,
    /**
     * A brush can go so far beside the photo, in parts of what is shown of it. The correction ends somewhere out there, and a place
     * beyond that is another one for the engine: it would paint across the photo to it.
     */
    val reach: Double,
) {
    fun onPhoto(x: Double, y: Double) = toPhoto.at(x, y)
    fun onShown(point: PhotoPoint) = toShown.at(point.x, point.y)
}

private const val CELLS = 48
/** Fingers and handles also go a little way beside the photo: by so many of the cells. */
private const val BESIDE = 8

/** Where the points of a grid over [area] go, row by row. Between them it is nearly straight. */
data class Places(private val area: CropRect, private val points: List<PhotoPoint?>) {
    fun at(x: Double, y: Double): PhotoPoint? {
        val (column, row) = (x - area.left) / area.width * CELLS to (y - area.top) / area.height * CELLS
        val (left, top) = floor(column).toInt().coerceIn(0, CELLS - 1) to floor(row).toInt().coerceIn(0, CELLS - 1)
        fun point(x: Int, y: Int) = points[(top + y) * (CELLS + 1) + left + x]
        val (a, b) = (point(0, 0) ?: return null) to (point(1, 0) ?: return null)
        val (c, d) = (point(0, 1) ?: return null) to (point(1, 1) ?: return null)
        // beside the grid it goes on as at its edge
        val (across, down) = column - left to row - top
        val (u, v) = across.coerceIn(0.0, 1.0) to down.coerceIn(0.0, 1.0)
        fun of(a: Double, b: Double, c: Double, d: Double) =
            (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v +
                (across - u) * ((b - a) * (1 - v) + (d - c) * v) + (down - v) * ((c - a) * (1 - u) + (d - b) * u)
        return PhotoPoint(of(a.x, b.x, c.x, d.x), of(a.y, b.y, c.y, d.y))
    }
}

private fun grid(area: CropRect, cells: Int) = (0..cells).flatMap { row ->
    (0..cells).map { column -> ImagePoint(area.left + area.width * column / cells, area.top + area.height * row / cells) }
}

/** Where a corrected photo would have empty edges, the engine shows a smaller piece around the same middle. */
private fun EditorInterface.shownCrop(photoId: ULong, crop: Crop, size: PhotoSize): Crop {
    fun diagonal(from: Pair<Double, Double>, to: Pair<Double, Double>) = hypot((to.first - from.first) * size.width, (to.second - from.second) * size.height)
    val (start, end) = toPhoto(photoId, listOf(ImagePoint(0.0, 0.0), ImagePoint(1.0, 1.0)), PointSpace.RETOUCH).map { it.x to it.y }
    val part = diagonal(start, end) / diagonal(crop.onPhoto(0.0, 0.0, size), crop.onPhoto(1.0, 1.0, size))
    return if (abs(part - 1) < 1e-6) crop else crop.copy(rect = with(crop.rect) { CropRect.around(centerX, centerY, width * part, height * part) })
}

/** How the photo is shown now. Points on it are for the commands of this [space]. */
fun EditorInterface.frame(photoId: ULong, space: PointSpace): PhotoFrame {
    val crop = crop(photoId)
    val size = photo(photoId).let { crop.size(it.width.toInt(), it.height.toInt()) }
    val plain = PhotoFrame(shownCrop(photoId, crop, size), size)
    val cell = 1.0 / (CELLS - 2 * BESIDE)
    val shown = (BESIDE * cell).let { CropRect(-it, -it, 1 + it, 1 + it) }
    val probes = grid(shown, 4)
    val isPlain = toPhoto(photoId, probes, space).zip(probes).all { (point, at) -> plain.onPhoto(at.x, at.y).run { abs(x - point.x) < 1e-5 && abs(y - point.y) < 1e-5 } }
    if (isPlain) return plain
    val places = grid(shown, CELLS)
    val onPhoto = toPhoto(photoId, places, space)
    val stray = toScreen(photoId, onPhoto, space).zip(places) { back, place -> back == null || hypot(back.x - place.x, back.y - place.y) > 0.01 }
    /** How many cells there are to the edge of the grid. */
    fun edge(index: Int) = (index / (CELLS + 1) to index % (CELLS + 1)).let { (row, column) -> minOf(row, column, CELLS - row, CELLS - column) }
    // one cell less: between two places that are right there can be one that is not
    val reach = stray.indices.filter(stray::get).maxOfOrNull(::edge).let { if (it == null) BESIDE else BESIDE - it - 2 }.coerceAtLeast(0) * cell
    // a strong perspective has places far beside the photo in the empty corners of the screen
    val photo = CropRect(
        max(onPhoto.minOf { it.x }, shown.left), max(onPhoto.minOf { it.y }, shown.top), min(onPhoto.maxOf { it.x }, shown.right), min(onPhoto.maxOf { it.y }, shown.bottom),
    )
    val onShown = toScreen(photoId, grid(photo, CELLS), space)
    return plain.copy(lens = Lens(Places(shown, onPhoto.map { PhotoPoint(it.x, it.y) }), Places(photo, onShown.map { it?.run { PhotoPoint(x, y) } }), reach))
}
