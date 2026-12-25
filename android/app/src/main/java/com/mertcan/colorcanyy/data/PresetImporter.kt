package com.mertcan.colorcanyy.data

import android.net.Uri
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PresetInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PresetImportSummary(
    val added: List<PresetInfo> = emptyList(),
    val alreadyThere: Int = 0,
    /** Of the [added] ones, those that ask for something the app does not have. The rest of them works. */
    val incomplete: List<PresetInfo> = emptyList(),
    val failures: List<ImportFailure> = emptyList(),
    /** They are in the list, but not on disk. */
    val notSaved: Boolean = false,
)

/** Brings the presets of picked files into the list. */
class PresetImporter(private val files: PickedFiles, private val editor: EditorHost, private val scope: CoroutineScope) {
    private val _current = MutableStateFlow<Deferred<PresetImportSummary>?>(null)

    /** Runs whatever is open, and stays here until someone has told what came of it. */
    val current = _current.asStateFlow()

    /** One at a time. */
    fun start(uris: List<Uri>) {
        if (uris.isNotEmpty() && current.value == null) _current.value = scope.async { import(uris) }
    }

    fun told(import: Deferred<PresetImportSummary>) {
        _current.compareAndSet(import, null)
    }

    /** Throws only when the library cannot be opened. A full disk ends the import, and the files left count as failed. */
    suspend fun import(uris: List<Uri>): PresetImportSummary {
        var known = editor.call { it.presets() }.ids // opening removes what an earlier process left in the cache, so it comes before the first copy
        var summary = PresetImportSummary()
        var full = false
        for (uri in uris) {
            val displayName = files.displayName(uri)
            val name = presetFileName(displayName)
            val reason = try {
                when {
                    full -> FailureReason.StorageFull
                    name == null -> FailureReason.Unsupported
                    else -> {
                        val result = files.withCopy(uri, name, MOST_BYTES) { copy -> editor.call { it.importPresets(copy.path) } }
                        summary = summary.copy(
                            added = summary.added + result.imported,
                            alreadyThere = summary.alreadyThere + result.alreadyThere.toInt(),
                            incomplete = summary.incomplete + result.imported.filter { it.id in result.incomplete },
                        )
                        known = known + result.imported.ids
                        null
                    }
                }
            } catch (_: SourceUnavailable) {
                FailureReason.SourceUnavailable
            } catch (_: EditorException.NotSaved) {
                val added = editor.call { it.presets() }.filter { it.id !in known }
                summary = summary.copy(added = summary.added + added, notSaved = true)
                known = known + added.ids
                null
            } catch (e: EditorException) {
                e.reason
            }
            if (reason != null) summary = summary.copy(failures = summary.failures + ImportFailure(name ?: withoutFolders(displayName), reason))
            full = reason == FailureReason.StorageFull
        }
        return summary
    }

    private val List<PresetInfo>.ids get(): Set<String> = mapTo(mutableSetOf()) { it.id }

    private companion object {
        /** Well above what the engine takes, which says so itself: this is for a film that was picked by mistake. */
        const val MOST_BYTES = 16L shl 20
    }
}

/** The name of the copy, which the engine gives to a preset without one. Null when the file is of another kind. */
internal fun presetFileName(displayName: String?): String? {
    val name = withoutFolders(displayName)
    val extension = name.substringAfterLast('.', "").lowercase()
    return if (extension in setOf("lcpreset", "xmp")) "${name.substringBeforeLast('.').asStem(orElse = "preset")}.$extension" else null
}
