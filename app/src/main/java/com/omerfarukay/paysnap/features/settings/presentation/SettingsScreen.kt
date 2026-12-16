package com.omerfarukay.paysnap.features.settings.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omerfarukay.paysnap.BuildConfig
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.LegalUrls
import com.omerfarukay.paysnap.core.errors.AuthAlreadyLinkedException
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.core.errors.AuthConflictException
import com.omerfarukay.paysnap.core.errors.AuthReauthRequiredException
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.AppLoadingOverlay
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkButtonVariant
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkCurrencyPicker
import com.omerfarukay.paysnap.core.ui.DenkLogo
import com.omerfarukay.paysnap.core.ui.DenkSelectSheet
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.auth.domain.OwnedGroupBlock
import com.omerfarukay.paysnap.features.auth.presentation.AuthViewModel
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    authViewModel: AuthViewModel,
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val profile = authState.profile
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var isUpdatingName by remember { mutableStateOf(false) }
    var isLinkingGoogle by remember { mutableStateOf(false) }
    var isSigningOut by remember { mutableStateOf(false) }
    var isUidCopied by remember { mutableStateOf(false) }
    var overlayMessage by remember { mutableStateOf<String?>(null) }

    var showEditNameDialog by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showCurrencySheet by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showReauthRequiredDialog by remember { mutableStateOf(false) }
    var conflictException by remember { mutableStateOf<AuthConflictException?>(null) }
    var ownershipBlocks by remember { mutableStateOf<List<OwnedGroupBlock>?>(null) }
    var activeTransferBlock by remember { mutableStateOf<OwnedGroupBlock?>(null) }
    val resolvedBlockGroupIds = remember { mutableStateListOf<String>() }

    val linkSuccessToast = stringResource(R.string.account_linking_success)
    val switchSuccessToast = stringResource(R.string.account_switch_success)
    val deleteSuccessToast = stringResource(R.string.delete_account_success)
    val transferSuccessToast = stringResource(R.string.transfer_ownership_success)
    val deletingAccountMsg = stringResource(R.string.deleting_account)
    val errorOpeningUrlMsg = stringResource(R.string.error_opening_url)

    LaunchedEffect(isUidCopied) {
        if (isUidCopied) {
            delay(2000L)
            isUidCopied = false
        }
    }

    fun openExternalUrl(url: String) {
        try {
            CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
        } catch (_: Throwable) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: Throwable) {
                ToastManager.showError(errorOpeningUrlMsg)
            }
        }
    }

    fun executeAccountDeletion() {
        scope.launch {
            overlayMessage = deletingAccountMsg
            try {
                authViewModel.deleteAccountFull(context)
                overlayMessage = null
                ToastManager.showSuccess(deleteSuccessToast)
            } catch (_: AuthCancelledException) {
                overlayMessage = null
            } catch (_: AuthReauthRequiredException) {
                overlayMessage = null
                showReauthRequiredDialog = true
            } catch (e: Throwable) {
                overlayMessage = null
                ToastManager.showError(context.localizedErrorMessage(e))
            }
        }
    }

    val isGoogleLinked = "google.com" in authState.linkedProviderIds
    val hasVerifiedAccount = isGoogleLinked || !authState.isAnonymous
    val accountLabel = if (hasVerifiedAccount) {
        authState.currentEmail?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.account_status_secured)
    } else {
        stringResource(R.string.anonymous_account)
    }

    val langDisplayName = when (authState.languageCode) {
        null -> stringResource(R.string.language_system)
        "tr" -> "Türkçe"
        "es" -> "Español"
        "fr" -> "Français"
        "it" -> "Italiano"
        else -> "English"
    }
    val themeDisplayName = when (authState.themeMode) {
        AppThemeMode.LIGHT -> stringResource(R.string.theme_light)
        AppThemeMode.DARK -> stringResource(R.string.theme_dark)
        AppThemeMode.SYSTEM -> stringResource(R.string.theme_system)
    }
    val currencyDisplayName = profile?.preferredCurrency ?: "TRY"

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = AppTypography.H3.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            // 1. PROFILE HEADER
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    colorScheme.primary.copy(alpha = 0.2f),
                                    colorScheme.primary.copy(alpha = 0.05f),
                                )
                            )
                        )
                        .border(1.dp, colorScheme.primary.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = profile?.displayName?.firstOrNull()?.uppercase() ?: "?",
                        style = AppTypography.H1.copy(
                            color = colorScheme.primary,
                            fontSize = 32.sp,
                        ),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = profile?.displayName ?: stringResource(R.string.anonymous_account),
                        style = AppTypography.H2.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    if (isUpdatingName) {
                        AppLoader(size = 22.dp, color = colors.textPrimary.copy(alpha = 0.5f))
                    } else {
                        IconButton(
                            onClick = { if (profile != null) showEditNameDialog = true },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.common_edit),
                                tint = colors.textPrimary.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = accountLabel,
                    style = AppTypography.BodyMedium.copy(
                        color = colors.textPrimary.copy(alpha = 0.5f),
                    ),
                )
                if (profile != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val truncatedUid = if (profile.uid.length > 12) {
                        "${profile.uid.take(6)}...${profile.uid.takeLast(4)}"
                    } else profile.uid

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (isUidCopied) AppColors.Positive.copy(alpha = 0.1f)
                                else colors.textPrimary.copy(alpha = 0.05f)
                            )
                            .border(
                                1.dp,
                                if (isUidCopied) AppColors.Positive.copy(alpha = 0.3f) else Color.Transparent,
                                RoundedCornerShape(20.dp),
                            )
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("uid", profile.uid))
                                isUidCopied = true
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tag,
                            contentDescription = null,
                            tint = if (isUidCopied) AppColors.Positive else colors.textPrimary.copy(alpha = 0.5f),
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = truncatedUid,
                            style = AppTypography.LabelSmall.copy(
                                color = if (isUidCopied) AppColors.Positive else colors.textPrimary.copy(alpha = 0.7f),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isUidCopied) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = if (isUidCopied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = if (isUidCopied) AppColors.Positive else colors.textPrimary.copy(alpha = 0.4f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(40.dp))

            // 2. ACCOUNT SECURITY & RECOVERY
            Text(
                text = stringResource(R.string.account_security_title),
                style = AppTypography.H3.copy(color = colors.textPrimary),
            )
            Spacer(modifier = Modifier.height(12.dp))
            DenkCard(
                padding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isGoogleLinked) Icons.Rounded.VerifiedUser else Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = if (isGoogleLinked) AppColors.Positive else colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(
                                if (isGoogleLinked) R.string.account_status_secured
                                else R.string.account_status_anonymous
                            ),
                            style = AppTypography.BodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = if (isGoogleLinked) AppColors.Positive else colors.textPrimary,
                            ),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            if (isGoogleLinked) R.string.account_secured_subtitle
                            else R.string.account_security_subtitle
                        ),
                        style = AppTypography.BodySmall.copy(
                            color = colors.textPrimary.copy(alpha = 0.6f),
                        ),
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    if (isGoogleLinked) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.primary.copy(alpha = 0.05f))
                                .border(1.dp, colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.linked_with_google),
                                    style = AppTypography.BodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                    ),
                                )
                                authState.currentEmail?.takeIf { it.isNotBlank() }?.let { email ->
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = email,
                                        style = AppTypography.Caption.copy(
                                            color = colors.textPrimary.copy(alpha = 0.5f),
                                        ),
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = AppColors.Positive,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        DenkButton(
                            label = stringResource(R.string.link_with_google),
                            variant = DenkButtonVariant.SECONDARY,
                            customIcon = {
                                Image(
                                    painter = painterResource(id = R.drawable.google_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            isLoading = isLinkingGoogle,
                            fullWidth = true,
                            height = 44.dp,
                            onClick = if (isLinkingGoogle) null else ({
                                scope.launch {
                                    isLinkingGoogle = true
                                    try {
                                        authViewModel.linkGoogle(context)
                                        ToastManager.showSuccess(linkSuccessToast)
                                    } catch (_: AuthCancelledException) {
                                        // Ignored cleanly
                                    } catch (e: AuthAlreadyLinkedException) {
                                        ToastManager.showError(e.message)
                                    } catch (conflict: AuthConflictException) {
                                        conflictException = conflict
                                    } catch (e: Throwable) {
                                        ToastManager.showError(context.localizedErrorMessage(e))
                                    } finally {
                                        isLinkingGoogle = false
                                    }
                                }
                            }),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = colors.textPrimary.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.linked_account_privacy_notice),
                            style = AppTypography.BodySmall.copy(
                                color = colors.textPrimary.copy(alpha = 0.58f),
                            ),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 3. PREFERENCES SECTION
            Text(
                text = stringResource(R.string.settings_preferences),
                style = AppTypography.H3.copy(color = colors.textPrimary),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (colors.isDark) AppColors.DarkSurfaceSubtle else AppColors.LightSurface,
                border = BorderStroke(1.dp, colors.border),
                shadowElevation = if (colors.isDark) 0.dp else 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    SettingsRowTile(
                        icon = Icons.Rounded.Language,
                        title = stringResource(R.string.settings_language),
                        value = langDisplayName,
                        onClick = { showLanguageSheet = true },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        color = colors.border,
                    )
                    SettingsRowTile(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(R.string.theme_title),
                        value = themeDisplayName,
                        onClick = { showThemeSheet = true },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        color = colors.border,
                    )
                    SettingsRowTile(
                        icon = Icons.Rounded.Payments,
                        title = stringResource(R.string.currency),
                        value = currencyDisplayName,
                        onClick = { showCurrencySheet = true },
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 4. PRIVACY & DATA SECTION
            Text(
                text = stringResource(R.string.settings_privacy),
                style = AppTypography.H3.copy(color = colors.textPrimary),
            )
            Spacer(modifier = Modifier.height(12.dp))
            DenkCard(
                padding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = AppColors.Positive,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.settings_privacy_info),
                            modifier = Modifier.weight(1f),
                            style = AppTypography.BodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            ),
                        )
                        TextButton(onClick = { showPrivacyDialog = true }) {
                            Text(stringResource(R.string.read_action))
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.privacy_callout_body),
                        style = AppTypography.BodySmall.copy(
                            color = colors.textPrimary.copy(alpha = 0.6f),
                        ),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = colors.border)
                    Spacer(modifier = Modifier.height(4.dp))

                    LegalLinkRow(
                        icon = Icons.Outlined.Description,
                        title = stringResource(R.string.privacy_policy_title),
                        onClick = { openExternalUrl(LegalUrls.PRIVACY_POLICY) },
                    )
                    LegalLinkRow(
                        icon = Icons.Outlined.Gavel,
                        title = stringResource(R.string.terms_of_service_title),
                        onClick = { openExternalUrl(LegalUrls.TERMS_OF_SERVICE) },
                    )
                    LegalLinkRow(
                        icon = Icons.Outlined.Public,
                        title = stringResource(R.string.web_account_deletion_title),
                        subtitle = stringResource(R.string.web_account_deletion_subtitle),
                        onClick = { openExternalUrl(LegalUrls.ACCOUNT_DELETION) },
                    )
                }
            }

            // 5. SESSION SECTION (if linked)
            if (!authState.isAnonymous) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.session_section_title),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(8.dp))
                DenkCard(
                    padding = PaddingValues(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.sign_out_description),
                            style = AppTypography.BodySmall.copy(
                                color = colors.textPrimary.copy(alpha = 0.65f),
                                fontSize = 13.sp,
                            ),
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        DenkButton(
                            label = stringResource(R.string.sign_out),
                            variant = DenkButtonVariant.SECONDARY,
                            icon = Icons.AutoMirrored.Rounded.Logout,
                            isLoading = isSigningOut,
                            fullWidth = true,
                            height = 48.dp,
                            onClick = if (isSigningOut) null else ({ showSignOutDialog = true }),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 6. DESTRUCTIVE DELETE ACCOUNT CARD
            DenkCard(
                padding = PaddingValues(16.dp),
                borderColor = AppColors.Negative.copy(alpha = if (colors.isDark) 0.35f else 0.25f),
                backgroundColor = AppColors.Negative.copy(alpha = if (colors.isDark) 0.08f else 0.04f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.delete_account_title),
                        style = AppTypography.BodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.negativeFg,
                        ),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            if (com.omerfarukay.paysnap.BuildConfig.DENK_PERSONAL_PILOT) R.string.receipt_pilot_destructive_disabled
                            else R.string.delete_account_subtitle,
                        ),
                        style = AppTypography.BodySmall.copy(
                            color = colors.textPrimary.copy(alpha = 0.6f),
                        ),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    DenkButton(
                        label = stringResource(R.string.delete_account_title),
                        variant = DenkButtonVariant.DESTRUCTIVE,
                        fullWidth = true,
                        height = 42.dp,
                        onClick = if (com.omerfarukay.paysnap.BuildConfig.DENK_PERSONAL_PILOT) null
                        else ({ showDeleteConfirmDialog = true }),
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // 7. ABOUT & VERSION
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DenkLogo(size = 36.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = AppTypography.Caption.copy(color = colors.textPrimary.copy(alpha = 0.5f)),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${stringResource(R.string.settings_version)} ${BuildConfig.VERSION_NAME}",
                    style = AppTypography.Caption.copy(color = colors.textPrimary.copy(alpha = 0.4f)),
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // DIALOGS & SHEETS

    if (showEditNameDialog && profile != null) {
        var draftName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
        val trimmedDraft = draftName.trim()
        val isDraftValid = trimmedDraft.length in 2..50
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text(stringResource(R.string.choose_display_name), style = AppTypography.H3) },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    isError = !isDraftValid,
                    supportingText = if (!isDraftValid) {
                        {
                            Text(
                                text = stringResource(R.string.display_name_validation),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    } else null,
                    placeholder = { Text(stringResource(R.string.display_name_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = isDraftValid,
                    onClick = {
                        if (isDraftValid) {
                            showEditNameDialog = false
                            scope.launch {
                                isUpdatingName = true
                                try {
                                    authViewModel.updateDisplayName(trimmedDraft)
                                } catch (e: Throwable) {
                                    ToastManager.showError(context.localizedErrorMessage(e))
                                } finally {
                                    isUpdatingName = false
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showLanguageSheet) {
        val options = listOf(
            null to stringResource(R.string.language_system),
            "en" to "English",
            "tr" to "Türkçe",
            "es" to "Español",
            "fr" to "Français",
            "it" to "Italiano",
        )
        SettingsSelectionSheet(
            title = stringResource(R.string.settings_language),
            options = options,
            selectedKey = authState.languageCode,
            onSelect = { code ->
                showLanguageSheet = false
                scope.launch { authViewModel.updateLanguageCode(code) }
            },
            onDismiss = { showLanguageSheet = false },
        )
    }

    if (showThemeSheet) {
        val options = listOf(
            AppThemeMode.SYSTEM to stringResource(R.string.theme_system),
            AppThemeMode.LIGHT to stringResource(R.string.theme_light),
            AppThemeMode.DARK to stringResource(R.string.theme_dark),
        )
        SettingsSelectionSheet(
            title = stringResource(R.string.theme_title),
            options = options,
            selectedKey = authState.themeMode,
            onSelect = { mode ->
                showThemeSheet = false
                authViewModel.setThemeMode(mode)
            },
            onDismiss = { showThemeSheet = false },
        )
    }

    if (showCurrencySheet && profile != null) {
        DenkSelectSheet(
            title = stringResource(R.string.change_currency),
            items = remember { DenkCurrencyPicker.buildStringItems() },
            selectedValue = profile.preferredCurrency,
            onSelect = { newCurr ->
                scope.launch {
                    try {
                        authViewModel.updatePreferredCurrency(newCurr)
                    } catch (e: Throwable) {
                        ToastManager.showError(context.localizedErrorMessage(e))
                    }
                }
            },
            onDismiss = { showCurrencySheet = false },
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = AppColors.Positive)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(stringResource(R.string.settings_privacy_info), style = AppTypography.H3)
                }
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.privacy_callout_title),
                        style = AppTypography.BodyMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val bullets = listOf(
                        stringResource(R.string.privacy_bullet1),
                        stringResource(R.string.privacy_bullet2),
                        stringResource(R.string.privacy_bullet3),
                        stringResource(R.string.privacy_bullet4),
                        stringResource(R.string.privacy_bullet5),
                    ).joinToString("\n") { "• $it" }
                    Text(text = bullets, style = AppTypography.BodySmall)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .clickable {
                                showPrivacyDialog = false
                                openExternalUrl(LegalUrls.PRIVACY_POLICY)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.privacy_policy_title),
                            style = AppTypography.BodySmall.copy(
                                color = AppColors.Primary500,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = AppColors.Primary500,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showPrivacyDialog = false }) {
                    Text(stringResource(R.string.common_done))
                }
            },
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(stringResource(R.string.sign_out_confirm_title)) },
            text = { Text(stringResource(R.string.sign_out_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        scope.launch {
                            isSigningOut = true
                            try {
                                authViewModel.signOut()
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            } finally {
                                isSigningOut = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.sign_out))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    conflictException?.let { conflict ->
        AlertDialog(
            onDismissRequest = { conflictException = null },
            title = { Text(stringResource(R.string.account_already_in_use_title), style = AppTypography.H3) },
            text = { Text(stringResource(R.string.account_already_in_use_body), style = AppTypography.BodyMedium) },
            confirmButton = {
                Button(
                    onClick = {
                        conflictException = null
                        val cred = conflict.credential
                        if (cred != null) {
                            scope.launch {
                                overlayMessage = context.getString(R.string.common_loading)
                                try {
                                    authViewModel.switchToExistingAccount(cred)
                                    overlayMessage = null
                                    ToastManager.showSuccess(switchSuccessToast)
                                } catch (e: Throwable) {
                                    overlayMessage = null
                                    ToastManager.showError(context.localizedErrorMessage(e))
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.switch_account_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { conflictException = null }) {
                    Text(stringResource(R.string.keep_current_account_button))
                }
            },
        )
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            shape = RoundedCornerShape(20.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(AppColors.NegativeLight.copy(alpha = if (colors.isDark) 0.15f else 0.6f))
                            .padding(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = AppColors.Negative,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(stringResource(R.string.delete_account_confirm_title), style = AppTypography.H3)
                }
            },
            text = {
                Text(
                    text = stringResource(R.string.delete_account_confirm_body),
                    style = AppTypography.BodyMedium.copy(color = colors.textSecondary),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        AppHaptics.heavy(view)
                        scope.launch {
                            try {
                                val blocks = authViewModel.analyzeOwnershipBlocks()
                                if (blocks.isNotEmpty()) {
                                    resolvedBlockGroupIds.clear()
                                    ownershipBlocks = blocks
                                } else {
                                    executeAccountDeletion()
                                }
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Negative,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    ownershipBlocks?.let { blocks ->
        val allResolved = blocks.all { it.group.id in resolvedBlockGroupIds }
        AlertDialog(
            onDismissRequest = { ownershipBlocks = null },
            title = { Text(stringResource(R.string.delete_account_ownership_required), style = AppTypography.H3) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.delete_account_ownership_required_body),
                        style = AppTypography.BodySmall,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    blocks.forEach { block ->
                        val resolved = block.group.id in resolvedBlockGroupIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (resolved) Icons.Rounded.CheckCircle else Icons.Rounded.Group,
                                contentDescription = null,
                                tint = if (resolved) AppColors.Positive else colors.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = block.group.name,
                                modifier = Modifier.weight(1f),
                                style = AppTypography.BodySmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            if (!resolved) {
                                TextButton(onClick = { activeTransferBlock = block }) {
                                    Text(stringResource(R.string.transfer_ownership_button))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = allResolved,
                    onClick = {
                        ownershipBlocks = null
                        executeAccountDeletion()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Negative,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { ownershipBlocks = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    activeTransferBlock?.let { block ->
        var selectedMember by remember(block) { mutableStateOf<GroupMember?>(null) }
        AlertDialog(
            onDismissRequest = { activeTransferBlock = null },
            title = { Text(stringResource(R.string.transfer_ownership_title), style = AppTypography.H3) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = "${block.group.name}:",
                        style = AppTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.transfer_ownership_body), style = AppTypography.BodySmall)
                    Spacer(modifier = Modifier.height(12.dp))
                    block.eligibleNewOwners.forEach { member ->
                        val selected = selectedMember?.uid == member.uid
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedMember = member }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) colorScheme.primary else colors.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = member.displayName,
                                style = AppTypography.BodySmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedMember != null,
                    onClick = {
                        val target = selectedMember ?: return@Button
                        val currentUid = profile?.uid ?: return@Button
                        activeTransferBlock = null
                        scope.launch {
                            try {
                                authViewModel.transferGroupOwnership(
                                    groupId = block.group.id,
                                    currentOwnerUid = currentUid,
                                    newOwnerUid = target.uid,
                                    newOwnerDisplayName = target.displayName,
                                )
                                if (block.group.id !in resolvedBlockGroupIds) {
                                    resolvedBlockGroupIds.add(block.group.id)
                                }
                                ToastManager.showSuccess(transferSuccessToast)
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.transfer_ownership_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { activeTransferBlock = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showReauthRequiredDialog) {
        AlertDialog(
            onDismissRequest = { showReauthRequiredDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = AppColors.Primary600)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(stringResource(R.string.common_error), style = AppTypography.H3)
                }
            },
            text = { Text(stringResource(R.string.delete_account_reauth_required), style = AppTypography.BodyMedium) },
            confirmButton = {
                Button(onClick = { showReauthRequiredDialog = false }) {
                    Text(stringResource(R.string.common_done))
                }
            },
        )
    }

    AppLoadingOverlay(visible = overlayMessage != null, message = overlayMessage)
}

@Composable
private fun SettingsRowTile(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colorScheme.primary.copy(alpha = if (colors.isDark) 0.15f else 0.1f))
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = AppTypography.BodyMedium.copy(
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary,
            ),
        )
        Text(
            text = value,
            style = AppTypography.BodySmall.copy(
                color = colors.textPrimary.copy(alpha = 0.5f),
            ),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.textPrimary.copy(alpha = 0.3f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun LegalLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppColors.Primary500,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = AppTypography.BodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary,
                ),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = AppTypography.Caption.copy(
                        color = colors.textPrimary.copy(alpha = 0.6f),
                    ),
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = AppColors.Settled,
            modifier = Modifier.size(18.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SettingsSelectionSheet(
    title: String,
    options: List<Pair<T, String>>,
    selectedKey: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Text(
                text = title,
                style = AppTypography.H2.copy(fontSize = 24.sp, color = colors.textPrimary),
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(modifier = Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.textPrimary.copy(alpha = 0.02f),
                border = BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.05f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    options.forEach { (key, label) ->
                        val selected = key == selectedKey
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(key) }
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
