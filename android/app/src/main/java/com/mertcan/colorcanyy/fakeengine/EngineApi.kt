package com.mertcan.colorcanyy.fakeengine

// Temporary: the bridge API of docs/android.md section 6.1, until the bridge generates the same names in
// com.mertcan.colorcanyy.engine. Then this package is deleted and only the import lines of its users change.

interface EditorInterface {
    fun importPhoto(path: String): ImportResult
    fun photos(): List<PhotoInfo>
    fun photo(photoId: ULong): PhotoInfo
    fun deletePhotos(photoIds: List<ULong>)

    fun renderPreview(request: PreviewRequest): PixelImage
    fun thumbnail(photoId: ULong, longEdge: UInt): PixelImage
    fun trimMemory()

    /** Null when full size fits. */
    fun maxExportLongEdge(photoId: ULong): UInt?
    fun exportPhoto(photoId: ULong, settings: ExportSettings, outputDir: String, listener: ExportListener): ExportedFile

    fun execute(photoId: ULong?, command: String, paramsJson: String): String
}

data class PhotoInfo(
    var id: ULong,
    var fileName: String,
    var width: UInt,
    var height: UInt,
    var isRaw: Boolean,
    var favorite: Boolean,
    var edited: Boolean,
    var revision: ULong,
)

data class ImportResult(var photo: PhotoInfo, var alreadyInLibrary: Boolean)

data class PreviewRequest(var photoId: ULong, var maxWidth: UInt, var maxHeight: UInt, var draft: Boolean)

data class PixelImage(var width: UInt, var height: UInt, var rgba: ByteArray)

enum class ExportFormat { JPEG, PNG, WEBP }
enum class ExportMetadata { ALL, ALL_EXCEPT_CAMERA, NONE }
enum class ExportStage { RENDERING, SAVING }

data class ExportSettings(
    var format: ExportFormat,
    var quality: UInt,
    var longEdge: UInt?,
    var metadata: ExportMetadata,
    var removeLocation: Boolean = true,
)

data class ExportedFile(var path: String, var fileName: String, var mimeType: String, var width: UInt, var height: UInt)

interface ExportListener {
    /** false cancels the export. */
    fun onStage(stage: ExportStage): Boolean
}

sealed class EditorException(message: String) : Exception(message) {
    class InvalidRequest(message: String) : EditorException(message)
    class NotSaved(message: String) : EditorException(message)
    class LibraryInUse(message: String) : EditorException(message)
    class Unsupported(message: String) : EditorException(message)
    class TooLarge(message: String) : EditorException(message)
    class Corrupt(message: String) : EditorException(message)
    class OutOfMemory(message: String) : EditorException(message)
    class StorageFull(message: String) : EditorException(message)
    class Cancelled(message: String) : EditorException(message)
    class Internal(message: String) : EditorException(message)
}
