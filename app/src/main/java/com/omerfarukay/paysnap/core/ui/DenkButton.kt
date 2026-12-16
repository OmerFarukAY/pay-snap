package com.omerfarukay.paysnap.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

enum class DenkButtonVariant {
    PRIMARY,
    SECONDARY,
    DESTRUCTIVE,
    TEXT,
}

@Composable
fun DenkButton(
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    variant: DenkButtonVariant = DenkButtonVariant.PRIMARY,
    isLoading: Boolean = false,
    icon: ImageVector? = null,
    customIcon: (@Composable () -> Unit)? = null,
    fullWidth: Boolean = false,
    height: Dp = 48.dp,
    labelMaxLines: Int = 1,
) {
    val isDark = DenkThemeTokens.colors.isDark
    val isDisabled = isLoading || onClick == null

    val (bgColor, fgColor, borderStroke) = when (variant) {
        DenkButtonVariant.PRIMARY -> Triple(
            if (isDark) AppColors.Primary500 else AppColors.Primary700,
            if (isDark) Color(0xFF042F2E) else Color.White,
            null,
        )
        DenkButtonVariant.SECONDARY -> Triple(
            if (isDark) AppColors.DarkSurfaceSubtle else AppColors.LightSurfaceSubtle,
            if (isDark) AppColors.DarkTextPrimary else AppColors.LightTextPrimary,
            BorderStroke(1.dp, if (isDark) AppColors.DarkBorder else AppColors.LightBorder),
        )
        DenkButtonVariant.DESTRUCTIVE -> Triple(
            if (isDark) AppColors.NegativeDark else AppColors.NegativeLight,
            if (isDark) AppColors.NegativeBright else AppColors.Negative,
            BorderStroke(1.dp, AppColors.Negative.copy(alpha = if (isDark) 0.3f else 0.2f)),
        )
        DenkButtonVariant.TEXT -> Triple(
            Color.Transparent,
            if (isDark) AppColors.Primary500 else AppColors.Primary700,
            null,
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !isDisabled) 0.97f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "denkButtonScale",
    )

    val effectiveBg = if (isDisabled) bgColor.copy(alpha = bgColor.alpha * 0.5f) else bgColor

    Surface(
        onClick = { if (!isDisabled) onClick?.invoke() },
        enabled = !isDisabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        color = effectiveBg,
        contentColor = fgColor,
        border = borderStroke,
        modifier = modifier
            .scale(scale)
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = height)
            .then(if (labelMaxLines > 1) Modifier.heightIn(min = height) else Modifier.height(height))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
            },
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = if (labelMaxLines > 1) 8.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isLoading,
                label = "denkButtonContent",
            ) { loading ->
                if (loading) {
                    AppLoader(size = 28.dp, color = fgColor)
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (customIcon != null) {
                            customIcon()
                            Spacer(modifier = Modifier.width(8.dp))
                        } else if (icon != null) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = fgColor,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = label,
                            color = fgColor,
                            maxLines = labelMaxLines,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.2).sp,
                            ),
                        )
                    }
                }
            }
        }
    }
}
