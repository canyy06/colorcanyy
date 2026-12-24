package com.mertcan.colorcanyy.ui.export

import com.mertcan.colorcanyy.fakeengine.ExportFormat
import com.mertcan.colorcanyy.fakeengine.ExportMetadata
import com.mertcan.colorcanyy.fakeengine.ExportSettings
import java.io.Serializable
import kotlin.math.min

/** [edge] is the long edge in pixels, null where the option does not fix it. */
enum class SizeOption(val edge: Int? = null) { Full, Large(4096), Medium(2048), Small(1080), Custom }

/** What the user set in the export sheet. The defaults are those of docs/arayuz-tasarimi.md section 5. */
data class ExportChoice(
    val format: ExportFormat = ExportFormat.JPEG,
    /** Null until the user picks one: then it is the largest that fits. */
    val size: SizeOption? = null,
    /** As typed; null until then. */
    val customEdge: String? = null,
    val quality: Int = 90,
    val removeLocation: Boolean = true,
    val removeCamera: Boolean = false,
    val noMetadata: Boolean = false,
) : Serializable

/** Which sizes a photo with a long edge of [photoEdge] pixels can be exported at. [limit] is the engine's `maxExportLongEdge`. */
class ExportSizes(private val photoEdge: Int, limit: Int?) {
    private val largest = min(photoEdge, limit ?: photoEdge)

    /** A ready-made size that is not smaller than the photo would only be full size under another name. */
    val offered: List<SizeOption> = SizeOption.entries.filter {
        if (it == SizeOption.Custom) photoEdge > SMALLEST_CUSTOM || largest < photoEdge else it.edge == null || it.edge < photoEdge
    }

    val customRange: IntRange = min(SMALLEST_CUSTOM, largest)..largest

    fun fits(option: SizeOption): Boolean = when (option) {
        SizeOption.Full -> largest == photoEdge
        SizeOption.Custom -> largest > 0
        else -> option.edge != null && option.edge <= largest
    }

    /** The user's size, or the largest that fits when that is not possible. Null when the memory is not enough for any. */
    fun selected(choice: ExportChoice): SizeOption? =
        choice.size?.takeIf { it in offered && fits(it) } ?: offered.firstOrNull(::fits)

    fun customText(choice: ExportChoice): String = choice.customEdge ?: largest.toString()

    fun isCustomValid(choice: ExportChoice): Boolean = customText(choice).toIntOrNull()?.let { it in customRange } == true

    /** Null while the choice cannot be exported. */
    fun settings(choice: ExportChoice): ExportSettings? {
        val size = selected(choice) ?: return null
        if (size == SizeOption.Custom && !isCustomValid(choice)) return null
        return ExportSettings(
            format = choice.format,
            quality = choice.quality.toUInt(),
            longEdge = if (size == SizeOption.Custom) customText(choice).toUInt() else size.edge?.toUInt(),
            metadata = when {
                choice.noMetadata -> ExportMetadata.NONE
                choice.removeCamera -> ExportMetadata.ALL_EXCEPT_CAMERA
                else -> ExportMetadata.ALL
            },
            removeLocation = choice.removeLocation || choice.noMetadata,
        )
    }

    private companion object {
        const val SMALLEST_CUSTOM = 256
    }
}
