package com.omerfarukay.paysnap.features.auth.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkLogo
import com.omerfarukay.paysnap.core.ui.DenkTextField
import com.omerfarukay.paysnap.core.utils.LocaleManager
import com.omerfarukay.paysnap.core.utils.ToastManager
import kotlinx.coroutines.launch

/**
 * Pixel-perfect 1:1 port of lib/features/auth/presentation/onboarding_display_name_screen.dart.
 */
@Composable
fun OnboardingDisplayNameScreen(
    isGoogleSigningIn: Boolean,
    onSetDisplayName: suspend (name: String, preferredCurrency: String, languageCode: String) -> Unit,
    onGoogleSignIn: suspend (android.content.Context) -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var nameText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val isBusy = isSubmitting || isGoogleSigningIn
    val validationMsg = stringResource(R.string.display_name_validation)

    fun submitDisplayName() {
        val trimmed = nameText.trim()
        if (trimmed.length < 2 || trimmed.length > 50) {
            errorText = validationMsg
            return
        }
        focusManager.clearFocus()
        errorText = null
        scope.launch {
            isSubmitting = true
            try {
                val locale = LocaleManager.systemLocale()
                val langCode = LocaleManager.currentEffectiveLanguageCode()
                val defaultCurrency = Currency.getDefaultCurrencyForLocale(
                    langCode,
                    locale.country,
                ).code
                onSetDisplayName(trimmed, defaultCurrency, langCode)
            } catch (e: Throwable) {
                ToastManager.showError(context.localizedErrorMessage(e))
            } finally {
                isSubmitting = false
            }
        }
    }

    val bgGradient = if (colors.isDark) {
        Brush.linearGradient(
            listOf(
                AppColors.DarkBg,
                AppColors.DarkSurfaceSubtle.copy(alpha = 0.5f),
                AppColors.DarkBg,
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                AppColors.LightBg,
                Color(0xFFF1F5F9),
                AppColors.LightBg,
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgGradient)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                enabled = !isGoogleSigningIn,
            ) { focusManager.clearFocus() }
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Header
            DenkLogo(size = 46.dp)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.welcome_title),
                textAlign = TextAlign.Center,
                style = AppTypography.H2.copy(color = colors.textPrimary),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.welcome_subtitle),
                textAlign = TextAlign.Center,
                style = AppTypography.BodySmall.copy(color = colors.textSecondary),
            )
            Spacer(modifier = Modifier.height(16.dp))

            // 3 Micro Value Props Card
            val cardSurface = if (colors.isDark) AppColors.DarkSurfaceSubtle else AppColors.LightSurface
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardSurface,
                border = BorderStroke(1.dp, colors.border),
                shadowElevation = if (colors.isDark) 0.dp else 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    OnboardingFeatureRow(
                        icon = Icons.Rounded.Bolt,
                        iconColor = AppColors.Primary500,
                        title = stringResource(R.string.welcome_feature1_title),
                        subtitle = stringResource(R.string.welcome_feature1_subtitle),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 7.dp),
                        thickness = 1.dp,
                        color = colors.border.copy(alpha = if (colors.isDark) 0.5f else 0.7f),
                    )
                    OnboardingFeatureRow(
                        icon = Icons.Rounded.Balance,
                        iconColor = AppColors.CategoryHome,
                        title = stringResource(R.string.welcome_feature2_title),
                        subtitle = stringResource(R.string.welcome_feature2_subtitle),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 7.dp),
                        thickness = 1.dp,
                        color = colors.border.copy(alpha = if (colors.isDark) 0.5f else 0.7f),
                    )
                    OnboardingFeatureRow(
                        icon = Icons.Rounded.GroupAdd,
                        iconColor = AppColors.Positive,
                        title = stringResource(R.string.welcome_feature3_title),
                        subtitle = stringResource(R.string.welcome_feature3_subtitle),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // CTA & Name Input Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardSurface,
                border = BorderStroke(1.dp, colors.border),
                shadowElevation = if (colors.isDark) 0.dp else 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = stringResource(R.string.choose_display_name),
                        style = AppTypography.BodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = if (colors.isDark) Color.White else AppColors.LightTextPrimary,
                        ),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    DenkTextField(
                        value = nameText,
                        onValueChange = {
                            nameText = it
                            if (errorText != null) errorText = null
                        },
                        hintText = stringResource(R.string.display_name_hint),
                        errorText = errorText,
                        imeAction = ImeAction.Done,
                        onImeAction = { submitDisplayName() },
                        enabled = !isBusy,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    DenkButton(
                        label = stringResource(R.string.get_started),
                        isLoading = isSubmitting,
                        onClick = if (isBusy) null else ({ submitDisplayName() }),
                        fullWidth = true,
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    // Divider "or"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = colorScheme.outlineVariant,
                        )
                        Text(
                            text = stringResource(R.string.oauth_or),
                            modifier = Modifier.padding(horizontal = 12.dp),
                            style = AppTypography.LabelMedium.copy(color = colorScheme.onSurfaceVariant),
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = colorScheme.outlineVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    // Google Sign-In OutlinedButton (52dp height, 15dp radius)
                    OutlinedButton(
                        onClick = {
                            if (isBusy) return@OutlinedButton
                            focusManager.clearFocus()
                            scope.launch {
                                try {
                                    onGoogleSignIn(context)
                                } catch (_: AuthCancelledException) {
                                    // User dismissed sign-in cleanly
                                } catch (e: Throwable) {
                                    ToastManager.showError(context.localizedErrorMessage(e))
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(15.dp),
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colorScheme.surface,
                            contentColor = colorScheme.onSurface,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    ) {
                        if (isGoogleSigningIn) {
                            AppLoader(size = 24.dp, color = colorScheme.primary)
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.google_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.google_sign_in),
                                    style = AppTypography.Button.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Footer Trust Badge
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(AppColors.Positive.copy(alpha = if (colors.isDark) 0.1f else 0.05f))
                    .border(
                        width = 1.dp,
                        color = AppColors.Positive.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(100.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = AppColors.Positive,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.privacy_first_info),
                    textAlign = TextAlign.Center,
                    style = AppTypography.LabelSmall.copy(
                        color = if (colors.isDark) Color.White else AppColors.LightTextSecondary,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }
    }
}

@Composable
private fun OnboardingFeatureRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    subtitle: String,
) {
    val colors = DenkThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconColor.copy(alpha = if (colors.isDark) 0.16f else 0.1f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = AppTypography.BodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = if (colors.isDark) Color.White else AppColors.LightTextPrimary,
                ),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = AppTypography.Caption.copy(color = colors.textSecondary),
            )
        }
    }
}
