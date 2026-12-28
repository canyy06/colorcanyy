package com.mertcan.colorcanyy.ui.editor

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.PresetImportSummary
import com.mertcan.colorcanyy.ui.library.DetailsDialog
import com.mertcan.colorcanyy.ui.library.MessageDialog
import com.mertcan.colorcanyy.ui.library.passes
import com.mertcan.colorcanyy.ui.text

/** Shows [notice] as a dialog when nothing came of it and trying again does not help, and as a snackbar otherwise. */
@Composable
fun PresetNoticeHost(notice: PresetNotice?, snackbars: SnackbarHostState, onShown: (PresetNotice) -> Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    if (notice == null) {
        // Android can give the open list back without the import it was about
        LaunchedEffect(Unit) { details = false }
        return
    }
    val resources = LocalResources.current
    val summary = (notice as? PresetNotice.Imported)?.summary
    val onlyFailure = summary?.onlyFailure
    val close = {
        details = false
        onShown(notice)
    }
    when {
        summary != null && details -> DetailsDialog(stringResource(R.string.preset_import_details_title), summary.details(resources), close)
        onlyFailure != null && !onlyFailure.passes -> MessageDialog(stringResource(onlyFailure.presetMessage), close)
        else -> LaunchedEffect(notice) {
            try {
                val result = when (notice) {
                    is PresetNotice.Failed -> snackbars.showSnackbar(resources.getString(notice.error.text))
                    is PresetNotice.Done -> snackbars.showSnackbar(resources.getString(notice.text))
                    is PresetNotice.Imported -> snackbars.showSnackbar(
                        notice.summary.sentences(resources),
                        actionLabel = if (onlyFailure != null || notice.summary.details(resources).isEmpty()) null else resources.getString(R.string.import_details),
                        duration = SnackbarDuration.Long,
                    )
                }
                details = result == SnackbarResult.ActionPerformed
            } finally {
                // also when the screen is left meanwhile: the message must not come back with it
                if (!details) onShown(notice)
            }
        }
    }
}

/** Why nothing at all came of the import, when that has one reason. */
private val PresetImportSummary.onlyFailure
    get() = failures.map { it.reason }.distinct().singleOrNull().takeIf { added.isEmpty() && alreadyThere == 0 && !notSaved }

/** What became of the picked files. */
fun PresetImportSummary.sentences(resources: Resources): String {
    fun count(id: Int, n: Int) = resources.getQuantityString(id, n, n)

    onlyFailure?.let { return resources.getString(it.presetMessage) }
    val parts = listOfNotNull(
        if (added.isNotEmpty()) count(R.plurals.preset_import_added, added.size) else resources.getString(R.string.preset_import_none),
        if (alreadyThere > 0) count(R.plurals.preset_import_already_there, alreadyThere) else null,
        if (failures.isNotEmpty()) count(R.plurals.preset_import_failed, failures.size) else null,
    )
    return listOfNotNull(
        if (added.isEmpty() && failures.isEmpty() && alreadyThere > 0) count(R.plurals.preset_import_all_already_there, alreadyThere)
        else resources.getString(R.string.import_sentence, parts.joinToString(resources.getString(R.string.import_part_separator))),
        if (incomplete.isNotEmpty()) count(R.plurals.preset_import_incomplete, incomplete.size) else null,
        if (notSaved) resources.getString(R.string.error_not_saved) else null,
    ).joinToString(" ")
}

private fun PresetImportSummary.details(resources: Resources) =
    failures.map { it.fileName to resources.getString(it.reason.presetMessage) } + incomplete.map { it.name to resources.getString(R.string.preset_incomplete) }

@get:StringRes
private val FailureReason.presetMessage: Int
    get() = when (this) {
        FailureReason.Unsupported, FailureReason.Heic -> R.string.preset_error_unsupported
        FailureReason.TooLarge -> R.string.preset_error_too_large
        FailureReason.Corrupt -> R.string.preset_error_corrupt
        FailureReason.OutOfMemory -> R.string.error_out_of_memory
        FailureReason.StorageFull -> R.string.preset_error_storage_full
        FailureReason.SourceUnavailable -> R.string.preset_error_source_unavailable
        FailureReason.Other -> R.string.error_generic
    }
