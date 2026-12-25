package com.mertcan.colorcanyy.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Quality(quality: Int, enabled: Boolean = true, onChange: (Int) -> Unit) {
    val name = stringResource(R.string.export_quality)
    Column {
        // the slider says both
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, style = MaterialTheme.typography.labelLarge)
            Text(quality.toString(), style = MaterialTheme.typography.labelLarge)
        }
        val state = remember { SliderState(quality.toFloat(), 0, 1f..100f) }
        var hasFocus by remember { mutableStateOf(false) }
        fun change(value: Float) {
            state.value = value
            onChange(state.value.roundToInt())
        }
        Slider(
            state = state,
            onValueChange = ::change,
            modifier = Modifier.focusRing().onFocusChanged { hasFocus = it.hasFocus }.clearAndSetSemantics {
                // Material's own semantics are on a part inside, which would have no name
                contentDescription = name
                stateDescription = quality.toString()
                focused = hasFocus
                progressBarRangeInfo = ProgressBarRangeInfo(quality.toFloat(), 1f..100f, steps = 98)
                if (enabled) setProgress { target -> true.also { change(target) } } else disabled()
            },
            enabled = enabled,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outline), // the default one is hardly there
        )
    }
}

@Composable
fun SwitchRow(@StringRes name: Int, checked: Boolean, enabled: Boolean = true, @StringRes note: Int? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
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
fun Note(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
