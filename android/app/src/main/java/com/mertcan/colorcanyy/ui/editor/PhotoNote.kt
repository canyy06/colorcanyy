package com.mertcan.colorcanyy.ui.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.ui.theme.Spacing

/** A few words on the photo, on a ground of their own: the photo can have any color. */
@Composable
fun PhotoNote(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier.padding(Spacing.small),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}
