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
 * Complete Material 3 type scale (all 15 roles) so no component falls back to library
 * defaults. Display/headline sizes use slightly tightened tracking for a crisp, Apple-like
 * feel; body and label sizes keep neutral tracking for legibility in English and Bangla.
 */
val NiteTypography = Typography(
    displayLarge = niteTextStyle(FontWeight.Bold, 52, 58, -0.5f),
    displayMedium = niteTextStyle(FontWeight.Bold, 44, 50, -0.4f),
    displaySmall = niteTextStyle(FontWeight.Bold, 38, 44, -0.3f),
    headlineLarge = niteTextStyle(FontWeight.Bold, 30, 36, -0.25f),
    headlineMedium = niteTextStyle(FontWeight.Bold, 24, 30, -0.2f),
    headlineSmall = niteTextStyle(FontWeight.SemiBold, 24, 30, -0.15f),
    titleLarge = niteTextStyle(FontWeight.SemiBold, 20, 26, -0.1f),
    titleMedium = niteTextStyle(FontWeight.SemiBold, 16, 22),
    titleSmall = niteTextStyle(FontWeight.Medium, 14, 20, 0.1f),
    bodyLarge = niteTextStyle(FontWeight.Normal, 16, 24),
    bodyMedium = niteTextStyle(FontWeight.Normal, 14, 20),
    bodySmall = niteTextStyle(FontWeight.Normal, 12, 16, 0.2f),
    labelLarge = niteTextStyle(FontWeight.SemiBold, 14, 20),
    labelMedium = niteTextStyle(FontWeight.Medium, 12, 16),
    labelSmall = niteTextStyle(FontWeight.Medium, 11, 16, 0.3f),
)
