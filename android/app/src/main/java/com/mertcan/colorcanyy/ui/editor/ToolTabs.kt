package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.ui.fadingEdges
import com.mertcan.colorcanyy.ui.focusRing

/** The tools next to each other, as wide as the screen; with large text they scroll. */
@Composable
fun ToolTabs(selected: Tool, onSelect: (Tool) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val width = maxWidth / Tool.entries.size
        val scroll = rememberScrollState()
        Row(Modifier.fadingEdges(scroll).horizontalScroll(scroll).selectableGroup()) {
            Tool.entries.forEach { ToolTab(it, it == selected, onSelect, Modifier.widthIn(min = width)) }
        }
    }
}

/** The tools below each other, for a turned phone. */
@Composable
fun ToolRail(selected: Tool, onSelect: (Tool) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
        Tool.entries.forEach { ToolTab(it, it == selected, onSelect, Modifier.widthIn(min = 80.dp)) }
    }
}

@Composable
private fun ToolTab(tool: Tool, selected: Boolean, onSelect: (Tool) -> Unit, modifier: Modifier) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val view = remember { BringIntoViewRequester() }
    if (selected) LaunchedEffect(Unit) { view.bringIntoView() }
    Column(
        modifier
            .heightIn(min = 64.dp)
            .bringIntoViewRequester(view)
            .focusRing()
            .selectable(selected, role = Role.Tab) { onSelect(tool) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(tool.icon), contentDescription = null, tint = color)
        Text(stringResource(tool.label), color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        // colour is not the only sign of the open tab
        Box(Modifier.size(24.dp, 3.dp).clip(CircleShape).background(if (selected) color else Color.Transparent))
    }
}
