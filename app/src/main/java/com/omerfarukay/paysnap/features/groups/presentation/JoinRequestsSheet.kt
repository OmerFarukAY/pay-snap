package com.omerfarukay.paysnap.features.groups.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoadingOverlay
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinRequestsSheet(
    group: GroupModel,
    currentUserUid: String,
    requestsFlow: Flow<List<JoinRequestModel>>,
    onApprove: suspend (JoinRequestModel) -> Unit,
    onReject: suspend (String) -> Unit,
    onUndoReject: suspend (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val requests by requestsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loadingMessage by remember { mutableStateOf<String?>(null) }
    val approveLabel = stringResource(R.string.approve_button)
    val rejectLabel = stringResource(R.string.reject_button)
    val rejectedToast = stringResource(R.string.join_request_rejected_snackbar)
    val undoLabel = stringResource(R.string.undo_action)
    val dateFormat = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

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
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.join_requests_title),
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

            if (requests.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Inbox,
                        contentDescription = null,
                        tint = colors.textPrimary.copy(alpha = 0.3f),
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.no_pending_requests),
                        style = AppTypography.BodyMedium.copy(
                            color = colors.textPrimary.copy(alpha = 0.6f),
                        ),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    requests.forEach { req ->
                        DenkCard(
                            padding = PaddingValues(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.primary.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = req.displayName.firstOrNull()?.uppercase() ?: "?",
                                        style = AppTypography.H3.copy(color = colorScheme.primary),
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = req.displayName,
                                        style = AppTypography.H3.copy(color = colors.textPrimary),
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = dateFormat.format(req.createdAt),
                                        style = AppTypography.Caption.copy(
                                            color = colors.textPrimary.copy(alpha = 0.5f),
                                        ),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (currentUserUid.isBlank()) return@IconButton
                                        val isLast = requests.size <= 1
                                        scope.launch {
                                            loadingMessage = rejectLabel
                                            try {
                                                onReject(req.uid)
                                                loadingMessage = null
                                                if (isLast) onDismiss()
                                                ToastManager.showAction(
                                                    message = rejectedToast,
                                                    actionLabel = undoLabel,
                                                    onAction = {
                                                        scope.launch {
                                                            try {
                                                                onUndoReject(req.uid)
                                                            } catch (e: Throwable) {
                                                                ToastManager.showError(
                                                                    context.localizedErrorMessage(e)
                                                                )
                                                            }
                                                        }
                                                    },
                                                )
                                            } catch (e: Throwable) {
                                                loadingMessage = null
                                                ToastManager.showError(context.localizedErrorMessage(e))
                                            }
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = rejectLabel,
                                        tint = AppColors.Negative,
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                IconButton(
                                    onClick = {
                                        if (currentUserUid.isBlank()) return@IconButton
                                        scope.launch {
                                            loadingMessage = approveLabel
                                            try {
                                                onApprove(req)
                                            } catch (e: Throwable) {
                                                ToastManager.showError(context.localizedErrorMessage(e))
                                            } finally {
                                                loadingMessage = null
                                            }
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = approveLabel,
                                        tint = AppColors.Positive,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    AppLoadingOverlay(visible = loadingMessage != null, message = loadingMessage)
}
