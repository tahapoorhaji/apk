package com.nava.lifeos.core.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    CONFIRM,
    ERROR,
}

/**
 * 120fps native Compose Liquid Voice Orb.
 * Reacts live to microphone rmsLevel and pauses animation frames completely when IDLE.
 */
@Composable
fun NavaVoiceOrb(
    state: OrbState,
    rmsLevel: Float,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
) {
    val colors = NavaThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val smoothRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.7f),
        label = "orbRms",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.65f),
        label = "orbPress",
    )

    val phase = if (state != OrbState.IDLE) {
        val inf = rememberInfiniteTransition(label = "navaOrbPhase")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        OrbState.THINKING -> 1600
                        OrbState.LISTENING -> 2400
                        OrbState.SPEAKING -> 2000
                        else -> 3200
                    },
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "phase",
        )
        p
    } else 0f

    val coreColor = when (state) {
        OrbState.LISTENING -> colors.accentMint
        OrbState.THINKING -> colors.accentCyan
        OrbState.SPEAKING -> Color(0xFF2DD4BF)
        OrbState.CONFIRM -> colors.warning
        OrbState.ERROR -> colors.danger
        OrbState.IDLE -> colors.accent
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale * (1f + if (state == OrbState.LISTENING) smoothRms * 0.10f else 0f)
                scaleY = pressScale * (1f + if (state == OrbState.LISTENING) smoothRms * 0.10f else 0f)
            }
            .clip(CircleShape)
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseR = this.size.minDimension * 0.36f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColor.copy(alpha = 0.50f), coreColor.copy(alpha = 0.14f), Color.Transparent),
                    center = c,
                    radius = this.size.minDimension * 0.50f,
                ),
                center = c,
                radius = this.size.minDimension * 0.50f,
            )

            // Reactive organic glass wave lobes when active
            if (state != OrbState.IDLE) {
                val amp = when (state) {
                    OrbState.LISTENING -> 0.08f + smoothRms * 0.16f
                    OrbState.SPEAKING -> 0.11f
                    OrbState.THINKING -> 0.07f
                    else -> 0.05f
                }
                for (ring in 0 until 2) {
                    val path = Path()
                    val steps = 40
                    val ringScale = 1.0f + ring * 0.14f
                    val ringOffset = ring * 1.4f
                    for (i in 0..steps) {
                        val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                        val wobble = sin(theta * 3f + phase + ringOffset) * 0.6f +
                            cos(theta * 2f - phase * 1.4f) * 0.4f
                        val r = baseR * ringScale * (1f + amp * wobble)
                        val x = c.x + cos(theta) * r
                        val y = c.y + sin(theta) * r
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    drawPath(
                        path = path,
                        color = coreColor.copy(alpha = if (ring == 0) 0.42f else 0.24f),
                        style = Stroke(width = if (ring == 0) 2.dp.toPx() else 1.2.dp.toPx()),
                    )
                }
            }

            // Glass sphere body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.85f),
                        coreColor.copy(alpha = 0.95f),
                        coreColor.copy(alpha = 0.55f),
                        Color(0xFF06251B),
                    ),
                    center = Offset(c.x - baseR * 0.28f, c.y - baseR * 0.28f),
                    radius = baseR * 1.28f,
                ),
                center = c,
                radius = baseR,
            )

            // Crisp specular lens rim
            drawCircle(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.12f)),
                ),
                center = c,
                radius = baseR,
                style = Stroke(width = 1.2.dp.toPx()),
            )

            // Geometric N/ن mini mark inside core
            val markPath = Path().apply {
                val mw = baseR * 0.62f
                val mh = baseR * 0.42f
                moveTo(c.x - mw * 0.85f, c.y + mh * 0.6f)
                cubicTo(
                    c.x - mw * 0.55f, c.y - mh * 0.2f,
                    c.x - mw * 0.45f, c.y - mh * 0.95f,
                    c.x - mw * 0.15f, c.y - mh * 0.85f,
                )
                cubicTo(
                    c.x + mw * 0.15f, c.y - mh * 0.75f,
                    c.x + mw * 0.25f, c.y + mh * 0.85f,
                    c.x + mw * 0.58f, c.y + mh * 0.62f,
                )
                cubicTo(
                    c.x + mw * 0.75f, c.y + mh * 0.45f,
                    c.x + mw * 0.82f, c.y - mh * 0.2f,
                    c.x + mw * 0.9f, c.y - mh * 0.65f,
                )
            }
            drawPath(
                path = markPath,
                color = Color.White.copy(alpha = 0.95f),
                style = Stroke(width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
            drawCircle(
                color = Color.White,
                radius = baseR * 0.11f,
                center = Offset(c.x + baseR * 0.26f, c.y - baseR * 0.18f),
            )
        }
    }
}
