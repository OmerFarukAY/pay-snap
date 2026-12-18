package com.omerfarukay.paysnap.features.groups.presentation

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkButtonVariant
import com.omerfarukay.paysnap.features.groups.domain.QrInvitePayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Generates a high-contrast QR Code ImageBitmap off the main thread for a given payload string.
 */
@Composable
fun rememberQrCodeBitmap(
    payload: String,
    sizePx: Int = 512,
): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, payload, sizePx) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val hints = mapOf(
                    EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN to 1,
                    EncodeHintType.CHARACTER_SET to "UTF-8",
                )
                val bitMatrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
                val pixels = IntArray(sizePx * sizePx)
                val darkPixel = AndroidColor.parseColor("#0F172A")
                val lightPixel = AndroidColor.WHITE
                for (y in 0 until sizePx) {
                    val offset = y * sizePx
                    for (x in 0 until sizePx) {
                        pixels[offset + x] = if (bitMatrix[x, y]) darkPixel else lightPixel
                    }
                }
                Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                    setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}

/**
 * Bottom sheet displaying a scannable QR code for a group's invite code,
 * paired with one-tap copy and native Share Sheet actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupQrInviteSheet(
    groupName: String,
    inviteCode: String,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current

    var isCopied by remember { mutableStateOf(false) }
    val shareUrl = remember(inviteCode) { QrInvitePayload.shareUrl(inviteCode) }
    val qrBitmap = rememberQrCodeBitmap(payload = shareUrl)

    val shareMessage = stringResource(R.string.qr_share_invite_message, groupName, shareUrl, inviteCode)
    val shareTitle = stringResource(R.string.qr_invite_title)

    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2000L)
            isCopied = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.bg,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.qr_invite_title),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                    Text(
                        text = groupName,
                        style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // High-contrast white QR container (always white so camera scanners read reliably in dark mode)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = if (colors.isDark) 0.dp else 4.dp,
                modifier = Modifier
                    .border(
                        width = 1.5.dp,
                        color = colorScheme.primary.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(24.dp),
                    ),
            ) {
                Box(
                    modifier = Modifier.padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = stringResource(R.string.qr_invite_title),
                            modifier = Modifier.size(216.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Invite Code Pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isCopied) AppColors.Positive.copy(alpha = 0.12f)
                        else colorScheme.surfaceContainerHighest
                    )
                    .border(
                        width = 1.dp,
                        color = if (isCopied) AppColors.Positive.copy(alpha = 0.35f) else colors.border,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = inviteCode,
                    style = AppTypography.monetary(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCopied) AppColors.Positive else colors.textPrimary,
                    ),
                    letterSpacing = 3.sp,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.qr_invite_subtitle),
                textAlign = TextAlign.Center,
                style = AppTypography.BodySmall.copy(color = colors.textSecondary),
            )

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DenkButton(
                    label = stringResource(if (isCopied) R.string.qr_code_copied else R.string.qr_copy_code),
                    icon = if (isCopied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                    variant = DenkButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f),
                    height = 46.dp,
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("invite_code", inviteCode))
                        AppHaptics.light(view)
                        isCopied = true
                    },
                )
                DenkButton(
                    label = stringResource(R.string.qr_share_code),
                    icon = Icons.Rounded.Share,
                    variant = DenkButtonVariant.PRIMARY,
                    modifier = Modifier.weight(1f),
                    height = 46.dp,
                    onClick = {
                        AppHaptics.light(view)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareMessage)
                        }
                        try {
                            context.startActivity(Intent.createChooser(intent, shareTitle))
                        } catch (_: ActivityNotFoundException) {
                            // No share handler installed on device
                        }
                    },
                )
            }
        }
    }
}
