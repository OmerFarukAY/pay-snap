package com.omerfarukay.paysnap.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.core.utils.ToastType
import kotlinx.coroutines.delay

/**
 * Top-center flat toast overlay mirroring Flutter's toastification ToastHelper.
 */
@Composable
fun DenkToastOverlay(
    modifier: Modifier = Modifier,
    isOfflineBannerVisible: Boolean = false,
) {
    val toast by ToastManager.currentToast.collectAsStateWithLifecycle()
    val colors = DenkThemeTokens.colors

    // Retain display-only copy (without action lambda) so exit animation plays smoothly without leaking callbacks
    var displayedToast by remember { mutableStateOf(toast) }
    if (toast != null) {
        displayedToast = toast
    } else if (displayedToast?.onAction != null) {
        displayedToast = displayedToast?.copy(onAction = null)
    }

    LaunchedEffect(toast?.id) {
        val current = toast ?: return@LaunchedEffect
        delay(current.durationMillis)
        ToastManager.dismiss(current.id)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = if (isOfflineBannerVisible) 48.dp else 12.dp,
                bottom = 12.dp,
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = toast != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
        ) {
            val item = displayedToast ?: return@AnimatedVisibility
            val (accent, icon) = when (item.type) {
                ToastType.SUCCESS -> colors.positiveFg to Icons.Rounded.CheckCircle
                ToastType.ERROR -> colors.negativeFg to Icons.Rounded.Error
                ToastType.INFO -> AppColors.Primary500 to Icons.Rounded.Info
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        item.onAction?.invoke()
                        ToastManager.dismiss(item.id)
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.message,
                            style = AppTypography.BodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                                color = colors.textPrimary,
                            ),
                        )
                        if (item.actionLabel != null) {
                            Text(
                                text = item.actionLabel,
                                style = AppTypography.BodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            )
                        }
                    }
                    IconButton(
                        onClick = { ToastManager.dismiss(item.id) },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close_button_tooltip),
                            tint = colors.textTertiary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
