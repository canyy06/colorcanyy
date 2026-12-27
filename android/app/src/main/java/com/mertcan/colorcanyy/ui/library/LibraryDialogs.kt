package com.mertcan.colorcanyy.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.ImportSummary
import com.mertcan.colorcanyy.ui.QuestionDialog
import com.mertcan.colorcanyy.ui.text
import com.mertcan.colorcanyy.ui.theme.Spacing

@Composable
fun RemoveDialog(count: Int, onRemove: () -> Unit, onClose: () -> Unit) = QuestionDialog(
    question = pluralStringResource(R.plurals.remove_question, count, count),
    explanation = pluralStringResource(R.plurals.remove_explanation, count),
    action = R.string.remove,
    onConfirm = onRemove,
    onClose = onClose,
    actionColor = MaterialTheme.colorScheme.error,
)

/** Shows [notice] as a dialog when it needs attention and as a snackbar otherwise; [onShown] is called when it is gone, or its screen is. */
@Composable
fun NoticeHost(notice: Notice?, snackbars: SnackbarHostState, onUndo: (Notice.LeftAlbum) -> Unit = {}, onShown: (Notice) -> Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    if (notice == null) {
        // Android can give the open list back without the import it was about
        LaunchedEffect(Unit) { details = false }
        return
    }
    val resources = LocalResources.current
    val summary = (notice as? Notice.Imported)?.summary
    val onlyFailure = summary?.failures?.singleOrNull()?.reason?.takeIf { summary.added + summary.alreadyThere == 0 }
    val close = {
        details = false
        onShown(notice)
    }
    when {
        summary != null && details -> {
            val title = if (summary.withoutMarks.isEmpty()) R.string.import_details_title else R.string.import_details
            DetailsDialog(stringResource(title), summary.details(resources), close)
        }
        summary != null && summary.failures.any { it.reason == FailureReason.StorageFull } -> StorageFullDialog(summary, close)
        onlyFailure != null && !onlyFailure.passes -> MessageDialog(stringResource(onlyFailure.message), close)
        else -> {
            LaunchedEffect(notice) {
                try {
                    val result = when (notice) {
                        is Notice.Failed -> snackbars.showSnackbar(resources.getString(notice.error.text))
                        is Notice.RemovalNotSaved ->
                            snackbars.showSnackbar(resources.getQuantityString(R.plurals.remove_not_saved, notice.count), duration = SnackbarDuration.Long)
                        is Notice.Done -> snackbars.showSnackbar(resources.getString(notice.text))
                        is Notice.InAlbum ->
                            snackbars.showSnackbar(resources.getString(if (notice.added > 0) R.string.album_added else R.string.album_already_there, notice.name))
                        is Notice.LeftAlbum -> snackbars.showSnackbar(
                            message = resources.getQuantityString(R.plurals.album_left, notice.photos.size, notice.photos.size),
                            actionLabel = resources.getString(R.string.undo),
                            duration = SnackbarDuration.Long,
                        )
                        is Notice.Imported -> snackbars.showSnackbar(
                            message = if (onlyFailure != null) resources.getString(onlyFailure.message) else notice.summary.sentence(resources),
                            actionLabel = if (onlyFailure != null || notice.summary.details(resources).isEmpty()) null else resources.getString(R.string.import_details),
                            duration = SnackbarDuration.Long,
                        )
                    }
                    val pressed = result == SnackbarResult.ActionPerformed
                    if (pressed && notice is Notice.LeftAlbum) onUndo(notice) else details = pressed
                } finally {
                    // also when the screen is left meanwhile: the message must not come back with it
                    if (!details) onShown(notice)
                }
            }
        }
    }
}

@Composable
private fun StorageFullDialog(summary: ImportSummary, onClose: () -> Unit) {
    val message = stringResource(R.string.error_import_storage_full)
    // what was added before the phone filled up stays, so say so
    val mixed = summary.added + summary.alreadyThere > 0
    MessageDialog(if (mixed) summary.sentence(LocalResources.current) + "\n\n" + message else message, onClose)
}

@Composable
fun MessageDialog(message: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.close)) } },
    )
}

/** What became of each: its name, and why. */
@Composable
fun DetailsDialog(title: String, items: List<Pair<String, String>>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                items(items) { (name, why) ->
                    Column {
                        Text(name, color = MaterialTheme.colorScheme.onSurface)
                        Text(why, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.close)) } },
    )
}
