package com.mertcan.colorcanyy.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.text
import com.mertcan.colorcanyy.ui.theme.Spacing

private enum class Filter(@StringRes val label: Int) { All(R.string.filter_all), Favorites(R.string.filter_favorites) }

@Composable
fun LibraryScreen(viewModel: LibraryViewModel, thumbnails: Thumbnails, onOpenPhoto: (ULong) -> Unit, onOpenSettings: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val photos = state.photos
    val selection = state.selection
    val snackbars = remember { SnackbarHostState() }
    val canPaste by viewModel.canPaste.collectAsStateWithLifecycle()
    val grid = rememberLazyGridState()
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    val shown = remember(photos, filter) { if (filter == Filter.Favorites) photos?.filter { it.favorite } else photos }
    var confirmRemoval by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia(), viewModel::import)
    val addPhotos = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    // also when coming back from a photo, which may have changed there
    LaunchedEffect(viewModel) { viewModel.refresh() }
    BackHandler(enabled = selection != null, onBack = viewModel::endSelection)
    // Android can give the question back without the selection it was about
    if (selection == null) LaunchedEffect(Unit) { confirmRemoval = false }

    // photos can be on their way out while the next ones are being selected
    LaunchedEffect(shown) { shown?.let { photos -> viewModel.keepSelected(photos.map { it.id }.toSet()) } }

    // what is added is no favorite yet: show it
    LaunchedEffect(state.importing != null) { if (state.importing != null) filter = Filter.All }

    Scaffold(
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                if (selection == null) {
                    LibraryBar(canSelect = !shown.isNullOrEmpty(), onSelect = viewModel::select, onOpenSettings = onOpenSettings)
                } else {
                    SelectionBar(
                        count = selection.size,
                        favorites = selection.isNotEmpty() && photos.orEmpty().all { it.favorite || it.id !in selection },
                        canPaste = canPaste,
                        onEnd = viewModel::endSelection,
                        onFavorite = viewModel::setSelectedFavorite,
                        onPaste = viewModel::pasteToSelected,
                        onRemove = { confirmRemoval = true },
                    )
                }
                if (!photos.isNullOrEmpty()) {
                    // not while selecting: a chosen photo must not go out of sight
                    Filters(filter, enabled = selection == null) {
                        filter = it
                        grid.requestScrollToItem(0)
                    }
                }
            }
        },
        floatingActionButton = {
            if (!photos.isNullOrEmpty() && selection == null && state.importing == null) {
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
                state.error != null && photos == null -> Message(stringResource(checkNotNull(state.error).text), R.string.try_again, viewModel::refresh, announce = true)
                photos == null || shown == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                photos.isEmpty() && state.importing == null -> Message(stringResource(R.string.library_empty), R.string.library_add, addPhotos)
                shown.isEmpty() && filter == Filter.Favorites -> Message(stringResource(R.string.favorites_empty))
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
            state.importing?.let { done ->
                val adding = stringResource(R.string.library_adding)
                // announced when it appears; the bar inside is not, or every photo would be
                Box(
                    Modifier.padding(top = padding.calculateTopPadding()).fillMaxWidth().semantics {
                        contentDescription = adding
                        liveRegion = LiveRegionMode.Polite
                    },
                ) {
                    LinearProgressIndicator(progress = { done }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (confirmRemoval && selection != null) {
        RemoveDialog(
            count = selection.size,
            onConfirm = {
                confirmRemoval = false
                viewModel.removeSelected()
            },
            onDismiss = { confirmRemoval = false },
        )
    }
    NoticeHost(state.notice, snackbars, onShown = viewModel::noticeShown)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryBar(canSelect: Boolean, onSelect: () -> Unit, onOpenSettings: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        actions = {
            if (canSelect) TextButton(onSelect) { Text(stringResource(R.string.select)) }
            IconAction(R.drawable.ic_settings, R.string.settings, onClick = onOpenSettings)
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    count: Int,
    /** All of the chosen photos are: then they can only be taken out. */
    favorites: Boolean,
    canPaste: Boolean,
    onEnd: () -> Unit,
    onFavorite: (Boolean) -> Unit,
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
            if (canPaste) IconAction(R.drawable.ic_content_paste, R.string.paste_settings, enabled = count > 0, onClick = onPaste)
            IconAction(R.drawable.ic_delete, R.string.remove, enabled = count > 0, onClick = onRemove)
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Filters(chosen: Filter, enabled: Boolean, onChoose: (Filter) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).windowInsetsPadding(TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = Spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        for (filter in Filter.entries) {
            FilterChip(
                selected = filter == chosen,
                onClick = { onChoose(filter) },
                label = { Text(stringResource(filter.label)) },
                modifier = Modifier.focusRing(),
                enabled = enabled,
                // not by the color alone
                leadingIcon = if (filter == chosen) ({ Icon(painterResource(R.drawable.ic_check_circle), null, Modifier.size(18.dp)) }) else null,
            )
        }
    }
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
private fun Message(message: String, @StringRes action: Int? = null, onAction: () -> Unit = {}, announce: Boolean = false) {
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
