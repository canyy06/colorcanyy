package com.mertcan.colorcanyy.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** For a row that scrolls sideways: it fades out where it goes on, or a row cut between two of its parts would look complete. */
fun Modifier.fadingEdges(scroll: ScrollState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val edge = (32.dp.toPx() / size.width).coerceAtMost(0.5f)
        drawRect(
            Brush.horizontalGradient(
                0f to if (scroll.canScrollBackward) Color.Transparent else Color.Black,
                edge to Color.Black,
                1 - edge to Color.Black,
                1f to if (scroll.canScrollForward) Color.Transparent else Color.Black,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
