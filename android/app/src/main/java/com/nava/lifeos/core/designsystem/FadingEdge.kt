package com.nava.lifeos.core.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * GPU-composited horizontal alpha mask fading both left & right edges smoothly
 * (works identically in RTL and LTR so scrollable chip rails never hard-clip!).
 */
fun Modifier.horizontalFadingEdge(edgeWidth: Dp = 28.dp): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val w = size.width
        val edgePx = edgeWidth.toPx().coerceAtMost(w * 0.45f)
        if (w <= 0f || edgePx <= 0f) return@drawWithContent
        val startStop = (edgePx / w).coerceIn(0f, 0.49f)
        val endStop = (1f - startStop).coerceIn(0.51f, 1f)
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                startStop to Color.Black,
                endStop to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * GPU-composited vertical alpha mask fading chat messages softly beneath floating top & bottom glass chrome.
 */
fun Modifier.verticalFadingEdge(top: Dp = 24.dp, bottom: Dp = 28.dp): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val h = size.height
        if (h <= 0f) return@drawWithContent
        val topStop = (top.toPx() / h).coerceIn(0f, 0.3f)
        val bottomStop = (1f - (bottom.toPx() / h)).coerceIn(0.7f, 1f)
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                topStop to Color.Black,
                bottomStop to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
