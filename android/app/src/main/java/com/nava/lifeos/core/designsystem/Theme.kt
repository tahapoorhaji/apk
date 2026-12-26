package com.nava.lifeos.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.nova.lifeos.R

enum class ThemeMode { SYSTEM, DARK, LIGHT }
enum class AppLanguage { AUTO, FA, EN }

val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_extrabold, FontWeight.ExtraBold),
)

@Immutable
data class NavaColors(
    val isDark: Boolean,
    val background: Color,
    val surfaceElevated: Color,
    val glassFillTop: Color,
    val glassFillBottom: Color,
    val glassStrokeTop: Color,
    val glassStrokeBottom: Color,
    val glassChromeFill: Color,
    val glassAccentTint: Color,
    val accent: Color,
    val accentMint: Color,
    val accentCyan: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val danger: Color,
    val warning: Color,
    val success: Color,
    val divider: Color,
    val ambientPrimary: Color,
    val ambientSecondary: Color,
    val ambientTertiary: Color,
)

val NavaDarkColors = NavaColors(
    isDark = true,
    background = Color(0xFF07090D),
    surfaceElevated = Color(0xFF0E141E),
    glassFillTop = Color(0xCC172130),
    glassFillBottom = Color(0xB30D131D),
    glassStrokeTop = Color(0x3DFFFFFF),
    glassStrokeBottom = Color(0x14FFFFFF),
    glassChromeFill = Color(0xC70C121B),
    glassAccentTint = Color(0x2E10B981),
    accent = Color(0xFF10B981),
    accentMint = Color(0xFF34D399),
    accentCyan = Color(0xFF22D3EE),
    onAccent = Color(0xFF03140E),
    textPrimary = Color(0xFFF4F7FA),
    textSecondary = Color(0xFFB3C0D1),
    textMuted = Color(0xFF8C9BB0),
    danger = Color(0xFFF87171),
    warning = Color(0xFFFBBF24),
    success = Color(0xFF34D399),
    divider = Color(0x1FFFFFFF),
    ambientPrimary = Color(0x3810B981),
    ambientSecondary = Color(0x2434D399),
    ambientTertiary = Color(0x2222D3EE),
)

val NavaLightColors = NavaColors(
    isDark = false,
    background = Color(0xFFF4F7FA),
    surfaceElevated = Color(0xFFFFFFFF),
    glassFillTop = Color(0xE6FFFFFF),
    glassFillBottom = Color(0xCCF1F6FA),
    glassStrokeTop = Color(0xF5FFFFFF),
    glassStrokeBottom = Color(0x240F172A),
    glassChromeFill = Color(0xE0F7FAFC),
    glassAccentTint = Color(0x24059669),
    accent = Color(0xFF059669),
    accentMint = Color(0xFF10B981),
    accentCyan = Color(0xFF0891B2),
    onAccent = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF0B1320),
    textSecondary = Color(0xFF334155),
    textMuted = Color(0xFF526073),
    danger = Color(0xFFDC2626),
    warning = Color(0xFFD97706),
    success = Color(0xFF059669),
    divider = Color(0x1A0F172A),
    ambientPrimary = Color(0x2810B981),
    ambientSecondary = Color(0x2034D399),
    ambientTertiary = Color(0x2022D3EE),
)

val LocalNavaColors = staticCompositionLocalOf { NavaDarkColors }

private val NavaTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 21.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun NavaTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    isRtl: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (dark) NavaDarkColors else NavaLightColors
    val tier = androidx.compose.runtime.remember(context) { GlassTier.detect(context) }

    val materialScheme = if (dark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.accentMint,
            background = palette.background,
            surface = palette.surfaceElevated,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.accentMint,
            background = palette.background,
            surface = palette.surfaceElevated,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.danger,
        )
    }

    CompositionLocalProvider(
        LocalNavaColors provides palette,
        LocalGlassTier provides tier,
        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = NavaTypography,
            content = content,
        )
    }
}

object NavaThemeTokens {
    val colors: NavaColors
        @Composable get() = LocalNavaColors.current
    val glassTier: GlassTier
        @Composable get() = LocalGlassTier.current
}
