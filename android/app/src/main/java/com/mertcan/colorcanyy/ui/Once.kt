package com.mertcan.colorcanyy.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * For the button that ends a dialog or sheet: while the app is busy, a hurried second tap comes before the first one has closed it.
 * What it is given returns false when the dialog stays, and can then run again.
 */
@Composable
fun rememberOnce(): (() -> Boolean) -> Unit {
    var done by remember { mutableStateOf(false) }
    return { work -> if (!done) done = work() }
}

/** Opens a screen of Android to pick something. Not a second one on top of it, which a hurried second tap would do. */
@Composable
fun <I, O> rememberPicker(contract: ActivityResultContract<I, O>, onPicked: (O) -> Unit): (I) -> Unit {
    var open by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(contract) {
        open = false
        onPicked(it)
    }
    return { input ->
        if (!open) {
            open = true
            launcher.launch(input)
        }
    }
}
