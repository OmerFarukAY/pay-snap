package com.omerfarukay.paysnap.features.groups.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkButtonVariant
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkTextField
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.InviteCodeGenerator
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.QrInvitePayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinGroupSheet(
    currentUser: UserProfile,
    onResolveInvite: suspend (code: String, uid: String) -> JoinInvitePreview,
    onSubmitJoinRequest: suspend (inviteCode: String, user: UserProfile) -> JoinRequestModel,
    onDismiss: () -> Unit,
    initialInviteCode: String? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var codeText by remember { mutableStateOf("") }
    var previewGroup by remember { mutableStateOf<GroupModel?>(null) }
    var existingRequest by remember { mutableStateOf<JoinRequestModel?>(null) }
    var isAlreadyMember by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var isRequesting by remember { mutableStateOf(false) }
    var isPreparingScanner by remember { mutableStateOf(false) }
    var requestSubmitted by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    val alreadyMemberMsg = stringResource(R.string.already_member_error)
    val invalidInviteMsg = stringResource(R.string.invalid_or_inactive_invite)
    val limitReachedMsg = stringResource(R.string.join_request_limit_reached)
    val invalidQrMsg = stringResource(R.string.qr_scan_invalid_code)
    val scannerUnavailableMsg = stringResource(R.string.qr_scan_unavailable)

    fun onCodeChanged(value: String, immediate: Boolean = false) {
        codeText = value
        errorText = null
        searchJob?.cancel()
        val clean = InviteCodeGenerator.sanitize(value)
        if (InviteCodeGenerator.isValidFormat(clean)) {
            searchJob = scope.launch {
                if (!immediate) {
                    delay(300L)
                }
                isSearching = true
                try {
                    val result = onResolveInvite(clean, currentUser.uid)
                    previewGroup = result.group
                    existingRequest = result.existingRequest
                    isAlreadyMember = result.isAlreadyMember
                    errorText = if (result.isAlreadyMember) alreadyMemberMsg else null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    previewGroup = null
                    existingRequest = null
                    isAlreadyMember = false
                    errorText = when (e) {
                        is AppException -> when (e.code) {
                            "invite-not-found", "invite-inactive", "invalid-code-format" -> invalidInviteMsg
                            else -> context.localizedErrorMessage(e)
                        }
                        else -> context.localizedErrorMessage(e)
                    }
                } finally {
                    isSearching = false
                }
            }
        } else {
            previewGroup = null
            existingRequest = null
            isAlreadyMember = false
            isSearching = false
        }
    }

    LaunchedEffect(initialInviteCode) {
        if (!initialInviteCode.isNullOrBlank() && codeText.isBlank()) {
            onCodeChanged(initialInviteCode, immediate = true)
        }
    }

    fun submitRequest() {
        val group = previewGroup ?: return
        if (isAlreadyMember) {
            errorText = alreadyMemberMsg
            return
        }
        if (existingRequest?.isLimitReached == true) {
            errorText = limitReachedMsg
            return
        }
        scope.launch {
            isRequesting = true
            try {
                val submitted = onSubmitJoinRequest(group.inviteCode, currentUser)
                existingRequest = submitted
                requestSubmitted = true
                errorText = null
            } catch (e: Throwable) {
                errorText = context.localizedErrorMessage(e)
            } finally {
                isRequesting = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.join_group),
                    style = AppTypography.H2.copy(color = colors.textPrimary),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                        tint = colors.textPrimary.copy(alpha = 0.6f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (requestSubmitted) {
                DenkCard(
                    backgroundColor = if (colors.isDark) AppColors.Positive.copy(alpha = 0.12f) else AppColors.PositiveLight,
                    borderColor = AppColors.Positive.copy(alpha = if (colors.isDark) 0.35f else 0.3f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(
                                    if (colors.isDark) AppColors.Positive.copy(alpha = 0.2f) else AppColors.Positive
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = if (colors.isDark) AppColors.Positive else Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.join_request_sent_title),
                            style = AppTypography.H3.copy(color = colors.textPrimary),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                R.string.join_request_sent_subtitle,
                                previewGroup?.name ?: "",
                            ),
                            textAlign = TextAlign.Center,
                            style = AppTypography.BodySmall.copy(
                                color = colors.textPrimary.copy(alpha = 0.75f),
                            ),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                DenkButton(
                    label = stringResource(R.string.common_done),
                    onClick = onDismiss,
                    fullWidth = true,
                )
            } else {
                DenkTextField(
                    value = codeText,
                    onValueChange = { onCodeChanged(it) },
                    label = stringResource(R.string.invite_code_label),
                    hintText = stringResource(R.string.invite_code_hint),
                    errorText = errorText,
                    imeAction = ImeAction.Done,
                )

                Spacer(modifier = Modifier.height(12.dp))
                DenkButton(
                    label = stringResource(R.string.qr_scan_button),
                    icon = Icons.Rounded.QrCodeScanner,
                    variant = DenkButtonVariant.SECONDARY,
                    isLoading = isPreparingScanner,
                    fullWidth = true,
                    height = 44.dp,
                    onClick = {
                        if (isPreparingScanner) return@DenkButton
                        scope.launch {
                            isPreparingScanner = true
                            val options = GmsBarcodeScannerOptions.Builder()
                                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                                .enableAutoZoom()
                                .build()
                            val scanner = GmsBarcodeScanning.getClient(context, options)
                            val moduleInstallClient = ModuleInstall.getClient(context)
                            try {
                                val available = try {
                                    moduleInstallClient.areModulesAvailable(scanner)
                                        .await()
                                        .areModulesAvailable()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    true
                                }
                                if (!available) {
                                    val installed = withTimeoutOrNull(30_000L) {
                                        awaitBarcodeScannerModuleInstall(moduleInstallClient, scanner)
                                    } ?: false
                                    if (!installed) {
                                        ToastManager.showError(scannerUnavailableMsg)
                                        return@launch
                                    }
                                }
                                val barcode = scanner.startScan().await()
                                val extracted = QrInvitePayload.extractInviteCode(barcode.rawValue)
                                if (extracted != null) {
                                    onCodeChanged(extracted, immediate = true)
                                } else {
                                    errorText = invalidQrMsg
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                ToastManager.showError(scannerUnavailableMsg)
                            } finally {
                                isPreparingScanner = false
                            }
                        }
                    },
                )

                if (isSearching) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AppLoader(size = 40.dp)
                    }
                }

                val group = previewGroup
                if (group != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    DenkCard(
                        backgroundColor = colorScheme.surfaceContainerHighest.copy(
                            alpha = if (colors.isDark) 0.35f else 0.5f,
                        ),
                        borderColor = colorScheme.outlineVariant.copy(
                            alpha = if (colors.isDark) 0.3f else 0.5f,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colorScheme.primary.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Groups,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.name,
                                    style = AppTypography.H3.copy(color = colors.textPrimary),
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                val membersCountText = pluralStringResource(
                                    R.plurals.members_count,
                                    group.memberCount,
                                    group.memberCount,
                                )
                                Text(
                                    text = "$membersCountText • ${group.defaultCurrency}",
                                    style = AppTypography.BodySmall.copy(
                                        color = colors.textPrimary.copy(alpha = 0.65f),
                                    ),
                                )
                            }
                        }
                    }

                    val req = existingRequest
                    when {
                        isAlreadyMember -> {
                            Spacer(modifier = Modifier.height(14.dp))
                            DenkCard(
                                backgroundColor = if (colors.isDark) AppColors.Positive.copy(alpha = 0.12f) else AppColors.PositiveLight,
                                borderColor = AppColors.Positive.copy(alpha = if (colors.isDark) 0.35f else 0.3f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircleOutline,
                                        contentDescription = null,
                                        tint = if (colors.isDark) AppColors.Positive else Color(0xFF15803D),
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = alreadyMemberMsg,
                                        style = AppTypography.BodySmall.copy(
                                            color = if (colors.isDark) AppColors.Positive else Color(0xFF166534),
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                }
                            }
                        }
                        req != null && req.isLimitReached -> {
                            Spacer(modifier = Modifier.height(14.dp))
                            DenkCard(
                                backgroundColor = if (colors.isDark) AppColors.Negative.copy(alpha = 0.12f) else AppColors.NegativeLight,
                                borderColor = AppColors.Negative.copy(alpha = if (colors.isDark) 0.4f else 0.3f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(AppColors.Negative.copy(alpha = if (colors.isDark) 0.2f else 0.15f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Block,
                                            contentDescription = null,
                                            tint = AppColors.Negative,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = limitReachedMsg,
                                            style = AppTypography.BodyMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppColors.Negative,
                                            ),
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = stringResource(
                                                R.string.join_request_attempts_count,
                                                req.rejectionCount,
                                                3,
                                            ),
                                            style = AppTypography.Caption.copy(
                                                color = colors.textPrimary.copy(alpha = 0.7f),
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                        req != null && req.isPending -> {
                            Spacer(modifier = Modifier.height(14.dp))
                            val amber = if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
                            DenkCard(
                                backgroundColor = if (colors.isDark) amber.copy(alpha = 0.12f) else Color(0xFFFEF3C7),
                                borderColor = if (colors.isDark) amber.copy(alpha = 0.35f) else Color(0xFFFCD34D),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.HourglassTop,
                                        contentDescription = null,
                                        tint = amber,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(R.string.pending_approval_card_subtitle),
                                        style = AppTypography.BodySmall.copy(
                                            color = if (colors.isDark) amber else Color(0xFFB45309),
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                }
                            }
                        }
                        req != null && req.isRejected -> {
                            Spacer(modifier = Modifier.height(14.dp))
                            DenkCard(
                                backgroundColor = colorScheme.surfaceContainerHighest.copy(
                                    alpha = if (colors.isDark) 0.3f else 0.5f,
                                ),
                                borderColor = colorScheme.outlineVariant.copy(
                                    alpha = if (colors.isDark) 0.25f else 0.4f,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.join_request_attempts_used,
                                            req.rejectionCount,
                                        ),
                                        style = AppTypography.BodySmall.copy(
                                            color = colors.textPrimary.copy(alpha = 0.75f),
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    when {
                        isAlreadyMember -> DenkButton(
                            label = alreadyMemberMsg,
                            onClick = null,
                            fullWidth = true,
                        )
                        req != null && req.isLimitReached -> DenkButton(
                            label = limitReachedMsg,
                            onClick = null,
                            fullWidth = true,
                        )
                        req != null && req.isPending -> DenkButton(
                            label = stringResource(R.string.join_request_pending),
                            onClick = null,
                            fullWidth = true,
                        )
                        else -> DenkButton(
                            label = if (req != null && req.isRejected) {
                                stringResource(R.string.request_to_join_again)
                            } else {
                                stringResource(R.string.request_to_join_named, group.name)
                            },
                            isLoading = isRequesting,
                            onClick = { submitRequest() },
                            fullWidth = true,
                        )
                    }
                }
            }
        }
    }
}

private suspend fun awaitBarcodeScannerModuleInstall(
    moduleInstallClient: ModuleInstallClient,
    scanner: GmsBarcodeScanner,
): Boolean = suspendCancellableCoroutine { cont ->
    lateinit var listener: InstallStatusListener
    fun finish(success: Boolean) {
        moduleInstallClient.unregisterListener(listener)
        if (cont.isActive) cont.resume(success)
    }

    listener = InstallStatusListener { update ->
        when (update.installState) {
            ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> finish(true)
            ModuleInstallStatusUpdate.InstallState.STATE_FAILED,
            ModuleInstallStatusUpdate.InstallState.STATE_CANCELED,
            -> finish(false)
        }
    }

    cont.invokeOnCancellation {
        moduleInstallClient.unregisterListener(listener)
    }

    val request = ModuleInstallRequest.newBuilder()
        .addApi(scanner)
        .setListener(listener)
        .build()

    moduleInstallClient.installModules(request)
        .addOnSuccessListener { response ->
            if (response.areModulesAlreadyInstalled()) {
                finish(true)
            }
        }
        .addOnFailureListener {
            finish(false)
        }
        .addOnCanceledListener {
            finish(false)
        }
}
