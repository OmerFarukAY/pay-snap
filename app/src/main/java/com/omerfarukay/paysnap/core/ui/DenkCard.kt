package com.omerfarukay.paysnap.core.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

/**
 * Clean card container with a 1dp hairline border and soft surface.
 * Exact 1:1 port of lib/core/widgets/denk_card.dart.
 */
@Composable
fun DenkCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    borderRadius: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = DenkThemeTokens.colors.isDark
    val cardColor = backgroundColor ?: colorScheme.surface
    val strokeColor = borderColor ?: colorScheme.outline
    val shape = RoundedCornerShape(borderRadius)
    // Avoid Android's drop shadow bleeding through translucent backgrounds as a gray tint/frame.
    val shadowElevation = if (cardColor.alpha < 1f || isDark) 0.dp else 1.dp

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (isPressed) 0.98f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
            label = "denkCardScale",
        )
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            shape = shape,
            color = cardColor,
            border = BorderStroke(1.dp, strokeColor),
            shadowElevation = shadowElevation,
            modifier = modifier.scale(scale),
        ) {
            Box(modifier = Modifier.padding(padding)) {
                content()
            }
        }
    } else {
        Surface(
            shape = shape,
            color = cardColor,
            border = BorderStroke(1.dp, strokeColor),
            shadowElevation = shadowElevation,
            modifier = modifier,
        ) {
            Box(modifier = Modifier.padding(padding)) {
                content()
            }
        }
    }
}
