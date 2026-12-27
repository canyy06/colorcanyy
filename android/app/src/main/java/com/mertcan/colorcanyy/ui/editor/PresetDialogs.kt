package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.NAME_LENGTH
import com.mertcan.colorcanyy.data.USER_GROUP
import com.mertcan.colorcanyy.data.typedName
import com.mertcan.colorcanyy.engine.PresetInfo
import com.mertcan.colorcanyy.ui.Sheet
import com.mertcan.colorcanyy.ui.isCramped
import com.mertcan.colorcanyy.ui.rememberOnce
import com.mertcan.colorcanyy.ui.theme.Spacing

/** Asks for the name of a new preset, its group and what goes into it. */
@Composable
fun SavePresetSheet(onSave: (name: String, group: String, parts: Set<CopyGroup>) -> Unit, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    /** Null until something is typed: the app's word for its own group is another one after a change of language. */
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var parts by rememberSaveable { mutableStateOf(CopyGroup.Usual) }
    /** The app's words for the engine's groups: with one of them the preset goes where it says. */
    val groups = PresetGroups.keys.associateWith { it.groupTitle }
    // read again when it is saved: the button can be pressed before what was typed last is drawn
    fun groupTyped(): String? {
        val text = group
        if (text.isNullOrBlank()) return USER_GROUP
        // not by small letters: the Turkish dotted capital has no single one of its own there
        return typedName(text)?.let { typed -> groups.entries.firstOrNull { it.value.equals(typed, ignoreCase = true) }?.key ?: typed }
    }

    val once = rememberOnce()
    fun done() {
        val typed = typedName(name) ?: return
        val into = groupTyped() ?: return
        once {
            onSave(typed, into, parts)
            onClose()
            true
        }
    }

    val save: @Composable () -> Unit = {
        Button(
            onClick = ::done,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.medium, vertical = Spacing.small),
            enabled = typedName(name) != null && groupTyped() != null && parts.isNotEmpty(),
        ) { Text(stringResource(R.string.save)) }
    }

    Sheet(onClose) {
        val cramped = isCramped()
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            val padding = Modifier.fillMaxWidth().padding(horizontal = Spacing.medium, vertical = Spacing.small)
            Text(stringResource(R.string.preset_create_title), padding.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            val words = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)
            val rule: @Composable () -> Unit = { Text(stringResource(R.string.name_rule, NAME_LENGTH)) }
            OutlinedTextField(
                name, { name = it }, padding, label = { Text(stringResource(R.string.preset_name_label)) }, supportingText = rule,
                isError = name.isNotEmpty() && typedName(name) == null, keyboardOptions = words, singleLine = true,
            )
            OutlinedTextField(
                group ?: groups.getValue(USER_GROUP), { group = it }, padding, label = { Text(stringResource(R.string.preset_group_label)) }, supportingText = if (groupTyped() == null) rule else null,
                isError = groupTyped() == null, keyboardOptions = words.copy(imeAction = ImeAction.Done), singleLine = true,
            )
            Text(stringResource(R.string.preset_include), padding.semantics { heading() }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
            CopyGroups(parts, onChange = { parts = it })
            if (cramped) save()
        }
        if (!cramped) save()
    }
}

@Composable
fun DeletePresetDialog(preset: PresetInfo, onDelete: () -> Unit, onClose: () -> Unit) {
    val once = rememberOnce()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.preset_delete_question, preset.name)) },
        text = { Text(stringResource(R.string.preset_delete_explanation)) },
        confirmButton = {
            TextButton({
                once {
                    onClose()
                    onDelete()
                    true
                }
            }) { Text(stringResource(R.string.retouch_delete)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
