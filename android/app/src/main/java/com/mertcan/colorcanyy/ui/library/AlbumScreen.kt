package com.mertcan.colorcanyy.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.editor.NameDialog
import com.mertcan.colorcanyy.ui.text

private enum class AlbumQuestion { Name, Delete }

/** The photos of one album; [viewModel] is one for an album, and [library] the one without. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumScreen(viewModel: LibraryViewModel, library: LibraryViewModel, thumbnails: Thumbnails, onOpenPhoto: (ULong) -> Unit, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isAdding = library.state.collectAsStateWithLifecycle().value.importing != null
    val photos = state.photos
    val name = state.albums.firstOrNull { it.id == viewModel.album }?.name.orEmpty()
    var question by rememberSaveable { mutableStateOf<AlbumQuestion?>(null) }

    if (state.gone) {
        val failure = state.notice as? Notice.Failed
        if (failure == null) LaunchedEffect(Unit) { onBack() } else MessageDialog(stringResource(failure.error.text)) { viewModel.noticeShown(failure) }
        return
    }

    PhotoScaffold(
        viewModel = viewModel,
        library = library,
        thumbnails = thumbnails,
        shown = photos,
        grid = rememberLazyGridState(),
        canAdd = !photos.isNullOrEmpty(),
        onOpenPhoto = onOpenPhoto,
        bar = {
            TopAppBar(
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_back, R.string.back, onClick = onBack) },
                actions = {
                    if (!photos.isNullOrEmpty()) TextButton(viewModel::select) { Text(stringResource(R.string.select)) }
                    // not while photos are on their way into it
                    AlbumMenu(enabled = photos != null && !isAdding) { question = it }
                },
            )
        },
        instead = if (photos?.isEmpty() == true && !isAdding) ({ _, addPhotos -> Message(stringResource(R.string.album_empty), R.string.library_add, addPhotos) }) else null,
    )

    when (question) {
        AlbumQuestion.Name -> NameDialog(
            name = name,
            label = R.string.album_name_label,
            onDone = {
                viewModel.renameAlbum(it)
                true
            },
            onClose = { question = null },
        )
        AlbumQuestion.Delete -> DeleteAlbumDialog(name, onDelete = viewModel::deleteAlbum, onClose = { question = null })
        null -> Unit
    }
}

@Composable
private fun AlbumMenu(enabled: Boolean, onAsk: (AlbumQuestion) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconAction(R.drawable.ic_more_vert, R.string.menu_more, enabled = enabled) { open = true }
    DropdownMenu(open, onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        @Composable
        fun Item(@StringRes name: Int, question: AlbumQuestion) = DropdownMenuItem(
            text = { Text(stringResource(name)) },
            onClick = {
                open = false
                onAsk(question)
            },
        )
        Item(R.string.album_rename, AlbumQuestion.Name)
        Item(R.string.album_delete, AlbumQuestion.Delete)
    }
}
