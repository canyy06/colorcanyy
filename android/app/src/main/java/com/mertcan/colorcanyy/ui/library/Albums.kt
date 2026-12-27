package com.mertcan.colorcanyy.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.sortedFor
import com.mertcan.colorcanyy.engine.AlbumInfo
import com.mertcan.colorcanyy.engine.PhotoInfo
import com.mertcan.colorcanyy.ui.Sheet
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.rememberOnce
import com.mertcan.colorcanyy.ui.theme.Spacing

/** By name in the language of the app, which need not be the phone's. */
@Composable
private fun inOrder(albums: List<AlbumInfo>): List<AlbumInfo> {
    val locale = LocalConfiguration.current.locales[0]
    return remember(albums, locale) { albums.sortedFor(locale) }
}

@Composable
fun AlbumGrid(
    albums: List<AlbumInfo>,
    /** Where the covers are. */
    photos: List<PhotoInfo>,
    grid: LazyGridState,
    thumbnails: Thumbnails,
    padding: PaddingValues,
    onNew: () -> Unit,
    onOpen: (ULong) -> Unit,
) {
    val sorted = inOrder(albums)
    val byId = remember(photos) { photos.associateBy { it.id } }
    val direction = LocalLayoutDirection.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 144.dp),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction) + Spacing.medium,
            top = padding.calculateTopPadding() + Spacing.medium,
            end = padding.calculateEndPadding(direction) + Spacing.medium,
            bottom = padding.calculateBottomPadding() + Spacing.medium,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        item(key = "new") {
            Card(stringResource(R.string.album_new), count = null, onNew) { CoverIcon(R.drawable.ic_add) }
        }
        items(sorted, key = { it.id.toLong() }) { album ->
            Card(album.name, album.photoCount.toInt(), { onOpen(album.id) }) {
                val cover = album.coverPhotoId?.let(byId::get)
                if (cover == null) CoverIcon(R.drawable.ic_photo_album) else Thumbnail(cover, thumbnails)
            }
        }
    }
}

@Composable
private fun Card(name: String, count: Int?, onClick: () -> Unit, cover: @Composable BoxScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.focusRing().clip(shape).clickable(onClickLabel = stringResource(R.string.library_open_photo).takeIf { count != null }, role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer), content = cover)
        Text(
            name,
            Modifier.padding(start = 4.dp, top = Spacing.small, end = 4.dp),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (count != null) Count(count, Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp))
    }
}

@Composable
private fun BoxScope.CoverIcon(icon: Int) = Icon(
    painterResource(icon),
    contentDescription = null,
    modifier = Modifier.align(Alignment.Center).size(40.dp),
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Count(count: Int, modifier: Modifier = Modifier) = Text(
    pluralStringResource(R.plurals.album_photos, count, count),
    modifier,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
)

/** Where the chosen photos are to go. */
@Composable
fun AddToAlbumSheet(albums: List<AlbumInfo>, onNew: () -> Unit, onChoose: (AlbumInfo) -> Unit, onClose: () -> Unit) = Sheet(onClose) {
    val sorted = inOrder(albums)
    Text(
        stringResource(R.string.album_add),
        Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
    LazyColumn(Modifier.weight(1f, fill = false)) {
        item(key = "new") { AlbumRow(stringResource(R.string.album_new), count = null, onNew) }
        items(sorted, key = { it.id.toLong() }) { album -> AlbumRow(album.name, album.photoCount.toInt()) { onChoose(album) } }
    }
}

@Composable
private fun AlbumRow(name: String, count: Int?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().focusRing().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = Spacing.medium, vertical = Spacing.small),
    horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(if (count == null) R.drawable.ic_add else R.drawable.ic_photo_album), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f)) {
        Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        if (count != null) Count(count)
    }
}

@Composable
fun DeleteAlbumDialog(name: String, onDelete: () -> Unit, onClose: () -> Unit) {
    val once = rememberOnce()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.album_delete_question, name), maxLines = 4, overflow = TextOverflow.Ellipsis) },
        text = { Text(stringResource(R.string.album_delete_explanation)) },
        confirmButton = {
            TextButton({
                once {
                    onClose()
                    onDelete()
                    true
                }
            }) { Text(stringResource(R.string.album_delete)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
