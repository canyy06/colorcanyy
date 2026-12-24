package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.Control
import com.mertcan.colorcanyy.ui.theme.Spacing
import java.util.Locale
import kotlinx.coroutines.delay

/** The sliders of [section], and the buttons for the other sections of its tool. */
@Composable
fun ToolPanel(section: Section, controls: Map<String, Control>, actions: SliderActions, onSection: (Section) -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val resources = LocalResources.current
    var announcement by remember { mutableStateOf("") }
    /** The slider the announcement is about. */
    var announced by remember { mutableStateOf<String?>(null) }
    // cleared once it was read out or is not true any more: the same words again would be no change to announce
    val outdated = controls[announced]?.let { it.value != it.spec.default } == true
    LaunchedEffect(announcement, outdated) {
        if (!outdated) delay(3000)
        announcement = ""
    }

    Column(modifier) {
        val sections = section.tool.sections
        if (sections.size > 1) {
            BoxWithConstraints(Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small)) {
                // as wide as the panel, or as its words need: with large text it scrolls
                SingleChoiceSegmentedButtonRow(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth)) {
                    sections.forEachIndexed { index, it ->
                        val view = remember { BringIntoViewRequester() }
                        var width by remember { mutableIntStateOf(0) }
                        // again when the check mark has made it wider
                        if (it == section) LaunchedEffect(width) { view.bringIntoView() }
                        SegmentedButton(
                            it == section, { onSection(it) }, SegmentedButtonDefaults.itemShape(index, sections.size),
                            Modifier.bringIntoViewRequester(view).onSizeChanged { size -> width = size.width },
                        ) {
                            Text(stringResource(it.label), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
        key(section) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = Spacing.small)) {
                section.groups.forEach { group ->
                    val title = group.title?.let { stringResource(it) }
                    if (title != null) {
                        Text(
                            title,
                            Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small).semantics { heading() },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    group.sliders.forEach { slider ->
                        val control = controls[slider.id] ?: return@forEach
                        val fullName = fullName(slider, group)
                        val announcing = object : SliderActions by actions {
                            override fun reset(id: String): Boolean {
                                if (!actions.reset(id)) return false
                                announced = id
                                announcement = resources.getString(R.string.reset_done, fullName, control.spec.format(control.spec.default, locale))
                                return true
                            }
                        }
                        ValueSlider(stringResource(slider.name), control, locale, announcing, fullName = fullName)
                    }
                }
            }
        }
        Box(
            Modifier.size(1.dp).semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement
            },
        )
    }
}

/** The name that also says which of the sliders with this name it is. */
@Composable
private fun fullName(slider: SliderEntry, group: SliderGroup): String {
    val name = stringResource(slider.name)
    return group.title?.let { "$name, ${stringResource(it)}" } ?: name
}

/** Asks for the value of a slider as a number. */
@Composable
fun NumberDialog(control: Control, onDone: (Double) -> Unit, onClose: () -> Unit) {
    val spec = control.spec
    val locale: Locale = LocalConfiguration.current.locales[0]
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val text = spec.format(control.value, locale).removePrefix("+")
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    val number = spec.parse(field.text)
    val focus = remember { FocusRequester() }
    fun done() {
        // not the one above: the last key can have come after this was drawn
        onDone(spec.parse(field.text) ?: return)
        onClose()
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose,
        text = {
            OutlinedTextField(
                value = field,
                label = {
                    Section.entries.flatMap { it.groups.asList() }.forEach { group ->
                        group.sliders.firstOrNull { it.id == spec.id }?.let { Text(fullName(it, group)) }
                    }
                },
                onValueChange = { field = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                // many number keyboards have no minus key
                trailingIcon = if (!spec.signed) {
                    null
                } else {
                    {
                        val changeSign = stringResource(R.string.change_sign)
                        TextButton(
                            onClick = {
                                val text = field.text.trim().let { if (it.startsWith('−') || it.startsWith('-')) it.drop(1) else "−" + it.removePrefix("+") }
                                field = TextFieldValue(text, TextRange(text.length))
                            },
                            modifier = Modifier.semantics { contentDescription = changeSign },
                        ) { Text("±") }
                    }
                },
                supportingText = { Text(stringResource(if (number == null) R.string.value_invalid else R.string.value_range, spec.format(spec.min, locale), spec.format(spec.max, locale))) },
                isError = number == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { done() }),
                singleLine = true,
            )
        },
        confirmButton = { TextButton(::done, enabled = number != null) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
