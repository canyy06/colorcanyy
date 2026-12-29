package com.mertcan.colorcanyy.ui.export

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.ExportResult
import com.mertcan.colorcanyy.data.ExportState
import com.mertcan.colorcanyy.engine.DateStamp
import com.mertcan.colorcanyy.engine.PhotoInfo

/** The export sheet while it is [open], and what follows when an export ends: a message, or Android's share menu. */
@Composable
fun ExportHost(
    photo: PhotoInfo,
    viewModel: ExportViewModel,
    open: Boolean,
    snackbars: SnackbarHostState,
    onClose: () -> Unit,
    /** Is drawn on the photo as it shows. */
    stamp: DateStamp? = null,
) {
    val exports by viewModel.exports.collectAsStateWithLifecycle()
    val limit by viewModel.limit.collectAsStateWithLifecycle()
    val done = exports as? ExportState.Done
    val result = done?.result?.takeIf { done.photoId == photo.id }

    fun close() {
        if (result != null) viewModel.resultShown(result)
        onClose()
    }

    if (open) {
        LaunchedEffect(viewModel) { viewModel.loadLimit() }
        if (result == null || result is ExportResult.Failed) ExportSheet(photo, limit, exports, viewModel, stamp, ::close)
    }

    val context = LocalContext.current
    val resources = LocalResources.current
    when {
        done == null -> Unit
        // of another photo, or for a sheet that is gone: there is nobody left to tell
        result == null || (!open && result !is ExportResult.Saved) -> LaunchedEffect(done) { viewModel.resultShown(done.result) }
        result is ExportResult.ReadyToShare -> LaunchedEffect(result) {
            context.share(result.uri, result.mimeType)
            close()
        }
        result is ExportResult.Saved -> LaunchedEffect(result) {
            onClose()
            try {
                val pressed = snackbars.showSnackbar(
                    message = resources.getString(R.string.export_saved),
                    actionLabel = resources.getString(R.string.show),
                    duration = SnackbarDuration.Long, // with an action it would stay for ever
                )
                if (pressed == SnackbarResult.ActionPerformed && !context.show(result.uri, result.mimeType)) {
                    snackbars.showSnackbar(resources.getString(R.string.error_generic))
                }
            } finally {
                viewModel.resultShown(result)
            }
        }
    }
}

private fun Context.share(uri: Uri, mimeType: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        // the share menu shows the photo only when the clip names it too
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null))
}

/** False when no app can show photos, or the photo is not in the gallery any more. */
private fun Context.show(uri: Uri, mimeType: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
