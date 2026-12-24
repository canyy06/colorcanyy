package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.ui.theme.Spacing

/** Chooses which of a section's groups the sliders are for: the mixer's by their color, the others by name. */
@Composable
fun GroupPicker(groups: List<SliderGroup>, colors: List<Color>?, selected: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints {
        val width = (maxWidth - Spacing.small * 2) / groups.size
        val scroll = rememberScrollState()
        val (edge, gap) = if (colors == null) Spacing.medium to Spacing.small else Spacing.small to 0.dp
        val widths = remember { mutableStateListOf(*Array(groups.size) { 0 }) }
        val density = LocalDensity.current
        // only this row: BringIntoViewRequester would scroll the whole panel up to it when the phone turns
        LaunchedEffect(selected, widths.toList(), scroll.viewportSize) {
            if (scroll.viewportSize == 0 || 0 in widths) return@LaunchedEffect
            with(density) {
                val start = edge.roundToPx() + widths.take(selected).sum() + gap.roundToPx() * selected
                val end = start + widths[selected]
                val beside = 24.dp.roundToPx() // shows that there is more
                if (start - beside < scroll.value) {
                    scroll.animateScrollTo(start - beside)
                } else if (end + beside > scroll.value + scroll.viewportSize) {
                    scroll.animateScrollTo(end + beside - scroll.viewportSize)
                }
            }
        }
        Row(
            Modifier.horizontalScroll(scroll).padding(horizontal = edge).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            groups.forEachIndexed { index, group ->
                val name = stringResource(checkNotNull(group.title))
                val modifier = Modifier.onSizeChanged { widths[index] = it.width }.focusRing()
                if (colors == null) {
                    val edge = MaterialTheme.colorScheme.outline
                    FilterChip(
                        index == selected, { onSelect(index) }, { Text(name, maxLines = 1) },
                        modifier.semantics { role = Role.RadioButton },
                        leadingIcon = if (index == selected) ({ SegmentedButtonDefaults.ActiveIcon() }) else null,
                        border = FilterChipDefaults.filterChipBorder(true, index == selected, borderColor = edge, selectedBorderColor = edge, selectedBorderWidth = 1.dp),
                    )
                } else {
                    Band(name, colors[index], index == selected, { onSelect(index) }, modifier.widthIn(min = maxOf(width, 48.dp)))
                }
            }
        }
    }
}

@Composable
private fun Band(name: String, color: Color, selected: Boolean, onSelect: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.heightIn(min = 56.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(28.dp).border(2.dp, if (selected) scheme.onSurface else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(color),
        )
        Text(name, color = if (selected) scheme.onSurface else scheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
