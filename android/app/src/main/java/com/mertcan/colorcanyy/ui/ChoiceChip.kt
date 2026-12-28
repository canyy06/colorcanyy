package com.mertcan.colorcanyy.ui

import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One of several, of which exactly one is chosen. */
@Composable
fun ChoiceChip(
    name: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = if (selected) ({ SegmentedButtonDefaults.ActiveIcon() }) else null,
) {
    val edge = MaterialTheme.colorScheme.outline
    FilterChip(
        selected, onSelect, { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier.focusRing().semantics { role = Role.RadioButton },
        enabled = enabled,
        leadingIcon = icon,
        border = FilterChipDefaults.filterChipBorder(enabled, selected, borderColor = edge, selectedBorderColor = edge, selectedBorderWidth = 1.dp),
    )
}
