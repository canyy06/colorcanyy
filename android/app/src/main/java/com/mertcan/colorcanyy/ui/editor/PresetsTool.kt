package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.BuiltInGroups
import com.mertcan.colorcanyy.data.FAVORITES_GROUP
import com.mertcan.colorcanyy.data.PresetPictures
import com.mertcan.colorcanyy.data.USER_GROUP
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PresetInfo
import com.mertcan.colorcanyy.ui.ChoiceChip
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.Note
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.settings.PanelSize
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlinx.coroutines.flow.first

/** The group that opens first: that of the [applied] preset, or else the favorites where there are any. */
fun Map<String, List<PresetInfo>>.opensWith(applied: String?): String = when {
    this[FAVORITES_GROUP].orEmpty().any { it.id == applied } -> FAVORITES_GROUP
    else -> entries.firstOrNull { (_, presets) -> presets.any { it.id == applied } }?.key
        ?: if (this[FAVORITES_GROUP].isNullOrEmpty()) BuiltInGroups.first() else FAVORITES_GROUP
}

/** What can be done with a preset besides applying it. */
enum class PresetAction(@StringRes val label: Int) {
    AddFavorite(R.string.favorite_add),
    RemoveFavorite(R.string.favorite_remove),
    Rename(R.string.preset_rename),
    Delete(R.string.preset_delete),
}

/** The app's own ones stay as they are. */
private val PresetInfo.actions
    get() = listOf(if (favorite) PresetAction.RemoveFavorite else PresetAction.AddFavorite) + if (builtIn) emptyList() else listOf(PresetAction.Rename, PresetAction.Delete)

/** Below the amount: the same as in the menu that a long press on the [preset] opens. */
@Composable
fun PresetButtons(preset: PresetInfo, onAction: (PresetInfo, PresetAction) -> Unit) = FlowRow(Modifier.padding(horizontal = Spacing.small)) {
    for (action in preset.actions) TextButton({ onAction(preset, action) }, Modifier.focusRing()) { Text(stringResource(action.label)) }
}

