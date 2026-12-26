package com.nava.lifeos.core.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.cos
import kotlin.math.sin

/**
 * Rich Obsidian (dark) / Alabaster (light) ambient radial mesh behind Liquid Glass surfaces.
 * Automatically pauses drift animation when app leaves RESUMED state.
 */
@Composable
fun NavaAmbientBackground(
    modifier: Modifier = Modifier,
) {
    val colors = NavaThemeTokens.colors
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val drift = if (isResumed) {
        val inf = rememberInfiniteTransition(label = "navaAmbient")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ambientDrift",
        )
        p
    } else 0f

    Box(modifier = modifier.fillMaxSize().background(colors.background)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val topRight = Offset(
                x = w * (0.78f + 0.08f * sin(drift)),
                y = h * (0.16f + 0.04f * cos(drift)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.ambientPrimary, Color.Transparent),
                    center = topRight,
                    radius = w * 0.85f,
                ),
                center = topRight,
                radius = w * 0.85f,
            )

            val midLeft = Offset(
                x = w * (0.18f + 0.07f * cos(drift * 0.8f)),
                y = h * (0.48f + 0.06f * sin(drift * 0.8f)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.ambientTertiary, Color.Transparent),
                    center = midLeft,
                    radius = w * 0.72f,
                ),
                center = midLeft,
                radius = w * 0.72f,
            )

            val bottomCenter = Offset(
                x = w * (0.52f + 0.10f * sin(drift * 0.6f + 1.2f)),
                y = h * (0.88f + 0.03f * cos(drift * 0.6f)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.ambientSecondary, Color.Transparent),
                    center = bottomCenter,
                    radius = w * 0.88f,
                ),
                center = bottomCenter,
                radius = w * 0.88f,
            )
        }
    }
}
