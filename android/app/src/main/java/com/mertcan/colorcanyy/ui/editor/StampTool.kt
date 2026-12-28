package com.mertcan.colorcanyy.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.STAMP_LENGTH
import com.mertcan.colorcanyy.data.Stamp
import com.mertcan.colorcanyy.data.StampColors
import com.mertcan.colorcanyy.data.StampFormat
import com.mertcan.colorcanyy.data.StampOnPhoto
import com.mertcan.colorcanyy.data.StampStyle
import com.mertcan.colorcanyy.data.isWritable
import com.mertcan.colorcanyy.data.writable
import com.mertcan.colorcanyy.engine.StampCorner
import com.mertcan.colorcanyy.engine.StampFont
import com.mertcan.colorcanyy.ui.ChoiceChip
import com.mertcan.colorcanyy.ui.FollowHaptics
import com.mertcan.colorcanyy.ui.Note
import com.mertcan.colorcanyy.ui.SwitchRow
import com.mertcan.colorcanyy.ui.fadingEdges
import com.mertcan.colorcanyy.ui.theme.Spacing
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private val StampFont.label @StringRes get() = when (this) {
    StampFont.SEGMENT -> R.string.stamp_font_segment
    StampFont.TERMINAL -> R.string.stamp_font_terminal
    StampFont.PIXEL -> R.string.stamp_font_pixel
}

private val StampCorner.label @StringRes get() = when (this) {
    StampCorner.TOP_LEFT -> R.string.stamp_top_left
    StampCorner.TOP_RIGHT -> R.string.stamp_top_right
    StampCorner.BOTTOM_LEFT -> R.string.stamp_bottom_left
    StampCorner.BOTTOM_RIGHT -> R.string.stamp_bottom_right
}

/** Of the [StampColors], in their order. */
private val ColorNames = listOf(
    R.string.stamp_orange, R.string.stamp_yellow, R.string.stamp_red, R.string.stamp_green, R.string.stamp_blue, R.string.stamp_white,
)

