package com.mertcan.colorcanyy.ui.editor

import android.content.res.Resources
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Crop
import com.mertcan.colorcanyy.data.Ratio
import com.mertcan.colorcanyy.ui.ChoiceChip
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing

private val Ratios = listOf(null, Ratio.Original, Ratio(1, 1), Ratio(4, 5), Ratio(5, 7), Ratio(2, 3), Ratio(3, 4), Ratio(9, 16), Ratio(16, 9))

/** The shapes of the frame, above the slider that straightens. */
@Composable
fun CropRatios(view: CropView?, viewModel: EditorViewModel, say: (String) -> Unit) {
    val resources = LocalResources.current
    val crop = view?.crop
    val ready = crop != null || view?.unknown == true
    if (view?.unknown == true) {
        Text(
            stringResource(R.string.crop_unknown),
            Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.medium).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            for (listed in Ratios) {
                // the other way round it is still the same choice, unless that has its own
                val ratio = listed?.swapped?.takeIf { it == crop?.ratio && it !in Ratios } ?: listed
                val name = when (ratio) {
                    null -> stringResource(R.string.ratio_free)
                    Ratio.Original -> stringResource(R.string.ratio_original)
                    else -> "${ratio.width}:${ratio.height}"
                }
                val chip = remember { BringIntoViewRequester() }
                var width by remember { mutableIntStateOf(0) }
                val selected = crop != null && ratio == crop.ratio
                // again when the check mark has made it wider
                if (selected) LaunchedEffect(width) { chip.bringIntoView() }
                ChoiceChip(
                    name, selected, { viewModel.setRatio(ratio) }, Modifier.bringIntoViewRequester(chip).onSizeChanged { width = it.width }, enabled = ready,
                )
            }
        }
        val ratio = crop?.ratio
        // beside the shapes, where it is always seen
        IconButton(
            onClick = { if (ratio != null && viewModel.setRatio(ratio.swapped)) say(resources.done(R.string.ratio_swap)) },
            modifier = Modifier.focusRing(),
            enabled = ratio != null && ratio.swapped != ratio,
        ) { Icon(painterResource(R.drawable.ic_swap_horiz), stringResource(R.string.ratio_swap)) }
    }
}

private fun Resources.done(name: Int) = getString(R.string.action_done, getString(name))

/** What else can be done to the crop, below the slider that straightens. */
@Composable
fun CropButtons(view: CropView?, viewModel: EditorViewModel, say: (String) -> Unit, guides: Guides, onGuides: (Guides) -> Unit) {
    val ready = view?.crop != null || view?.unknown == true
    val resources = LocalResources.current

    /** The photo is not what a screen reader is at. */
    fun act(name: Int, action: () -> Boolean) {
        if (action()) say(resources.done(name))
    }

    @Composable
    fun Action(icon: Int, name: Int, modifier: Modifier = Modifier, action: () -> Boolean) {
        IconButton({ act(name, action) }, Modifier.focusRing(), enabled = ready) { Icon(painterResource(icon), stringResource(name), modifier) }
    }

    Column {
        FlowRow(
            Modifier.padding(horizontal = Spacing.small),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(viewModel::autoStraighten, Modifier.focusRing(), enabled = ready) { Text(stringResource(R.string.straighten_auto)) }
            Action(R.drawable.ic_rotate_90_degrees_ccw, R.string.rotate_left, action = viewModel::rotate)
            Action(R.drawable.ic_flip, R.string.flip_horizontal) { viewModel.flip(horizontally = true) }
            Action(R.drawable.ic_flip, R.string.flip_vertical, Modifier.rotate(90f)) { viewModel.flip(horizontally = false) }
            val cropped = view?.crop?.let { it.copy(ratio = null) != Crop(turned = it.turned) } ?: ready
            TextButton({ act(R.string.reset_crop, viewModel::resetCrop) }, Modifier.focusRing(), enabled = cropped) { Text(stringResource(R.string.reset)) }
        }
        Text(
            stringResource(R.string.guides),
            Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.medium).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            Guides.entries.forEach { ChoiceChip(stringResource(it.label), it == guides, { onGuides(it) }) }
        }
    }
}
