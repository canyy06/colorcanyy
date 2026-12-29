package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.NAME_LENGTH
import com.mertcan.colorcanyy.data.typedName
import com.mertcan.colorcanyy.ui.FollowHaptics
import com.mertcan.colorcanyy.ui.rememberOnce

/** Asks for another [name], or for one when that is empty, and stays open as long as [onDone] cannot take it. */
@Composable
fun NameDialog(name: String, @StringRes label: Int, onDone: (String) -> Boolean, onClose: () -> Unit) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(name, TextRange(0, name.length))) }
    val focus = remember { FocusRequester() }
    val isValid = typedName(field.text) != null
    val once = rememberOnce()
    fun done() {
        // what is typed now: the last key can have come after this was drawn
        val typed = typedName(field.text) ?: return
        once { (typed == name || onDone(typed)).also { if (it) onClose() } }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose,
        text = {
            FollowHaptics()
            OutlinedTextField(
                value = field,
                label = { Text(stringResource(label)) },
                onValueChange = { field = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                supportingText = { Text(stringResource(R.string.name_rule, NAME_LENGTH)) },
                // an empty field is only wrong where there was a name
                isError = !isValid && (name.isNotEmpty() || field.text.isNotEmpty()),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { done() }),
                singleLine = true,
            )
        },
        confirmButton = { TextButton(::done, enabled = isValid) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
