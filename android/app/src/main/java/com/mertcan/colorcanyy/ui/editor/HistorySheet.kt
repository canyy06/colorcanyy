package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.CropEdit
import com.mertcan.colorcanyy.data.FLIP_LABEL
import com.mertcan.colorcanyy.data.History
import com.mertcan.colorcanyy.data.IMPORT_LABEL
import com.mertcan.colorcanyy.data.MASK_DELETE_LABEL
import com.mertcan.colorcanyy.data.MASK_ERASE_LABEL
import com.mertcan.colorcanyy.data.MASK_PAINT_LABEL
import com.mertcan.colorcanyy.data.MASK_PART_DELETE_LABEL
import com.mertcan.colorcanyy.data.MASK_RENAME_LABEL
import com.mertcan.colorcanyy.data.MASK_SHAPE_LABEL
import com.mertcan.colorcanyy.data.PASTE_LABEL
import com.mertcan.colorcanyy.data.PICK_NEUTRAL_LABEL
import com.mertcan.colorcanyy.data.RESET_ALL_LABEL
import com.mertcan.colorcanyy.data.RESET_CROP_LABEL
import com.mertcan.colorcanyy.data.RETOUCH_DELETE_LABEL
import com.mertcan.colorcanyy.data.RETOUCH_SOURCE_LABEL
import com.mertcan.colorcanyy.data.ROTATE_LABEL
import com.mertcan.colorcanyy.data.SOURCE_X
import com.mertcan.colorcanyy.data.SOURCE_Y
import com.mertcan.colorcanyy.data.TREATMENT_LABEL
import com.mertcan.colorcanyy.data.editLabel
import com.mertcan.colorcanyy.data.readCropLabel
import com.mertcan.colorcanyy.data.readCurveLabel
import com.mertcan.colorcanyy.data.readEditLabel
import com.mertcan.colorcanyy.data.readMaskLabel
import com.mertcan.colorcanyy.data.readPresetLabel
import com.mertcan.colorcanyy.data.readRetouchLabel
import com.mertcan.colorcanyy.ui.Sheet
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing

/** The photo's steps, the latest first; a tap goes back to one. */
@Composable
fun HistorySheet(viewModel: EditorViewModel, onClose: () -> Unit) {
    // null while it is read; what goes wrong then is told on the screen below
    val history by produceState<History?>(null) { value = viewModel.history().also { if (it == null) onClose() } }
    Sheet(onClose) {
        Text(
            stringResource(R.string.history),
            Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        val steps = history ?: return@Sheet
        if (steps.labels.isEmpty()) {
            Text(stringResource(R.string.history_empty), Modifier.padding(Spacing.medium), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.weight(1f, fill = false).selectableGroup()) {
            itemsIndexed(steps.labels.asReversed()) { fromLatest, label ->
                val index = steps.labels.lastIndex - fromLatest
                val current = index == steps.current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .focusRing()
                        .selectable(current, role = Role.RadioButton) {
                            if (!current) viewModel.restore(index)
                            onClose()
                        }
                        .padding(horizontal = Spacing.medium),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(current, onClick = null)
                    val (name, place) = stepName(label)
                    Column {
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                        if (place != null) Text(place, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** The step's name, and the tool it was made with where that is known. */
@Composable
private fun stepName(label: String): Pair<String, String?> {
    when (label) {
        IMPORT_LABEL -> return stringResource(R.string.history_original) to null
        PASTE_LABEL -> return stringResource(R.string.paste_done) to null
        RESET_ALL_LABEL -> return stringResource(R.string.reset_all_done) to null
        RESET_CROP_LABEL -> return stringResource(R.string.region_reset, stringResource(R.string.tool_crop)) to null
        ROTATE_LABEL -> return stringResource(R.string.history_rotate) to stringResource(R.string.tool_crop)
        PICK_NEUTRAL_LABEL, TREATMENT_LABEL ->
            return stringResource(if (label == TREATMENT_LABEL) R.string.black_and_white else R.string.white_balance) to
                "${stringResource(R.string.tool_color)} · ${stringResource(R.string.section_basic)}"
        RETOUCH_DELETE_LABEL -> return stringResource(R.string.history_spot_deleted) to stringResource(R.string.tool_retouch)
        RETOUCH_SOURCE_LABEL, editLabel(setOf(SOURCE_X, SOURCE_Y)) -> return stringResource(R.string.history_source) to stringResource(R.string.tool_retouch)
        MASK_DELETE_LABEL -> return stringResource(R.string.mask_delete) to stringResource(R.string.tool_masks)
        MASK_RENAME_LABEL -> return stringResource(R.string.mask_rename) to stringResource(R.string.tool_masks)
        MASK_PART_DELETE_LABEL -> return stringResource(R.string.mask_part_delete) to stringResource(R.string.tool_masks)
        MASK_SHAPE_LABEL -> return stringResource(R.string.section_shape) to stringResource(R.string.tool_masks)
        MASK_PAINT_LABEL -> return stringResource(R.string.mask_stroke) to stringResource(R.string.tool_masks)
        MASK_ERASE_LABEL -> return stringResource(R.string.mask_eraser) to stringResource(R.string.tool_masks)
        FLIP_LABEL -> return stringResource(R.string.history_flip) to stringResource(R.string.tool_crop)
    }
    readPresetLabel(label)?.let { (name, amount) -> return stringResource(R.string.history_preset, presetTitle(name), amount) to stringResource(R.string.tool_presets) }
    readCropLabel(label)?.let { (edit) ->
        val name = when (edit) {
            CropEdit.Frame -> R.string.history_frame
            CropEdit.Ratio -> R.string.history_ratio
            CropEdit.Straighten -> R.string.control_straighten
        }
        return stringResource(name) to stringResource(R.string.tool_crop)
    }
    readCurveLabel(label)?.let { (channel, reset) ->
        val name = stringResource(channel.title)
        return (if (reset) stringResource(R.string.region_reset, name) else name) to "${stringResource(R.string.tool_light)} · ${stringResource(R.string.section_curve)}"
    }
    readRetouchLabel(label)?.let { return stringResource(it.title) to stringResource(R.string.tool_retouch) }
    readMaskLabel(label)?.let { (kind, op) ->
        return stringResource(kind.title) to listOfNotNull(stringResource(R.string.tool_masks), op?.let { stringResource(it.title) }).joinToString(" · ")
    }
    val (controls, reset) = readEditLabel(label)
    for (section in Section.entries) {
        for (group in section.allGroups) {
            if (!group.sliders.map { it.id }.containsAll(controls)) continue
            val title = group.title
            // a color wheel moves more than one, and is called by its region
            val name = if (controls.size > 1 && title != null) stringResource(title) else fullName(group.sliders.first { it.id in controls }, group)
            val tool = stringResource(section.tool.label)
            val place = if (section.tool.sections.size == 1) tool else tool + " · " + stringResource(section.label)
            return (if (reset) stringResource(R.string.region_reset, name) else name) to place
        }
    }
    // a step of an earlier version has only an English name
    return stringResource(R.string.history_edit) to null
}
