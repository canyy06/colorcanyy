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
import androidx.compose.ui.Alignment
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
import com.mertcan.colorcanyy.ui.FollowHaptics
import com.mertcan.colorcanyy.ui.theme.Spacing
import java.util.Locale
import kotlinx.coroutines.delay

/** The sliders of [section], and the buttons for the other sections of its tool. */
@Composable
fun ToolPanel(
    section: Section,
    controls: Map<String, Control>,
    actions: SliderActions,
    onSection: (Section) -> Unit,
    modifier: Modifier = Modifier,
    blackAndWhite: Boolean = false,
    /** Which of the section's choices is open. */
    chosen: Int = 0,
    onChosen: (Int) -> Unit = {},
    /** What stays above the buttons for the sections, and whether these are there. */
    top: @Composable () -> Unit = {},
    hasSections: Boolean = true,
    /** What the section has besides sliders. */
    above: @Composable () -> Unit = {},
    below: @Composable () -> Unit = {},
    /** What they did, for a screen reader: said from here, where it cannot scroll away. */
    said: String = "",
) {
    val locale = LocalConfiguration.current.locales[0]
    val resources = LocalResources.current
    var announcement by remember { mutableStateOf("") }
    /** The adjustments the announcement is about. */
    var announced by remember { mutableStateOf(emptySet<String>()) }
    // cleared once it was read out or is not true any more: the same words again would be no change to announce
    val outdated = announced.any { id -> controls[id]?.let { it.value != it.spec.default } == true }
    LaunchedEffect(announcement, outdated) {
        if (!outdated) delay(3000)
        announcement = ""
    }

    fun announcing(done: String) = object : SliderActions by actions {
        override fun reset(ids: Set<String>): Boolean {
            if (!actions.reset(ids)) return false
            announced = ids
            announcement = done
            return true
        }
    }

    Column(modifier) {
        top()
        val sections = section.tool.sections
        if (sections.size > 1 && hasSections) {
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
                above()
                val greys = section.greys?.takeIf { blackAndWhite }
                val choice = section.choices.getOrNull(chosen)?.takeIf { greys == null }
                if (choice != null) {
                    GroupPicker(section.choices, BandColors.takeIf { section == Section.Mixer }, chosen, onChosen)
                    val region = stringResource(checkNotNull(choice.title))
                    val (hue, saturation) = List(2) { index -> choice.sliders.getOrNull(index)?.let { controls[it.id] } }
                    if (section == Section.Grading && hue != null && saturation != null) {
                        val actionsForAll = announcing(resources.getString(R.string.region_reset, region))
                        val all = choice.sliders.map { it.id }.toSet()
                        val name = stringResource(R.string.color_wheel, region)
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Spacing.small), Alignment.Center) {
                            // a finger on the wheel does not scroll: there is room for one beside it, in half of a split screen too
                            val size = (maxWidth - 64.dp).coerceIn(96.dp, 160.dp)
                            ColorWheel(name, hue, saturation, all, locale, actionsForAll, Modifier.size(size))
                        }
                    }
                }
                (listOfNotNull(greys, choice) + section.groups).forEach { group ->
                    val title = group.title?.takeIf { group !== choice }?.let { stringResource(it) }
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
                        val done = resources.getString(R.string.reset_done, fullName, control.spec.format(control.spec.default, locale))
                        // a finger or key that holds one band's slider has nothing to do with the next band's
                        key(slider.id) { ValueSlider(stringResource(slider.name), control, locale, announcing(done), fullName = fullName) }
                    }
                }
                below()
            }
        }
        Box(
            Modifier.size(1.dp).semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement.ifEmpty { said }
            },
        )
    }
}

/** The name that also says which of the sliders with this name it is. */
@Composable
internal fun fullName(slider: SliderEntry, group: SliderGroup): String {
    val name = stringResource(slider.name)
    // the curve's sliders are the only ones of their section
    return group.title?.takeIf { it != R.string.curve_parametric }?.let { "$name, ${stringResource(it)}" } ?: name
}

/** Asks for the value of a slider as a number. */
@Composable
fun NumberDialog(control: Control, onDone: (Double) -> Unit, onClose: () -> Unit) {
    val spec = control.spec
    val locale: Locale = LocalConfiguration.current.locales[0]
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val text = spec.number(control.value, locale).removePrefix("+")
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    /** The value can lie between the steps, as a white balance from the photo does: left alone, it stays there. */
    val unchanged = rememberSaveable { field.text }
    val number = spec.parse(field.text)
    val focus = remember { FocusRequester() }
    fun done() {
        // not the one above: the last key can have come after this was drawn
        val typed = spec.parse(field.text) ?: return
        if (field.text != unchanged) onDone(typed)
        onClose()
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose,
        text = {
            FollowHaptics()
            OutlinedTextField(
                value = field,
                label = {
                    Section.entries.flatMap { it.allGroups }.forEach { group ->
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
