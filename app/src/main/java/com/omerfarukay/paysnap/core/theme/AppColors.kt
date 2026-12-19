package com.omerfarukay.paysnap.core.theme

import androidx.compose.ui.graphics.Color

/**
 * Design tokens for Denk's refined, calm, trustworthy color palette.
 * Exact 1:1 port of lib/core/theme/app_colors.dart.
 */
object AppColors {
    // Brand Primary (Pine / Slate Teal)
    val Primary50 = Color(0xFFF0FDFA)
    val Primary100 = Color(0xFFCCFBF1)
    val Primary500 = Color(0xFF14B8A6)
    val Primary600 = Color(0xFF0D9488)
    val Primary700 = Color(0xFF0F766E)
    val Primary800 = Color(0xFF115E59)
    val Primary900 = Color(0xFF134E4A)

    // Financial Status - Positive (You are owed / Credit)
    val Positive = Color(0xFF15803D) // Emerald 700 (5.02:1 on white, 4.57:1 on PositiveLight)
    val PositiveLight = Color(0xFFDCFCE7) // Emerald 100
    val PositiveDark = Color(0xFF052E16) // Emerald 950
    val PositiveBright = Color(0xFF22C55E) // Emerald 500

    // Financial Status - Negative (You owe / Debt)
    val Negative = Color(0xFFB91C1C) // Crimson 700 (6.47:1 on white, 5.30:1 on NegativeLight)
    val NegativeLight = Color(0xFFFEE2E2) // Crimson 100
    val NegativeDark = Color(0xFF450A0A) // Crimson 950
    val NegativeBright = Color(0xFFF87171) // Crimson 400

    // Financial Status - Settled / Neutral
    val Settled = Color(0xFF475569) // Slate 600 (6.92:1 on SettledLight)
    val SettledDarkFg = Color(0xFF94A3B8) // Slate 400 (5.71:1 on SettledDark)
    val SettledLight = Color(0xFFF1F5F9) // Slate 100
    val SettledDark = Color(0xFF1E293B) // Slate 800

    // Neutrals - Light Theme
    val LightBg = Color(0xFFF8FAFC) // Slate 50
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceSubtle = Color(0xFFF1F5F9) // Slate 100
    val LightBorder = Color(0xFFE2E8F0) // Slate 200
    val LightBorderSubtle = Color(0xFFF1F5F9)
    val LightTextPrimary = Color(0xFF0F172A) // Slate 900
    val LightTextSecondary = Color(0xFF475569) // Slate 600
    val LightTextTertiary = Color(0xFF64748B) // Slate 500 (4.76:1 on white, 4.55:1 on LightBg)

    // Neutrals - Dark Theme
    val DarkBg = Color(0xFF09090B) // Zinc 950
    val DarkSurface = Color(0xFF18181B) // Zinc 900
    val DarkSurfaceSubtle = Color(0xFF27272A) // Zinc 800
    val DarkBorder = Color(0xFF27272A) // Zinc 800
    val DarkBorderSubtle = Color(0xFF18181B)
    val DarkTextPrimary = Color(0xFFFAFAFA) // Zinc 50
    val DarkTextSecondary = Color(0xFFA1A1AA) // Zinc 400
    val DarkTextTertiary = Color(0xFF94A3B8) // Slate 400 (6.91:1 on DarkSurface)

    // Expense Category Color Accents
    val CategoryFood = Color(0xFFEA580C)
    val CategoryGroceries = Color(0xFF16A34A)
    val CategoryTransport = Color(0xFF0284C7)
    val CategoryHome = Color(0xFF8B5CF6)
    val CategoryEntertainment = Color(0xFFD946EF)
    val CategoryTravel = Color(0xFF0D9488)
    val CategoryBills = Color(0xFFCA8A04)
    val CategoryShopping = Color(0xFFE11D48)
    val CategoryOther = Color(0xFF64748B)

    // Semantic Accents - Receipt Warning & Cloud AI
    val WarningFgLight = Color(0xFFB45309) // Amber 700
    val WarningBgLight = Color(0xFFFEF3C7) // Amber 100
    val WarningFgDark = Color(0xFFFBBF24) // Amber 400
    val WarningBgDark = Color(0xFF451A03) // Amber 950

    val AiFgLight = Color(0xFF6D28D9) // Violet 700
    val AiBgLight = Color(0xFFEDE9FE) // Violet 100
    val AiFgDark = Color(0xFFC4B5FD) // Violet 300
    val AiBgDark = Color(0xFF2E1065) // Violet 950
}
