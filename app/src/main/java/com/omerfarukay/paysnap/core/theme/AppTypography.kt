package com.omerfarukay.paysnap.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Typography tokens for Denk with tabular lining figures for financial amounts.
 * Exact 1:1 port of lib/core/theme/app_typography.dart.
 */
object AppTypography {
    val fontFamily: FontFamily = FontFamily.SansSerif

    fun monetary(
        fontSize: TextUnit,
        fontWeight: FontWeight = FontWeight.SemiBold,
        color: Color = Color.Unspecified,
    ): TextStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = fontSize,
        fontWeight = fontWeight,
        color = color,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum, lnum",
    )

    val Display = TextStyle(
        fontFamily = fontFamily,
        fontSize = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-1.0).sp,
        lineHeight = (32 * 1.2f).sp,
    )

    val H1 = TextStyle(
        fontFamily = fontFamily,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
        lineHeight = (24 * 1.25f).sp,
    )

    val H2 = TextStyle(
        fontFamily = fontFamily,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
        lineHeight = (20 * 1.3f).sp,
    )

    val H3 = TextStyle(
        fontFamily = fontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        lineHeight = (16 * 1.4f).sp,
    )

    val BodyLarge = TextStyle(
        fontFamily = fontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.1).sp,
        lineHeight = (16 * 1.5f).sp,
    )

    val BodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.05).sp,
        lineHeight = (14 * 1.45f).sp,
    )

    val BodySmall = TextStyle(
        fontFamily = fontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
        lineHeight = (12 * 1.4f).sp,
    )

    val LabelMedium = TextStyle(
        fontFamily = fontFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp,
        lineHeight = (13 * 1.3f).sp,
    )

    val LabelSmall = TextStyle(
        fontFamily = fontFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.3.sp,
        lineHeight = (11 * 1.2f).sp,
    )

    val Caption = TextStyle(
        fontFamily = fontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.1.sp,
        lineHeight = (12 * 1.3f).sp,
    )

    val Button = TextStyle(
        fontFamily = fontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
        lineHeight = (14 * 1.25f).sp,
    )

    val AppBarTitle = TextStyle(
        fontFamily = fontFamily,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
    )
}