/** The switch, and while it is on what the stamp says and looks like. Its sliders come below, and then the [StampCorners]. */
@Composable
fun StampPanel(shown: StampOnPhoto?, onChange: ((Stamp) -> Stamp) -> Unit, onType: () -> Unit) {
    val on = shown?.stamp?.on == true
    Box(Modifier.padding(horizontal = Spacing.medium)) {
        SwitchRow(R.string.stamp_switch, on, enabled = shown != null, note = R.string.stamp_note.takeIf { !on }) { now -> onChange { it.copy(on = now) } }
    }
    if (shown == null || !on) return
    val stamp = shown.stamp
    val style = stamp.style
    fun change(to: (StampStyle) -> StampStyle) = onChange { it.copy(style = to(it.style)) }

    Chips(R.string.stamp_font) { row ->
        StampFont.entries.forEach { font -> Chip(row, stringResource(font.label), style.font == font, { change { it.copy(font = font) } }) }
    }
    Chips(R.string.stamp_text) { row ->
        shown.date?.let { date ->
            StampFormat.entries.filter { it.isFor(style.font) }.forEach { format ->
                Chip(row, format.write(date, shown.language), !stamp.isOwn && style.writable == format, {
                    onChange { it.copy(isOwn = false, style = it.style.copy(format = format)) }
                })
            }
        }
        // the first time there is nothing to choose yet
        Chip(row, stringResource(R.string.stamp_own_text), stamp.isOwn, { if (stamp.own.isWritable(style.font)) onChange { it.copy(isOwn = true) } else onType() })
    }
    Column(Modifier.padding(horizontal = Spacing.medium)) {
        when {
            stamp.isOwn -> if (shown.text == null) {
                Text(stringResource(R.string.stamp_no_letters), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            shown.capturedAt == null -> Note(stringResource(if (stamp.date == null) R.string.stamp_no_date else R.string.stamp_date_of_your_own))
        }
        FlowRow {
            if (stamp.isOwn) TextButton(onType) { Text(stringResource(R.string.stamp_change_text)) }
            if (shown.capturedAt == null) {
                TextButton({ onChange { it.copy(date = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES), isOwn = false) } }) { Text(stringResource(R.string.stamp_today)) }
            }
        }
    }
    Chips(R.string.stamp_color) { row ->
        StampColors.forEachIndexed { index, rgb ->
            Chip(row, stringResource(ColorNames[index]), style.color == rgb, { change { it.copy(color = rgb) } }, rgb)
        }
        Chip(row, stringResource(R.string.stamp_own_color), style.color == null, { change { it.withOwnColor() } }, style.own?.rgb)
    }
}

@Composable
fun StampCorners(shown: StampOnPhoto?, onChange: ((Stamp) -> Stamp) -> Unit) {
    val stamp = shown?.stamp?.takeIf { it.on } ?: return
    Chips(R.string.stamp_corner) { row ->
        StampCorner.entries.forEach { corner ->
            Chip(row, stringResource(corner.label), stamp.style.corner == corner, { onChange { it.copy(style = it.style.copy(corner = corner)) } })
        }
    }
}

/** One of several under a [title]. They are in one row, because the panel is low, and it shows where it goes on. */
@Composable
private fun Chips(@StringRes title: Int, chips: @Composable (ScrollState) -> Unit) {
    val scroll = rememberScrollState()
    Text(
        stringResource(title),
        Modifier.padding(horizontal = Spacing.medium).padding(top = Spacing.small).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        Modifier.fillMaxWidth().fadingEdges(scroll).horizontalScroll(scroll).padding(horizontal = Spacing.medium).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) { chips(scroll) }
}

@Composable
private fun Chip(row: ScrollState, name: String, selected: Boolean, onSelect: () -> Unit, rgb: Int? = null) {
    /** From where to where it is in the [row]. */
    var place by remember { mutableStateOf(IntRange.EMPTY) }
    val margin = with(LocalDensity.current) { 32.dp.roundToPx() }
    // Again when a check mark has made one of them wider. Not a BringIntoViewRequester: that would scroll the panel too, down to
    // the last of the rows whenever they come.
    if (selected && !place.isEmpty()) {
        LaunchedEffect(place) {
            val (from, to) = place.first - margin to place.last + margin
            if (from < row.value) row.scrollTo(from) else if (to > row.value + row.viewportSize) row.scrollTo(to - row.viewportSize)
        }
    }
    val modifier = Modifier.onPlaced {
        val start = it.positionInParent().x.roundToInt()
        place = start..start + it.size.width
    }
    if (rgb == null) return ChoiceChip(name, selected, onSelect, modifier)
    val color = Color(0xFF000000.toInt() or rgb)
    ChoiceChip(name, selected, onSelect, modifier) {
        Box(Modifier.size(20.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            val mark = if (color.luminance() > 0.18f) Color.Black else Color.White
            if (selected) CompositionLocalProvider(LocalContentColor provides mark) { SegmentedButtonDefaults.ActiveIcon() }
        }
    }
}

/**
 * Asks for what the stamp is to say. Letters get into the field for the clock too, which cannot write them, or it would seem broken.
 * They are only taken in the other font that is offered then, so [onDone] has the font as well.
 */
@Composable
fun StampTextDialog(text: String, chosenFont: StampFont, onDone: (String, StampFont) -> Unit, onClose: () -> Unit) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(text, TextRange(0, text.length))) }
    var font by rememberSaveable { mutableStateOf(chosenFont) }
    val focus = remember { FocusRequester() }
    val isBeyondFont = field.text.isNotBlank() && !field.text.isWritable(font)
    fun done() {
        // what is typed now: the last key can have come after this was drawn
        val typed = field.text.trim()
        if (!typed.isWritable(font)) return
        onDone(typed, font)
        onClose()
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose,
        text = {
            FollowHaptics()
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val warning = stringResource(R.string.stamp_clock_no_letters)
                OutlinedTextField(
                    value = field,
                    onValueChange = { typed ->
                        // Terminal has all that the clock has
                        val kept = typed.text.writable(StampFont.TERMINAL)
                        val end = (typed.selection.end + kept.length - typed.text.length).coerceIn(0, kept.length)
                        field = if (kept == typed.text) typed else TextFieldValue(kept, TextRange(end))
                    },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { if (isBeyondFont) error(warning) },
                    label = { Text(stringResource(R.string.stamp_own_text)) },
                    supportingText = { Text(stringResource(if (font == StampFont.SEGMENT) R.string.stamp_rule_segment else R.string.stamp_rule, STAMP_LENGTH)) },
                    isError = isBeyondFont,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { done() }),
                    singleLine = true,
                )
                if (isBeyondFont) {
                    Text(
                        warning,
                        // under the line of the field above it
                        Modifier.padding(start = Spacing.medium, top = Spacing.small).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton({ font = StampFont.TERMINAL }, Modifier.padding(start = 4.dp)) { Text(stringResource(R.string.stamp_use_terminal)) }
                }
            }
        },
        confirmButton = { TextButton(::done, enabled = field.text.isNotBlank() && !isBeyondFont) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
