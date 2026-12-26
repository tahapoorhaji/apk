package com.nava.lifeos.core.designsystem

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * AGSL Liquid Glass Rim & Specular Dispersion Shader (API 33+ Tier 1).
 * Lightweight per-card pass rendering organic top-left Fresnel sheen + subtle emerald rim light
 * locked at 90-120fps without full-screen texture readbacks.
 */
private const val LIQUID_GLASS_AGSL = """
    uniform float2 uSize;
    uniform float uRadius;
    uniform float4 uTint;
    uniform float uDark;

    float sdRoundRect(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 coord) {
        float2 halfSize = uSize * 0.5;
        float2 p = coord - halfSize;
        float d = sdRoundRect(p, halfSize - 1.0, min(uRadius, min(halfSize.x, halfSize.y)));
        if (d > 0.5) return half4(0.0);

        float2 uv = coord / max(uSize, float2(1.0));
        // Subtle vertical depth + top Fresnel sheen
        float topSheen = pow(max(0.0, 1.0 - uv.y * 1.6), 2.1);
        float edgeBand = smoothstep(-8.0, 0.0, d);
        float rimTop = smoothstep(-2.4, 0.0, d) * max(0.25, 1.0 - uv.y * 1.15);
        float diagonalLight = exp(-pow((uv.x * 0.72 + uv.y * 0.28 - 0.18), 2.0) * 14.0) * edgeBand;

        float3 baseCol = uTint.rgb;
        float baseAlpha = uTint.a;

        // Luminous glass body highlight
        float3 specular = mix(float3(1.0), float3(0.20, 0.85, 0.62), 0.28);
        float3 col = baseCol + specular * (topSheen * (uDark > 0.5 ? 0.11 : 0.30));
        col += float3(1.0) * (rimTop * (uDark > 0.5 ? 0.26 : 0.62));
        col += float3(0.18, 0.88, 0.64) * (diagonalLight * (uDark > 0.5 ? 0.18 : 0.14));

        float a = clamp(baseAlpha + rimTop * 0.18 + diagonalLight * 0.08, 0.0, 0.96);
        return half4(col * a, a);
    }
"""

@Composable
fun NavaGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tint: Color? = null,
    isChrome: Boolean = false,
    accentRim: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = NavaThemeTokens.colors
    val tier = NavaThemeTokens.glassTier
    val shape: Shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.97f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "glassPress",
    )

    val topColor = when {
        tint != null -> tint.copy(alpha = (tint.alpha * 1.15f).coerceAtMost(0.92f))
        isChrome -> colors.glassChromeFill
        else -> colors.glassFillTop
    }
    val bottomColor = when {
        tint != null -> tint.copy(alpha = (tint.alpha * 0.85f).coerceAtMost(0.84f))
        isChrome -> colors.glassChromeFill.copy(alpha = (colors.glassChromeFill.alpha * 0.9f))
        else -> colors.glassFillBottom
    }
    val strokeTop = if (accentRim) colors.accentMint.copy(alpha = 0.65f) else colors.glassStrokeTop
    val strokeBottom = if (accentRim) colors.accent.copy(alpha = 0.22f) else colors.glassStrokeBottom

    val baseMod = modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)

    val styledMod = when (tier) {
        GlassTier.TIER_1_SHADER -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val baseTint = tint ?: if (isChrome) colors.glassChromeFill else colors.glassFillTop
                val isDarkFloat = if (colors.isDark) 1f else 0f
                val shader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
                baseMod
                    .drawWithCache {
                        val radiusPx = cornerRadius.toPx()
                        val brush = androidx.compose.ui.graphics.ShaderBrush(shader)
                        onDrawBehind {
                            shader.setFloatUniform("uSize", size.width, size.height)
                            shader.setFloatUniform("uRadius", radiusPx)
                            shader.setFloatUniform(
                                "uTint",
                                baseTint.red,
                                baseTint.green,
                                baseTint.blue,
                                baseTint.alpha,
                            )
                            shader.setFloatUniform("uDark", isDarkFloat)
                            drawRoundRect(
                                brush = brush,
                                cornerRadius = CornerRadius(radiusPx, radiusPx),
                            )
                        }
                    }
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(listOf(strokeTop, strokeBottom)),
                        shape = shape,
                    )
            } else {
                applyGradientGlass(baseMod, shape, cornerRadius, topColor, bottomColor, strokeTop, strokeBottom, colors.isDark)
            }
        }
        GlassTier.TIER_2_BLUR -> {
            val withBlur = if (isChrome && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                baseMod.graphicsLayer {
                    renderEffect = RenderEffect.createBlurEffect(0.5f, 0.5f, Shader.TileMode.CLAMP)
                        .asComposeRenderEffect()
                }
            } else baseMod
            applyGradientGlass(withBlur, shape, cornerRadius, topColor, bottomColor, strokeTop, strokeBottom, colors.isDark)
        }
        GlassTier.TIER_3_GRADIENT -> {
            applyGradientGlass(baseMod, shape, cornerRadius, topColor, bottomColor, strokeTop, strokeBottom, colors.isDark)
        }
    }

    val clickableMod = if (onClick != null) {
        styledMod.clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else styledMod

    Box(
        modifier = clickableMod.padding(contentPadding),
        content = content,
    )
}

private fun applyGradientGlass(
    modifier: Modifier,
    shape: Shape,
    cornerRadius: Dp,
    topColor: Color,
    bottomColor: Color,
    strokeTop: Color,
    strokeBottom: Color,
    isDark: Boolean,
): Modifier = modifier
    .background(Brush.verticalGradient(listOf(topColor, bottomColor)), shape)
    .drawWithCache {
        val r = cornerRadius.toPx()
        val sheenBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.14f else 0.55f),
                Color.Transparent,
            ),
            startY = 0f,
            endY = size.height * 0.45f,
        )
        onDrawBehind {
            drawRoundRect(
                brush = sheenBrush,
                topLeft = Offset(1f, 1f),
                size = Size((size.width - 2f).coerceAtLeast(0f), (size.height * 0.45f).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(r, r),
            )
            // Crisp top specular hairline simulating curved glass lip
            drawRoundRect(
                color = Color.White.copy(alpha = if (isDark) 0.18f else 0.85f),
                topLeft = Offset(0.5f, 0.5f),
                size = Size((size.width - 1f).coerceAtLeast(0f), (size.height - 1f).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
    .border(
        width = 0.8.dp,
        brush = Brush.verticalGradient(listOf(strokeTop, strokeBottom)),
        shape = shape,
    )
