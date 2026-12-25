package com.mertcan.colorcanyy.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.ui.settings.LocalSettings

/** A page that comes up from below, as tall as what is in it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onClose,
    sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = MaterialTheme.colorScheme.onSurface,
    dragHandle = { if (!isCramped()) BottomSheetDefaults.DragHandle() },
    content = {
        FollowHaptics()
        content()
    },
)

/**
 * On a turned phone the keyboard leaves a sheet hardly more than the field that is typed in. Its buttons have to scroll with the
 * rest then, instead of staying below it.
 */
@Composable
fun isCramped() = with(LocalDensity.current) { WindowInsets.ime.getBottom(this) > 0 && LocalWindowInfo.current.containerSize.height.toDp() < 480.dp }

/** Dialogs and sheets are windows of their own: a long press on their text ticks unless each is told. */
@Composable
fun FollowHaptics() {
    val view = LocalView.current
    val on = LocalSettings.current.haptics
    SideEffect { view.isHapticFeedbackEnabled = on }
}
