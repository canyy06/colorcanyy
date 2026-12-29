package com.mertcan.colorcanyy.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.theme.Spacing

/**
 * Asks before something is done that takes a decision. The question can have a long name in it: it scrolls with the [explanation], and
 * the buttons stay in sight where there is room for hardly more, as on a turned phone with large text.
 */
@Composable
fun QuestionDialog(
    question: String,
    explanation: String,
    @StringRes action: Int,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    actionColor: Color = Color.Unspecified,
) {
    val once = rememberOnce()
    AlertDialog(
        onDismissRequest = onClose,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    question,
                    Modifier.padding(bottom = Spacing.medium).semantics { heading() },
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(explanation)
            }
        },
        confirmButton = {
            TextButton({
                once {
                    onClose()
                    onConfirm()
                    true
                }
            }) { Text(stringResource(action), color = actionColor) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
