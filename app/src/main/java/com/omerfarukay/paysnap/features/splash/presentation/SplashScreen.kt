package com.omerfarukay.paysnap.features.splash.presentation

import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import com.airbnb.lottie.compose.rememberLottieDynamicProperties
import com.airbnb.lottie.compose.rememberLottieDynamicProperty
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import kotlinx.coroutines.delay

const val SPLASH_MIN_DURATION_MS = 1200L

/**
 * Plays the Lottie intro animation for at least [SPLASH_MIN_DURATION_MS] and waits for
 * [isAuthReady] so slow networks never flash a second loading screen.
 */
@Composable
fun SplashScreen(
    isAuthReady: Boolean,
    onFinished: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.splash_intro_animation)
    )
    val darkDynamicProperties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR_FILTER,
            value = PorterDuffColorFilter(Color.White.toArgb(), PorterDuff.Mode.SRC_ATOP),
            keyPath = arrayOf("**"),
        )
    )

    var minTimeElapsed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SPLASH_MIN_DURATION_MS)
        minTimeElapsed = true
    }
    LaunchedEffect(minTimeElapsed, isAuthReady) {
        if (minTimeElapsed && isAuthReady) {
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
        contentAlignment = Alignment.Center,
    ) {
        LottieAnimation(
            composition = composition,
            iterations = 1,
            dynamicProperties = if (colors.isDark) darkDynamicProperties else null,
            modifier = Modifier.fillMaxWidth(0.45f),
        )
    }
}