/** The groups, one of them [open], and what its presets make of the photo: a tap applies one. */
@Composable
fun PresetStrip(
    groups: Map<String, List<PresetInfo>>?,
    open: String?,
    applied: String?,
    /** Of the photo, see [EditorState.version]. */
    version: Any?,
    photoId: ULong,
    pictures: PresetPictures,
    /** To be brought into sight once. */
    added: PresetInfo?,
    onAddedShown: () -> Unit,
    onCreate: () -> Unit,
    /** Null while an import runs. */
    onImport: (() -> Unit)?,
    onOpen: (String) -> Unit,
    onApply: (String) -> Unit,
    onAction: (PresetInfo, PresetAction) -> Unit,
) {
    val view = LocalView.current
    val side = if (LocalSettings.current.panel == PanelSize.Compact) 64.dp else 72.dp
    if (groups == null || open == null || version == null) {
        return Box(Modifier.fillMaxWidth().heightIn(min = 48.dp + side), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
    }
    val names = groups.keys.toList()
    val chips = rememberLazyListState()
    LaunchedEffect(open, names) {
        val index = names.indexOf(open)
        val layout = snapshotFlow { chips.layoutInfo }.first { it.totalItemsCount == names.size && it.visibleItemsInfo.isNotEmpty() }
        val chip = layout.visibleItemsInfo.firstOrNull { it.index == index }
        when {
            index < 0 -> {}
            chip == null -> chips.animateScrollToItem(index, scrollOffset = -48) // with a bit of the one before it
            // no further than needed: the favorites and the user's own stay in sight beside the first group
            chip.offset < layout.viewportStartOffset -> chips.animateScrollBy((chip.offset - layout.viewportStartOffset).toFloat())
            chip.offset + chip.size > layout.viewportEndOffset -> chips.animateScrollBy((chip.offset + chip.size - layout.viewportEndOffset).toFloat())
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            Modifier.weight(1f).selectableGroup(), chips,
            contentPadding = PaddingValues(horizontal = Spacing.medium), horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            items(names, key = { it }) { ChoiceChip(it.groupTitle, it == open, onSelect = { onOpen(it) }) }
        }
        AddPresets(onCreate, onImport)
    }
    val presets = groups[open].orEmpty()
    if (presets.isEmpty()) {
        Column(Modifier.fillMaxWidth().heightIn(min = side).padding(Spacing.medium)) {
            Note(stringResource(if (open == USER_GROUP) R.string.presets_none else R.string.presets_no_favorites))
            if (open == USER_GROUP) FlowRow {
                TextButton(onCreate, Modifier.focusRing()) { Text(stringResource(R.string.preset_create)) }
                TextButton({ onImport?.invoke() }, Modifier.focusRing(), enabled = onImport != null) { Text(stringResource(R.string.preset_import)) }
            }
        }
        return
    }
    key(open) {
        val strip = rememberLazyListState(initialFirstVisibleItemIndex = presets.indexOfFirst { it.id == applied }.coerceAtLeast(0))
        LaunchedEffect(added, presets) {
            val index = presets.indexOfFirst { it.id == added?.id }
            if (index < 0) return@LaunchedEffect
            try {
                strip.animateScrollToItem(index)
            } finally {
                onAddedShown() // also when a finger stops it: it must not be scrolled to later
            }
        }
        LazyRow(
            Modifier.fillMaxWidth().selectableGroup(), strip,
            contentPadding = PaddingValues(horizontal = Spacing.medium, vertical = Spacing.small), horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            items(presets, key = { it.id }) { preset ->
                // off the screen this ends, and with it a request that has not started yet
                val picture by produceState<PresetPicture?>(pictures.cached(photoId, preset.id)?.let(PresetPicture::Ready), preset.id, version) {
                    value = try {
                        PresetPicture.Ready(pictures.load(photoId, preset.id, version))
                    } catch (_: EditorException) {
                        PresetPicture.Broken
                    }
                }
                PresetTile(preset, picture, selected = preset.id == applied, side, onAction, onClick = {
                    if (preset.id != applied) view.tick()
                    onApply(preset.id)
                })
            }
        }
    }
}

/** One button for both, or a narrow phone has room for hardly any group. */
@Composable
private fun AddPresets(onCreate: () -> Unit, onImport: (() -> Unit)?) = Box {
    var open by remember { mutableStateOf(false) }
    IconAction(R.drawable.ic_add, R.string.presets_add, onClick = { open = true })
    DropdownMenu(open, onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        DropdownMenuItem({ Text(stringResource(R.string.preset_create)) }, onClick = {
            open = false
            onCreate()
        })
        DropdownMenuItem({ Text(stringResource(R.string.preset_import)) }, enabled = onImport != null, onClick = {
            open = false
            onImport?.invoke()
        })
    }
}

private sealed interface PresetPicture {
    class Ready(val bitmap: Bitmap) : PresetPicture
    data object Broken : PresetPicture
}

@Composable
private fun PresetTile(preset: PresetInfo, picture: PresetPicture?, selected: Boolean, side: Dp, onAction: (PresetInfo, PresetAction) -> Unit, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val overPicture = scheme.background.copy(alpha = 0.8f)
    // large text gets more room, or words are broken in two
    Column(
        Modifier.width(side * LocalDensity.current.fontScale.coerceIn(1f, 2f)).focusRing()
            .combinedClickable(role = Role.RadioButton, onLongClickLabel = stringResource(R.string.preset_options), onLongClick = { menu = true }, onClick = onClick)
            .semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(side).clip(RoundedCornerShape(8.dp))) {
            when (picture) {
                is PresetPicture.Ready -> Image(picture.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                PresetPicture.Broken -> Icon(painterResource(R.drawable.ic_broken_image), null, Modifier.align(Alignment.Center), tint = scheme.onSurfaceVariant)
                null -> Pulse()
            }
            if (selected) {
                Box(Modifier.fillMaxSize().border(3.dp, scheme.primary, RoundedCornerShape(8.dp)))
                Icon(
                    painterResource(R.drawable.ic_check_circle), null,
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(overPicture, CircleShape), tint = scheme.primary,
                )
            }
            if (preset.favorite) {
                Icon(
                    painterResource(R.drawable.ic_favorite_fill), null, // the name says it
                    Modifier.align(Alignment.BottomStart).padding(6.dp).background(overPicture, CircleShape).padding(3.dp).size(14.dp), tint = scheme.onSurface,
                )
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = scheme.surfaceContainerHigh) {
                for (action in preset.actions) DropdownMenuItem({ Text(stringResource(action.label)) }, onClick = {
                    menu = false
                    onAction(preset, action)
                })
            }
        }
        val withHeart = "${preset.title}, ${stringResource(R.string.badge_favorite)}"
        Text(
            preset.title, Modifier.semantics { if (preset.favorite) contentDescription = withHeart }, color = if (selected) scheme.onSurface else scheme.onSurfaceVariant, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
        )
    }
}

/** Where a picture is still to come. */
@Composable
private fun Pulse() {
    val strength by rememberInfiniteTransition().animateFloat(0.4f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = strength }.background(MaterialTheme.colorScheme.surfaceContainerHighest))
}
