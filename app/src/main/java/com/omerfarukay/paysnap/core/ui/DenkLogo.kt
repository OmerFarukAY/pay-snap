package com.omerfarukay.paysnap.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

/**
 * Clean geometric vector logo for Denk.
 * Exact 1:1 port of lib/core/widgets/denk_logo.dart.
 */
@Composable
fun DenkLogo(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    showBackground: Boolean = true,
) {
    val isDark = DenkThemeTokens.colors.isDark
    val colorFilter = if (isDark) ColorFilter.tint(Color.White) else null

    if (!showBackground) {
        Image(
            painter = painterResource(id = R.drawable.ic_denk_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = colorFilter,
            modifier = modifier.size(size),
        )
        return
    }

    val shape = RoundedCornerShape(size * 0.28f)
    val bgColor = if (isDark) AppColors.DarkSurfaceSubtle else AppColors.Primary50
    val borderColor = if (isDark) AppColors.DarkBorder else AppColors.Primary100

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bgColor)
            .border(width = 1.5.dp, color = borderColor, shape = shape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_denk_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = colorFilter,
            modifier = Modifier.size(size * 0.6f),
        )
    }
}
