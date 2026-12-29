package com.mertcan.colorcanyy.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.editor.NameDialog
import com.mertcan.colorcanyy.ui.fadingEdges
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing

private enum class Filter(@StringRes val label: Int, @StringRes val empty: Int? = null) {
    All(R.string.filter_all),
    Favorites(R.string.filter_favorites, R.string.favorites_empty),
    Recent(R.string.filter_recent, R.string.recent_empty),
    Albums(R.string.filter_albums),
    ;

    fun of(photos: List<PhotoInfo>): List<PhotoInfo> = when (this) {
        All -> photos
        Favorites -> photos.filter { it.favorite }
        // one that was reset has no time any more
        Recent -> photos.filter { it.editedAt != null }.sortedByDescending { it.editedAt }
        Albums -> emptyList()
    }
}

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    thumbnails: Thumbnails,
    onOpenPhoto: (ULong) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAlbum: (ULong) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val photos = state.photos
    val grid = rememberLazyGridState()
    val albumGrid = rememberLazyGridState()
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val shown = remember(photos, filter) { photos?.let(filter::of) }
    val hasChips = photos != null && (photos.isNotEmpty() || state.albums.isNotEmpty())

    // what is added is no favorite yet: show it
    val importsHere = state.importing != null && state.importsHere
    LaunchedEffect(importsHere) { if (importsHere) filter = Filter.All }
    // a new album is empty: what it needs is in there
    LaunchedEffect(state.created) {
        state.created?.let {
            viewModel.createdOpened()
            onOpenAlbum(it)
        }
    }

    PhotoScaffold(
        viewModel = viewModel,
        library = viewModel,
        thumbnails = thumbnails,
        shown = shown,
        grid = grid,
        canAdd = !photos.isNullOrEmpty() && filter != Filter.Albums,
        onOpenPhoto = onOpenPhoto,
        bar = { LibraryBar(canSelect = !shown.isNullOrEmpty(), onSelect = viewModel::select, onOpenSettings = onOpenSettings) },
        chips = {
            if (hasChips) {
                // not while selecting: a chosen photo must not go out of sight
                Filters(filter, enabled = state.selection == null) {
                    filter = it
                    if (it == Filter.Albums) albumGrid.requestScrollToItem(0) else grid.requestScrollToItem(0)
                }
            }
        },
        instead = when {
            photos == null || shown == null -> null
            hasChips && filter == Filter.Albums -> { padding, _ ->
                if (state.albums.isEmpty()) {
                    Message(stringResource(R.string.albums_empty), R.string.album_new, { naming = true })
                } else {
                    AlbumGrid(state.albums, photos, albumGrid, thumbnails, padding, onNew = { naming = true }, onOpen = onOpenAlbum)
                }
            }
            photos.isEmpty() && state.importing == null -> { _, addPhotos -> Message(stringResource(R.string.library_empty), R.string.library_add, addPhotos) }
            shown.isEmpty() -> filter.empty?.let { empty -> { _, _ -> Message(stringResource(empty)) } }
            else -> null
        },
    )

    if (naming) {
        NameDialog(
            name = "",
            label = R.string.album_name_label,
            onDone = {
                viewModel.createAlbum(it)
                true
            },
            onClose = { naming = false },
        )
    }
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
private fun Filters(chosen: Filter, enabled: Boolean, onChoose: (Filter) -> Unit) {
    val scroll = rememberScrollState()
    Row(
        Modifier.fillMaxWidth().fadingEdges(scroll).horizontalScroll(scroll).windowInsetsPadding(TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal))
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
