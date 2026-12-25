package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.ui.theme.Spacing

/** A few words on the photo, on a ground of their own: the photo can have any color. A screen reader says the [announced] ones. */
@Composable
fun PhotoNote(text: String, modifier: Modifier = Modifier, announced: Boolean = false) {
    Surface(
        modifier.padding(Spacing.small),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        val live = if (announced) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
        Text(text, live.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}
