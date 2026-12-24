package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.fakeengine.EditorException
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.export.ExportHost
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.text
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlinx.coroutines.delay

/** The photo, as large as fits. The tools come in the later phases. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(viewModel: EditorViewModel, exportViewModel: ExportViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    var exporting by rememberSaveable { mutableStateOf(false) }

    val startExport = {
        snackbars.currentSnackbarData?.dismiss() // the sheet waits for the message about the last export
        exporting = true
    }

    if (state.gone) LaunchedEffect(Unit) { onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconAction(R.drawable.ic_arrow_back, R.string.back, onClick = onBack) },
                actions = { TextButton(startExport, enabled = state.photo != null) { Text(stringResource(R.string.export)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).onSizeChanged { viewModel.fit(it.width, it.height) },
            contentAlignment = Alignment.Center,
        ) {
            state.image?.let {
                Image(it.asImageBitmap(), state.photo?.fileName, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            if (state.loading && !state.opened) Loading(isRaw = state.photo?.isRaw == true)
            if (state.loading && state.opened) Refreshing(Modifier.align(Alignment.TopCenter))
        }
    }

    state.photo?.let { ExportHost(it, exportViewModel, open = exporting, snackbars, onClose = { exporting = false }) }
    state.error?.let { ErrorDialog(it, onRetry = viewModel::retry, onBack = onBack) }
}

@Composable
private fun Loading(isRaw: Boolean) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1000)
        slow = true
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
        val opening = stringResource(R.string.editor_loading)
        CircularProgressIndicator(Modifier.semantics { contentDescription = opening })
        if (isRaw && slow) Text(stringResource(R.string.editor_loading_raw), color = MaterialTheme.colorScheme.onSurface)
    }
}

/** A thin line over the photo, once a new preview takes long. */
@Composable
private fun Refreshing(modifier: Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        slow = true
    }
    if (slow) LinearProgressIndicator(modifier.fillMaxWidth().clearAndSetSemantics { })
}

@Composable
private fun ErrorDialog(error: EditorException, onRetry: () -> Unit, onBack: () -> Unit) {
    // trying again cannot help with a file that is damaged, too large or of an unknown kind
    val final = error is EditorException.Corrupt || error is EditorException.TooLarge || error is EditorException.Unsupported
    AlertDialog(
        onDismissRequest = onBack,
        text = { Text(stringResource(error.text)) },
        confirmButton = { if (!final) TextButton(onRetry) { Text(stringResource(R.string.try_again)) } },
        dismissButton = { TextButton(onBack) { Text(stringResource(R.string.back)) } },
    )
}
