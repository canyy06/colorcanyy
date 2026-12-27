package com.mertcan.colorcanyy.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.editor.NameDialog
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.text
import com.mertcan.colorcanyy.ui.theme.Spacing

/** What is asked about the chosen photos. */
private enum class Question { Removal, Album, NewAlbum }

/** What the library and an album have in common: photos, adding some, and what can be done with the chosen ones. */
@Composable
internal fun PhotoScaffold(
    viewModel: LibraryViewModel,
    /** What adds the photos; [viewModel] itself unless that is one for an album. */
    library: LibraryViewModel,
    thumbnails: Thumbnails,
    /** Those of the photos that are to be seen; null until they have been read. */
    shown: List<PhotoInfo>?,
    grid: LazyGridState,
    canAdd: Boolean,
    onOpenPhoto: (ULong) -> Unit,
    /** While nothing is being selected. */
    bar: @Composable () -> Unit,
    /** Below the bar. */
    chips: @Composable () -> Unit = {},
    /** In the place of the photos. */
    instead: (@Composable (padding: PaddingValues, addPhotos: () -> Unit) -> Unit)?,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val adding by library.state.collectAsStateWithLifecycle()
    val canPaste by viewModel.canPaste.collectAsStateWithLifecycle()
    val selection = state.selection
    val snackbars = remember { SnackbarHostState() }
    var question by rememberSaveable { mutableStateOf<Question?>(null) }
    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia()) { library.import(it, into = viewModel.takeIf { it !== library }) }
    val addPhotos = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    // also when coming back from a photo, which may have changed there
    LaunchedEffect(viewModel) { viewModel.refresh() }
    BackHandler(enabled = selection != null, onBack = viewModel::endSelection)
    // Android can give the question back without the selection it was about
    if (selection == null) LaunchedEffect(Unit) { question = null }

    // photos can be on their way out while the next ones are being selected
    LaunchedEffect(shown) { shown?.let { photos -> viewModel.keepSelected(photos.map { it.id }.toSet()) } }

    Scaffold(
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                if (selection == null) bar() else SelectionBar(
                    count = selection.size,
                    favorites = selection.isNotEmpty() && state.photos.orEmpty().all { it.favorite || it.id !in selection },
                    canPaste = canPaste,
                    inAlbum = viewModel.album != null,
                    onEnd = viewModel::endSelection,
                    onFavorite = viewModel::setSelectedFavorite,
                    onAddToAlbum = { question = Question.Album },
                    onPaste = viewModel::pasteToSelected,
                    onRemove = { question = Question.Removal },
                )
                chips()
            }
        },
        // far from what removes the photos for good, and in words
        bottomBar = { if (selection != null && viewModel.album != null) LeaveAlbumBar(enabled = selection.isNotEmpty(), viewModel::removeSelectedFromAlbum) },
        floatingActionButton = {
            if (canAdd && selection == null && adding.importing == null) {
                ExtendedFloatingActionButton(
                    text = { Text(stringResource(R.string.library_add)) },
                    // screen readers get the name from the icon: Material hides the text of this button from them
                    icon = { Icon(painterResource(R.drawable.ic_add_photo_alternate), stringResource(R.string.library_add)) },
                    onClick = addPhotos,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            when {
                state.error != null && state.photos == null -> Message(stringResource(checkNotNull(state.error).text), R.string.try_again, viewModel::refresh, announce = true)
                shown == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                instead != null -> instead(padding, addPhotos)
                else -> PhotoGrid(
                    grid = grid,
                    photos = shown,
                    selection = selection,
                    thumbnails = thumbnails,
                    padding = padding,
                    onClick = { id -> if (selection == null) onOpenPhoto(id) else viewModel.toggle(id) },
                    onLongClick = viewModel::toggle,
                )
            }
            adding.importing?.let { done ->
                val name = stringResource(R.string.library_adding)
                // announced when it appears; the bar inside is not, or every photo would be
                Box(
                    Modifier.padding(top = padding.calculateTopPadding()).fillMaxWidth().semantics {
                        contentDescription = name
                        liveRegion = LiveRegionMode.Polite
                    },
                ) {
                    LinearProgressIndicator(progress = { done }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (selection != null) when (question) {
        Question.Removal -> RemoveDialog(
            count = selection.size,
            onConfirm = {
                question = null
                viewModel.removeSelected()
            },
            onDismiss = { question = null },
        )
        Question.Album -> AddToAlbumSheet(
            albums = state.albums.filter { it.id != viewModel.album },
            onNew = { question = Question.NewAlbum },
            onChoose = {
                question = null
                viewModel.addSelectedTo(it)
            },
            onClose = { question = null },
        )
        Question.NewAlbum -> NameDialog(
            name = "",
            label = R.string.album_name_label,
            onDone = {
                viewModel.addSelectedToNew(it)
                true
            },
            onClose = { question = null },
        )
        null -> Unit
    }
    NoticeHost(state.notice ?: adding.notice, snackbars, onUndo = viewModel::putBack) {
        viewModel.noticeShown(it)
        library.noticeShown(it)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    count: Int,
    /** All of the chosen photos are: then they can only be taken out. */
    favorites: Boolean,
    canPaste: Boolean,
    inAlbum: Boolean,
    onEnd: () -> Unit,
    onFavorite: (Boolean) -> Unit,
    onAddToAlbum: () -> Unit,
    onPaste: () -> Unit,
    onRemove: () -> Unit,
) {
    TopAppBar(
        title = {
            val text = if (count == 0) stringResource(R.string.select_none) else pluralStringResource(R.plurals.select_count, count, count)
            Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = { IconAction(R.drawable.ic_close, R.string.select_end, onClick = onEnd) },
        actions = {
            val (icon, name) = if (favorites) R.drawable.ic_favorite_fill to R.string.favorite_remove else R.drawable.ic_favorite to R.string.favorite_add
            IconAction(icon, name, enabled = count > 0) { onFavorite(!favorites) }
            IconAction(R.drawable.ic_library_add, R.string.album_add, enabled = count > 0, onClick = onAddToAlbum)
            if (inAlbum) {
                SelectionMenu(enabled = count > 0, onPaste = onPaste.takeIf { canPaste }, onRemove = onRemove)
            } else {
                if (canPaste) IconAction(R.drawable.ic_content_paste, R.string.paste_settings, enabled = count > 0, onClick = onPaste)
                IconAction(R.drawable.ic_delete, R.string.remove, enabled = count > 0, onClick = onRemove)
            }
        },
    )
}

/** In an album a dustbin could be taken for leaving the album: here it says what it does. */
@Composable
private fun SelectionMenu(enabled: Boolean, onPaste: (() -> Unit)?, onRemove: () -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconAction(R.drawable.ic_more_vert, R.string.menu_more, enabled = enabled) { open = true }
    DropdownMenu(open, onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        if (onPaste != null) DropdownMenuItem({ Text(stringResource(R.string.paste_settings)) }, onClick = {
            open = false
            onPaste()
        })
        DropdownMenuItem({ Text(stringResource(R.string.remove_from_library), color = MaterialTheme.colorScheme.error) }, onClick = {
            open = false
            onRemove()
        })
    }
}

@Composable
private fun LeaveAlbumBar(enabled: Boolean, onClick: () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    FilledTonalButton(
        onClick,
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .fillMaxWidth().padding(horizontal = Spacing.medium, vertical = Spacing.small).focusRing(),
        enabled = enabled,
    ) { Text(stringResource(R.string.album_leave)) }
}

@Composable
private fun PhotoGrid(
    grid: LazyGridState,
    photos: List<PhotoInfo>,
    selection: Set<ULong>?,
    thumbnails: Thumbnails,
    padding: PaddingValues,
    onClick: (ULong) -> Unit,
    onLongClick: (ULong) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 112.dp),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction),
            top = padding.calculateTopPadding(),
            end = padding.calculateEndPadding(direction),
            bottom = padding.calculateBottomPadding() + 88.dp, // the last row scrolls clear of the floating button
        ),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // the grid saves its keys, and Android cannot save a ULong
        items(photos, key = { it.id.toLong() }) { photo ->
            PhotoTile(
                photo = photo,
                selected = selection?.contains(photo.id),
                thumbnails = thumbnails,
                onClick = { onClick(photo.id) },
                onLongClick = { onLongClick(photo.id) },
            )
        }
    }
}

@Composable
internal fun Message(message: String, @StringRes action: Int? = null, onAction: () -> Unit = {}, announce: Boolean = false) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.large),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            message,
            modifier = if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) Button(onAction) { Text(stringResource(action)) }
    }
}
