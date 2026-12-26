package com.nava.lifeos.core.designsystem

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 3-Tier hardware-adaptive Liquid Glass fidelity detector (computed once at startup).
 * - TIER_1_SHADER: API 33+ non-low-RAM -> AGSL RuntimeShader optical rim refraction + frosted depth.
 * - TIER_2_BLUR: API 31-32 -> RenderEffect native blur on static chrome + crisp specular gradients.
 * - TIER_3_GRADIENT: API 24-30 or low-RAM -> zero-blur multi-stop Liquid Glass simulation locked at 60fps.
 */
@Immutable
enum class GlassTier {
    TIER_1_SHADER,
    TIER_2_BLUR,
    TIER_3_GRADIENT;

    companion object {
        fun detect(context: Context): GlassTier {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val lowRam = am?.isLowRamDevice == true
            if (lowRam) return TIER_3_GRADIENT
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> TIER_1_SHADER
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> TIER_2_BLUR
                else -> TIER_3_GRADIENT
            }
        }
    }
}

val LocalGlassTier = staticCompositionLocalOf { GlassTier.TIER_3_GRADIENT }
