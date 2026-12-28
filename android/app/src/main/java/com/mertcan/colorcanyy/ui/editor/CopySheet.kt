package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.Sheet
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing

/** The settings that are copied together; [id] is the engine's name for them. Only those the tools can change are here. */
enum class CopyGroup(val id: String, @StringRes val label: Int) {
    Light("light", R.string.tool_light),
    // Brightness is kept in the curve, so one cannot go without the other
    Curve("toneCurve", R.string.copy_curve),
    BlackAndWhite("treatment", R.string.black_and_white),
    WhiteBalance("whiteBalance", R.string.white_balance),
    Color("color", R.string.tool_color),
    Mixer("colorMixer", R.string.section_mixer),
    Grading("colorGrading", R.string.section_grading),
    Effects("effects", R.string.tool_effects),
    Vignette("vignette", R.string.section_vignette),
    Grain("grain", R.string.section_grain),
    Detail("detail", R.string.tool_detail),
    Crop("crop", R.string.tool_crop),
    Masks("masks", R.string.tool_masks),
    Retouch("spots", R.string.tool_retouch),
    RedEye("redEye", R.string.retouch_eye);

    companion object {
        /** Chosen from the start: the others fit another photo only when that looks the same. */
        val Usual = entries.toSet() - setOf(Crop, Masks, Retouch, RedEye)
    }
}

/** A box to check for each. */
@Composable
fun CopyGroups(chosen: Set<CopyGroup>, onChange: (Set<CopyGroup>) -> Unit) {
    CopyGroup.entries.forEach { group ->
        val checked = group in chosen
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .focusRing()
                .toggleable(checked, role = Role.Checkbox) { onChange(if (it) chosen + group else chosen - group) }
                .padding(horizontal = Spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked, onCheckedChange = null)
            Text(stringResource(group.label), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun CopySheet(onCopy: (Set<CopyGroup>) -> Unit, onClose: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(CopyGroup.Usual) }
    Sheet(onClose) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.copy_title),
                Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            CopyGroups(chosen, onChange = { chosen = it })
        }
        Button(
            onClick = {
                onCopy(chosen)
                onClose()
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.medium, vertical = Spacing.small),
            enabled = chosen.isNotEmpty(),
        ) { Text(stringResource(R.string.copy)) }
    }
}
