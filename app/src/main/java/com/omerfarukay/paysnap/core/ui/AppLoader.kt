package com.omerfarukay.paysnap.core.ui

import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.airbnb.lottie.compose.rememberLottieDynamicProperties
import com.airbnb.lottie.compose.rememberLottieDynamicProperty
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

/**
 * Reusable Lottie-based loader matching Flutter's AppLoader.
 */
@Composable
fun AppLoader(
    modifier: Modifier = Modifier,
    size: Dp = 80.dp,
    color: Color? = null,
    message: String? = null,
) {
    val isDark = DenkThemeTokens.colors.isDark
    val colorScheme = MaterialTheme.colorScheme
    val effectiveColor = color ?: if (isDark) colorScheme.onSurface else colorScheme.primary
    val loadingDesc = message ?: stringResource(R.string.common_loading)

    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.loading_animation)
    )
    val dynamicProperties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR_FILTER,
            value = PorterDuffColorFilter(effectiveColor.toArgb(), PorterDuff.Mode.SRC_ATOP),
            keyPath = arrayOf("**"),
        )
    )

    Column(
        modifier = modifier.semantics { contentDescription = loadingDesc },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LottieAnimation(
            composition = composition,
            iterations = LottieConstants.IterateForever,
            dynamicProperties = dynamicProperties,
            modifier = Modifier.size(size),
        )
        if (message != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                textAlign = TextAlign.Center,
                style = AppTypography.BodySmall.copy(
                    color = colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

/**
 * Blocking loading overlay mirroring Flutter's AppLoadingOverlay.
 */
@Composable
fun AppLoadingOverlay(
    visible: Boolean,
    message: String? = null,
) {
    if (!visible) return
    val isDark = DenkThemeTokens.colors.isDark
    val scrimColor = Color.Black.copy(alpha = if (isDark) 0.5f else 0.35f)

    Dialog(
        onDismissRequest = { /* Non-dismissible */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor),
            contentAlignment = Alignment.Center,
        ) {
            AppLoader(message = message)
        }
    }
}
