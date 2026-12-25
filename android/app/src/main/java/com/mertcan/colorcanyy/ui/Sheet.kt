package com.mertcan.colorcanyy.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import com.mertcan.colorcanyy.ui.settings.LocalSettings

/** A page that comes up from below, as tall as what is in it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onClose,
    sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = MaterialTheme.colorScheme.onSurface,
    content = {
        FollowHaptics()
        content()
    },
)

/** Dialogs and sheets are windows of their own: a long press on their text ticks unless each is told. */
@Composable
fun FollowHaptics() {
    val view = LocalView.current
    val on = LocalSettings.current.haptics
    SideEffect { view.isHapticFeedbackEnabled = on }
}
