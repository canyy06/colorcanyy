package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.IconAction

private enum class MenuPage { Copy, History, Reset }

/** What can be done with all of the photo's settings at once: the menu in the top bar and the pages it opens. */
@Composable
fun EditorMenu(state: EditorState, viewModel: EditorViewModel) {
    val canPaste by viewModel.canPaste.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<MenuPage?>(null) }
    val photo = state.photo
    val close = { page = null }

    Box {
        IconAction(R.drawable.ic_more_vert, R.string.menu_more, enabled = photo != null && state.controls.isNotEmpty()) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            @Composable
            fun Item(@StringRes name: Int, enabled: Boolean = true, onClick: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(name)) },
                onClick = {
                    open = false
                    onClick()
                },
                enabled = enabled,
            )
            Item(R.string.copy_settings) { page = MenuPage.Copy }
            Item(R.string.paste_settings, enabled = canPaste, onClick = viewModel::paste)
            Item(R.string.history) { page = MenuPage.History }
            Item(R.string.reset_all, enabled = photo?.edited == true) { page = MenuPage.Reset }
            val favorite = photo?.favorite == true
            Item(if (favorite) R.string.favorite_remove else R.string.favorite_add) { viewModel.setFavorite(!favorite) }
        }
    }

    when (page) {
        MenuPage.Copy -> CopySheet(onCopy = viewModel::copy, onClose = close)
        MenuPage.History -> HistorySheet(viewModel, onClose = close)
        MenuPage.Reset -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.reset_all_question)) },
            text = { Text(stringResource(R.string.reset_all_explanation)) },
            confirmButton = {
                TextButton({
                    close()
                    viewModel.resetAll()
                }) { Text(stringResource(R.string.reset)) }
            },
            dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
        )
        null -> Unit
    }
}
