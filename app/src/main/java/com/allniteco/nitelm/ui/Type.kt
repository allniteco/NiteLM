package com.allniteco.nitelm.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val tightPlatformStyle = PlatformTextStyle(includeFontPadding = false)

private fun niteTextStyle(
    fontWeight: FontWeight,
    fontSize: Int,
    lineHeight: Int,
    letterSpacing: Float = 0f,
) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = fontWeight,
    fontSize = fontSize.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing.sp,
    platformStyle = tightPlatformStyle,
)

/**
 * Body 17/26 and titles 17 SemiBold match the reference app's measured text on a 480 dpi device.
 * Complete Material 3 type scale (all 15 roles) so no component falls back to library
 * defaults. Display and headline roles use modest tracking. Body roles retain system font fallback
 * and neutral tracking for English and Bangla.
 */
val NiteTypography = Typography(
    displayLarge = niteTextStyle(FontWeight.Medium, 52, 58, -0.5f),
    displayMedium = niteTextStyle(FontWeight.Medium, 44, 50, -0.4f),
    displaySmall = niteTextStyle(FontWeight.Medium, 38, 44, -0.3f),
    headlineLarge = niteTextStyle(FontWeight.Medium, 28, 34, -0.25f),
    headlineMedium = niteTextStyle(FontWeight.Medium, 24, 30, -0.2f),
    headlineSmall = niteTextStyle(FontWeight.Medium, 24, 30, -0.15f),
    titleLarge = niteTextStyle(FontWeight.Medium, 20, 28, -0.1f),
    titleMedium = niteTextStyle(FontWeight.SemiBold, 17, 24),
    titleSmall = niteTextStyle(FontWeight.Medium, 15, 20),
    bodyLarge = niteTextStyle(FontWeight.Normal, 17, 26),
    bodyMedium = niteTextStyle(FontWeight.Normal, 15, 22),
    bodySmall = niteTextStyle(FontWeight.Normal, 13, 18),
    labelLarge = niteTextStyle(FontWeight.Medium, 15, 20),
    labelMedium = niteTextStyle(FontWeight.Medium, 13, 18),
    labelSmall = niteTextStyle(FontWeight.Medium, 11, 16, 0.3f),
)
