package com.omerfarukay.paysnap.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

@Composable
fun DenkBalancePill(
    balanceMinor: Long,
    currency: Currency,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 13.sp,
) {
    val colors = DenkThemeTokens.colors
    val (fg, bg) = when {
        balanceMinor > 0L -> colors.positiveFg to colors.positiveBg
        balanceMinor < 0L -> colors.negativeFg to colors.negativeBg
        else -> colors.settledFg to colors.settledBg
    }

    val formatted = currency.formatMinor(balanceMinor)
    val displayText = if (balanceMinor > 0L) "+$formatted" else formatted
    val semanticLabel = when {
        balanceMinor > 0L -> stringResource(R.string.positive_balance_semantics, displayText)
        balanceMinor < 0L -> stringResource(R.string.negative_balance_semantics, displayText)
        else -> stringResource(R.string.settled_balance_semantics, displayText)
    }

    Box(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = semanticLabel }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = displayText,
            style = AppTypography.monetary(
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                color = fg,
            ),
        )
    }
}
