package com.mertcan.colorcanyy.ui.export

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.ExportResult
import com.mertcan.colorcanyy.data.ExportState
import com.mertcan.colorcanyy.data.ExportStep
import com.mertcan.colorcanyy.data.ExportTarget
import com.mertcan.colorcanyy.fakeengine.ExportFormat
import com.mertcan.colorcanyy.fakeengine.PhotoInfo
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlin.math.max
import kotlin.math.roundToInt

/** Every opening starts from the defaults; turning the phone keeps what was set. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(photo: PhotoInfo, limit: SizeLimit, exports: ExportState, viewModel: ExportViewModel, onClose: () -> Unit) {
    val running = (exports as? ExportState.Running)?.takeIf { it.photoId == photo.id }
    val failure = ((exports as? ExportState.Done)?.takeIf { it.photoId == photo.id }?.result as? ExportResult.Failed)?.reason
    var choice by rememberSaveable { mutableStateOf(ExportChoice()) }
    var target by rememberSaveable { mutableStateOf(ExportTarget.Gallery) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val sizes = remember(photo, limit) { ExportSizes(max(photo.width, photo.height).toInt(), (limit as? SizeLimit.Known)?.longEdge) }
    val scroll = rememberScrollState()
    val sizeHeading = remember { FocusRequester() }

    fun export(to: ExportTarget) {
        target = to
        denied = false
        sizes.settings(choice)?.let { viewModel.start(it, to) }
    }
    val save = rememberSaveToGallery(onAllowed = { export(ExportTarget.Gallery) }, onDenied = { denied = true })

    if (failure == ExportResult.Reason.OutOfMemory) LaunchedEffect(Unit) { sizeHeading.requestFocus() }

    ModalBottomSheet(
        // the back button also comes here while an export runs, and then means cancel
        onDismissRequest = {
            viewModel.cancel()
            onClose()
        },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        // a slip of the finger must not end a running export
        sheetGesturesEnabled = running == null,
        properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = running == null),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Options(photo, choice, sizes, enabled = running == null, scroll, sizeHeading, onChange = { choice = it })
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.medium, vertical = Spacing.small),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            val error = when {
                running != null -> null
                denied -> R.string.error_export_permission
                failure == ExportResult.Reason.OutOfMemory -> R.string.error_export_out_of_memory
                failure == ExportResult.Reason.StorageFull -> R.string.error_export_storage_full
                failure == ExportResult.Reason.Other || limit == SizeLimit.Unknown -> R.string.error_export
                limit is SizeLimit.Known && sizes.selected(choice) == null -> R.string.export_nothing_fits
                else -> null
            }
            if (error != null) {
                Text(
                    stringResource(error),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (error == R.string.error_export) {
                TextButton(onClick = { if (limit == SizeLimit.Unknown) viewModel.loadLimit() else if (target == ExportTarget.Gallery) save() else export(target) }) {
                    Text(stringResource(R.string.try_again))
                }
            }
            if (running != null) {
                Progress(running.step, onCancel = {
                    viewModel.cancel()
                    onClose()
                })
            } else {
                val busy = exports is ExportState.Cancelling || exports is ExportState.Running
                val ready = !busy && limit is SizeLimit.Known && sizes.settings(choice) != null
                val sideways = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                // next to each other on a turned phone, or little is left for the options
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.small), maxItemsInEachRow = if (sideways) 2 else 1) {
                    Button(save, Modifier.weight(1f), enabled = ready) { Text(stringResource(R.string.export_save)) }
                    OutlinedButton({ export(ExportTarget.Share) }, Modifier.weight(1f), enabled = ready) { Text(stringResource(R.string.share)) }
                }
                if (busy) {
                    Text(
                        stringResource(R.string.export_finishing),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.Options(
    photo: PhotoInfo,
    choice: ExportChoice,
    sizes: ExportSizes,
    enabled: Boolean,
    scroll: ScrollState,
    sizeHeading: FocusRequester,
    onChange: (ExportChoice) -> Unit,
) {
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(horizontal = Spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        Text(stringResource(R.string.export), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ExportFormat.entries.forEachIndexed { index, format ->
                SegmentedButton(
                    selected = choice.format == format,
                    onClick = { onChange(choice.copy(format = format)) },
                    shape = SegmentedButtonDefaults.itemShape(index, ExportFormat.entries.size),
                    enabled = enabled,
                ) { Text(stringResource(format.label)) }
            }
        }
        if (choice.format == ExportFormat.WEBP) Note(stringResource(R.string.export_lossless))

        Text(
            stringResource(R.string.export_size),
            Modifier.focusRequester(sizeHeading).focusable().semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Column(Modifier.selectableGroup()) {
            sizes.offered.forEach { option ->
                SizeRow(option, photo, sizes, selected = sizes.selected(choice) == option, enabled = enabled) { onChange(choice.copy(size = option)) }
            }
        }
        if (sizes.selected(choice) == SizeOption.Custom) {
            val valid = sizes.isCustomValid(choice)
            OutlinedTextField(
                value = sizes.customText(choice),
                onValueChange = { text -> onChange(choice.copy(size = SizeOption.Custom, customEdge = text.filter { it in '0'..'9' }.take(6))) },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = { Text(stringResource(R.string.export_custom_edge)) },
                supportingText = { Text(stringResource(R.string.export_custom_range, sizes.customRange.first, sizes.customRange.last)) },
                isError = !valid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
        }

        if (choice.format == ExportFormat.JPEG) Quality(choice.quality, enabled) { onChange(choice.copy(quality = it)) }

        SwitchRow(R.string.export_remove_location, checked = choice.removeLocation || choice.noMetadata, enabled = enabled && !choice.noMetadata) {
            onChange(choice.copy(removeLocation = it))
        }
        SwitchRow(
            R.string.export_remove_camera,
            checked = choice.removeCamera || choice.noMetadata,
            enabled = enabled && !choice.noMetadata,
            note = R.string.export_remove_camera_note,
        ) { onChange(choice.copy(removeCamera = it)) }
        SwitchRow(R.string.export_no_metadata, checked = choice.noMetadata, enabled = enabled) { onChange(choice.copy(noMetadata = it)) }
    }
}

@Composable
private fun SizeRow(option: SizeOption, photo: PhotoInfo, sizes: ExportSizes, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val fits = sizes.fits(option)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, enabled = enabled && fits, role = Role.RadioButton, onClick = onSelect),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, enabled = enabled && fits)
        Column(Modifier.weight(1f)) {
            Text(stringResource(option.label), style = MaterialTheme.typography.bodyLarge)
            if (option == SizeOption.Full) Note(stringResource(R.string.export_dimensions, photo.width.toInt(), photo.height.toInt()))
            option.edge?.let { Note(stringResource(R.string.export_edge, it)) }
            if (!fits) Note(stringResource(R.string.export_too_large))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Quality(quality: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val name = stringResource(R.string.export_quality)
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, style = MaterialTheme.typography.labelLarge)
            Text(quality.toString(), style = MaterialTheme.typography.labelLarge)
        }
        val state = remember { SliderState(quality.toFloat(), 0, 1f..100f) }
        Slider(
            state = state,
            onValueChange = {
                state.value = it
                onChange(it.roundToInt())
            },
            modifier = Modifier.semantics {
                contentDescription = name
                stateDescription = quality.toString()
            },
            enabled = enabled,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outline), // the default one is hardly there
        )
    }
}

@Composable
private fun SwitchRow(@StringRes name: Int, checked: Boolean, enabled: Boolean, @StringRes note: Int? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(name), style = MaterialTheme.typography.bodyLarge)
            if (note != null) Note(stringResource(note))
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun Note(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Progress(step: ExportStep, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(24.dp))
        Text(stringResource(step.label), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

/** Up to Android 9 the gallery needs a permission: says why first, then lets Android ask. */
@Composable
private fun rememberSaveToGallery(onAllowed: () -> Unit, onDenied: () -> Unit): () -> Unit {
    val context = LocalContext.current
    // not saved: after the phone is turned the question would open behind the sheet
    var explain by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { allowed -> if (allowed) onAllowed() else onDenied() }
    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            text = { Text(stringResource(R.string.export_permission_reason)) },
            confirmButton = {
                TextButton({
                    explain = false
                    ask.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }) { Text(stringResource(R.string.continue_)) }
            },
            dismissButton = { TextButton({ explain = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    return {
        val needed = Build.VERSION.SDK_INT < 29 &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        if (needed) explain = true else onAllowed()
    }
}

@get:StringRes
private val ExportFormat.label: Int
    get() = when (this) {
        ExportFormat.JPEG -> R.string.format_jpeg
        ExportFormat.PNG -> R.string.format_png
        ExportFormat.WEBP -> R.string.format_webp
    }

@get:StringRes
private val SizeOption.label: Int
    get() = when (this) {
        SizeOption.Full -> R.string.export_size_full
        SizeOption.Large -> R.string.export_size_large
        SizeOption.Medium -> R.string.export_size_medium
        SizeOption.Small -> R.string.export_size_small
        SizeOption.Custom -> R.string.export_size_custom
    }

@get:StringRes
private val ExportStep.label: Int
    get() = when (this) {
        ExportStep.Rendering -> R.string.export_rendering
        ExportStep.Saving -> R.string.export_saving
        ExportStep.PreparingToShare -> R.string.export_preparing_to_share
    }
