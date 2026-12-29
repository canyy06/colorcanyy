package com.mertcan.colorcanyy.ui.library

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PhotoInfo

private sealed interface Picture {
    data class Ready(val bitmap: Bitmap) : Picture
    data object Broken : Picture
}

/** The small picture of [photo], cut to fill the box. */
@Composable
fun BoxScope.Thumbnail(photo: PhotoInfo, thumbnails: Thumbnails) {
    // leaving the screen ends the effect, and with it a request that has not started yet
    val picture by produceState<Picture?>(thumbnails.cached(photo)?.let(Picture::Ready), photo) {
        value = try {
            Picture.Ready(thumbnails.load(photo))
        } catch (_: EditorException) {
            Picture.Broken
        }
    }
    when (val shown = picture) {
        is Picture.Ready -> Image(shown.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Picture.Broken -> Icon(
            painterResource(R.drawable.ic_broken_image),
            contentDescription = null,
            modifier = Modifier.align(Alignment.Center),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        null -> Unit
    }
}

/** One photo of the grid. [selected] is null while nothing is being selected. */
@Composable
fun PhotoTile(photo: PhotoInfo, selected: Boolean?, thumbnails: Thumbnails, onClick: () -> Unit, onLongClick: () -> Unit) {
    val badges = buildList {
        if (photo.favorite) add(R.drawable.ic_favorite_fill to stringResource(R.string.badge_favorite))
        if (photo.edited) add(R.drawable.ic_tune to stringResource(R.string.badge_edited))
    }
    val select = stringResource(if (selected == true) R.string.select_remove else R.string.select)
    Box(
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(
                onClickLabel = if (selected == null) stringResource(R.string.library_open_photo) else select,
                onLongClickLabel = select,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics {
                contentDescription = (listOf(photo.fileName) + badges.map { (_, name) -> name }).joinToString()
                if (selected != null) this.selected = selected
            },
    ) {
        Thumbnail(photo, thumbnails)
        // named in the photo's own description
        Row(Modifier.align(Alignment.BottomStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((icon) in badges) Icon(
                painterResource(icon),
                contentDescription = null,
                modifier = Modifier.background(overPhoto, CircleShape).padding(4.dp).size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (selected != null) SelectionMark(selected)
    }
}

/** Under what is drawn on a photo, so that it shows on every one. */
private val overPhoto @Composable get() = MaterialTheme.colorScheme.background.copy(alpha = 0.8f)

@Composable
private fun SelectionMark(selected: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    Box(if (selected) Modifier.fillMaxSize().border(3.dp, accent) else Modifier.fillMaxSize()) {
        val mark = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp)
            .background(overPhoto, CircleShape)
        if (selected) {
            Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, modifier = mark, tint = accent)
        } else {
            Box(mark.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape))
        }
    }
}
