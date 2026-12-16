package com.omerfarukay.paysnap.features.receipts.presentation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.omerfarukay.paysnap.BuildConfig
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.model.productCount
import com.omerfarukay.paysnap.features.receipts.util.CoordinateTransformer
import com.omerfarukay.paysnap.features.receipts.util.ImageUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptScannerScreen(
    onBack: () -> Unit,
    onProceedToVerify: (receipt: ParsedReceipt, imageUriString: String?, autoTriggerAi: Boolean) -> Unit,
    viewModel: ReceiptScannerViewModel = hiltViewModel(),
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val showOverlay by viewModel.showOverlay.collectAsStateWithLifecycle()
    val parsedReceipt by viewModel.parsedReceipt.collectAsStateWithLifecycle()
    val showSummarySheet by viewModel.showSummarySheet.collectAsStateWithLifecycle()

    var pendingCameraUriString by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val capturedUri = pendingCameraUriString?.let { Uri.parse(it) }
        if (success && capturedUri != null) {
            viewModel.onImageSelected(capturedUri)
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.onImageSelected(uri)
        }
    }

    fun launchCamera() {
        AppHaptics.selection(view)
        val tempUri = ImageUtils.createTempReceiptImageUri(context)
        pendingCameraUriString = tempUri.toString()
        takePictureLauncher.launch(tempUri)
    }

    fun launchGallery() {
        AppHaptics.selection(view)
        pickMediaLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val activeUri: Uri? = when (val state = uiState) {
        is ReceiptScannerUiState.ImageSelected -> state.uri
        is ReceiptScannerUiState.Processing -> state.uri
        is ReceiptScannerUiState.Success -> state.uri
        is ReceiptScannerUiState.EmptyResult -> state.uri
        is ReceiptScannerUiState.Error -> state.uri
        is ReceiptScannerUiState.Idle -> null
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.receipt_scan_title),
                        style = AppTypography.H2.copy(color = colors.textPrimary),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.bg,
                    navigationIconContentColor = colors.textPrimary,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (activeUri != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DenkCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        padding = PaddingValues(0.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = activeUri,
                                contentDescription = stringResource(R.string.receipt_scan_title),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit,
                            )

                            if (uiState is ReceiptScannerUiState.Success && showOverlay) {
                                val successState = uiState as ReceiptScannerUiState.Success
                                ReceiptBoundingBoxOverlay(
                                    ocrResult = successState.ocrResult,
                                    modifier = Modifier.matchParentSize(),
                                )
                            }

                            if (uiState !is ReceiptScannerUiState.Processing) {
                                FilledTonalIconButton(
                                    onClick = { viewModel.onReset() },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp)
                                        .size(44.dp),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = colors.surface.copy(alpha = 0.92f),
                                        contentColor = colors.textPrimary,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.close_button_tooltip),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            if (uiState is ReceiptScannerUiState.Processing) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(Color.Black.copy(alpha = 0.68f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        AppLoader(size = 44.dp, color = Color.White)
                                        Spacer(Modifier.height(14.dp))
                                        Text(
                                            text = stringResource(R.string.receipt_analyzing_title),
                                            style = AppTypography.H3.copy(color = Color.White),
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = stringResource(R.string.receipt_analyzing_subtitle),
                                            style = AppTypography.BodySmall.copy(
                                                color = Color.White.copy(alpha = 0.8f),
                                            ),
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 24.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = uiState is ReceiptScannerUiState.Success) {
                        val successState = uiState as? ReceiptScannerUiState.Success
                        if (successState != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.positiveFg,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.receipt_lines_detected,
                                            successState.ocrResult.lines.size,
                                        ),
                                        style = AppTypography.LabelMedium.copy(color = colors.textPrimary),
                                    )
                                }
                                FilterChip(
                                    selected = showOverlay,
                                    onClick = { viewModel.onToggleOverlay(!showOverlay) },
                                    label = {
                                        Text(
                                            text = stringResource(
                                                if (showOverlay) R.string.receipt_hide_boxes
                                                else R.string.receipt_show_boxes
                                            ),
                                            style = AppTypography.LabelSmall,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (showOverlay) Icons.Rounded.Visibility
                                            else Icons.Rounded.VisibilityOff,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colorScheme.secondaryContainer,
                                        selectedLabelColor = colorScheme.onSecondaryContainer,
                                    ),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = uiState is ReceiptScannerUiState.EmptyResult) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .background(colors.warningBg, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = colors.warningFg,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.receipt_empty_ocr),
                                style = AppTypography.BodySmall.copy(color = colors.warningFg),
                            )
                        }
                    }

                    AnimatedVisibility(visible = uiState is ReceiptScannerUiState.Error) {
                        val err = (uiState as? ReceiptScannerUiState.Error)?.message.orEmpty()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .background(colors.negativeBg, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = colors.negativeFg,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = err,
                                style = AppTypography.BodySmall.copy(color = colors.negativeFg),
                            )
                        }
                    }
                }
            } else {
                // Idle viewfinder card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    DenkCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        padding = PaddingValues(28.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ScannerViewfinderGraphic(
                                primaryColor = colorScheme.primary,
                                subtleColor = colors.border,
                            )
                            Spacer(Modifier.height(20.dp))
                            Text(
                                text = stringResource(R.string.receipt_scan_title),
                                style = AppTypography.H2.copy(color = colors.textPrimary),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.receipt_scan_subtitle),
                                style = AppTypography.BodyMedium.copy(color = colors.textSecondary),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            val success = uiState as? ReceiptScannerUiState.Success
            val engineInfo = when {
                success?.paddleFallback == true -> R.string.receipt_pilot_fallback
                success?.advancedApplied == true -> R.string.receipt_pilot_advanced_used
                success?.advancedRequested == true -> R.string.receipt_pilot_advanced_fallback
                else -> null
            }
            if (engineInfo != null) {
                Text(
                    text = stringResource(engineInfo),
                    style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                )
            }
            Spacer(Modifier.height(14.dp))

            // Bottom Action Area
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (uiState) {
                    is ReceiptScannerUiState.ImageSelected,
                    is ReceiptScannerUiState.EmptyResult,
                    is ReceiptScannerUiState.Error -> {
                        if (activeUri != null) {
                            DenkButton(
                                label = stringResource(R.string.receipt_analyze_button),
                                fullWidth = true,
                                onClick = {
                                    AppHaptics.medium(view)
                                    viewModel.onProcessReceiptClick()
                                },
                                icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                            )
                        }
                    }
                    is ReceiptScannerUiState.Success -> {
                        val receipt = parsedReceipt
                        if (receipt != null) {
                            DenkButton(
                                label = stringResource(R.string.receipt_view_summary, receipt.items.productCount),
                                fullWidth = true,
                                onClick = {
                                    AppHaptics.selection(view)
                                    viewModel.onShowSummarySheet(true)
                                },
                                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                            )
                        }
                    }
                    else -> Unit
                }

                if (uiState is ReceiptScannerUiState.Processing) {
                    TextButton(onClick = viewModel::onCancelScan) {
                        Text(stringResource(R.string.common_cancel))
                    }
                } else if (BuildConfig.DENK_PRESENTATION) {
                    var showOptions by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { showOptions = true }) {
                            Text(stringResource(R.string.receipt_pilot_ocr_options))
                        }
                        DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                            if (activeUri != null && uiState is ReceiptScannerUiState.Success) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.receipt_pilot_mlkit)) },
                                    onClick = {
                                        showOptions = false
                                        viewModel.onProcessReceiptClick()
                                    },
                                )
                            }
                            if (activeUri != null && viewModel.hasOcrPreview) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.receipt_pilot_advanced)) },
                                    onClick = {
                                        showOptions = false
                                        viewModel.onProcessReceiptClick(useAdvanced = true)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.receipt_preview_engine)) },
                                    onClick = {
                                        showOptions = false
                                        viewModel.onProcessReceiptClick(usePaddlePreview = true)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.receipt_preview_manual)) },
                                onClick = {
                                    showOptions = false
                                    onProceedToVerify(ParsedReceipt(), activeUri?.toString(), false)
                                },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (activeUri == null) {
                        DenkButton(
                            label = stringResource(R.string.receipt_take_photo),
                            onClick = ::launchCamera,
                            icon = Icons.Rounded.CameraAlt,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = ::launchGallery,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.receipt_pick_gallery),
                                style = AppTypography.Button.copy(color = colors.textPrimary),
                            )
                        }
                    } else if (uiState !is ReceiptScannerUiState.Processing) {
                        OutlinedButton(
                            onClick = ::launchCamera,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.receipt_take_photo),
                                style = AppTypography.LabelMedium.copy(color = colors.textPrimary),
                            )
                        }
                        OutlinedButton(
                            onClick = ::launchGallery,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.receipt_pick_gallery),
                                style = AppTypography.LabelMedium.copy(color = colors.textPrimary),
                            )
                        }
                    }
                }
            }
        }
    }

    val currentParsed = parsedReceipt
    if (showSummarySheet && currentParsed != null) {
        ReceiptSummarySheet(
            parsedReceipt = currentParsed,
            aiAvailable = BuildConfig.GEMINI_API_KEY.isNotBlank(),
            onDismissRequest = { viewModel.onShowSummarySheet(false) },
            onRetake = {
                viewModel.onShowSummarySheet(false)
                launchCamera()
            },
            onProceedToVerify = { receipt ->
                viewModel.onShowSummarySheet(false)
                onProceedToVerify(receipt, activeUri?.toString(), false)
            },
            onRepairWithAi = { receipt ->
                viewModel.onShowSummarySheet(false)
                onProceedToVerify(receipt, activeUri?.toString(), true)
            },
        )
    }
}

@Composable
private fun ScannerViewfinderGraphic(
    primaryColor: Color,
    subtleColor: Color,
) {
    Box(
        modifier = Modifier.size(132.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 3.5.dp.toPx()
            val cornerLen = 28.dp.toPx()
            val w = size.width
            val h = size.height
            val drawCorner = { path: Path ->
                drawPath(
                    path = path,
                    color = primaryColor,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
            // Top-left
            drawCorner(Path().apply { moveTo(0f, cornerLen); lineTo(0f, 0f); lineTo(cornerLen, 0f) })
            // Top-right
            drawCorner(Path().apply { moveTo(w - cornerLen, 0f); lineTo(w, 0f); lineTo(w, cornerLen) })
            // Bottom-left
            drawCorner(Path().apply { moveTo(0f, h - cornerLen); lineTo(0f, h); lineTo(cornerLen, h) })
            // Bottom-right
            drawCorner(Path().apply { moveTo(w - cornerLen, h); lineTo(w, h); lineTo(w, h - cornerLen) })
            // Scan line
            drawLine(
                color = subtleColor,
                start = Offset(16.dp.toPx(), h / 2f),
                end = Offset(w - 16.dp.toPx(), h / 2f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
            contentDescription = null,
            tint = primaryColor,
            modifier = Modifier.size(48.dp),
        )
    }
}

@Composable
fun ReceiptBoundingBoxOverlay(
    ocrResult: OcrResult,
    modifier: Modifier = Modifier,
) {
    val accent = DenkThemeTokens.colors.positiveFg
    val fillColor = accent.copy(alpha = 0.16f)

    Canvas(modifier = modifier) {
        val viewWidth = size.width
        val viewHeight = size.height
        val strokeWidth = 1.75.dp.toPx()
        val cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        for (line in ocrResult.lines) {
            val box = line.box ?: continue
            val transformed = CoordinateTransformer.transform(
                box = box,
                imageWidth = ocrResult.imageWidth,
                imageHeight = ocrResult.imageHeight,
                viewWidth = viewWidth,
                viewHeight = viewHeight,
            ) ?: continue

            val topLeft = Offset(transformed.left, transformed.top)
            val rectSize = Size(transformed.width, transformed.height)
            drawRoundRect(
                color = fillColor,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
            )
            drawRoundRect(
                color = accent,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = strokeWidth),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReceiptSummarySheet(
    parsedReceipt: ParsedReceipt,
    aiAvailable: Boolean,
    onDismissRequest: () -> Unit,
    onRetake: () -> Unit,
    onProceedToVerify: (ParsedReceipt) -> Unit,
    onRepairWithAi: (ParsedReceipt) -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val productCount = parsedReceipt.items.productCount

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.receipt_summary_title),
                        style = AppTypography.H2.copy(color = colors.textPrimary),
                    )
                    if (!parsedReceipt.merchantName.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Store,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = parsedReceipt.merchantName,
                                style = AppTypography.BodyMedium.copy(color = colors.textSecondary),
                            )
                        }
                    }
                }
                IconButton(onClick = onDismissRequest) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                        tint = colors.textSecondary,
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = colors.borderSubtle,
            )

            // Match / mismatch banner
            if (parsedReceipt.isTotalMatched && !parsedReceipt.requiresOcrReview && productCount > 0) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.positiveBg,
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = colors.positiveFg,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.receipt_total_matched),
                                style = AppTypography.LabelMedium.copy(
                                    color = colors.positiveFg,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Text(
                                text = stringResource(
                                    R.string.receipt_official_total,
                                    parsedReceipt.formattedCalculatedTotal,
                                ),
                                style = AppTypography.BodySmall.copy(color = colors.positiveFg),
                            )
                        }
                    }
                }
            } else {
                val isCriticalEmpty = productCount == 0
                val bg = if (isCriticalEmpty) colors.negativeBg else colors.warningBg
                val fg = if (isCriticalEmpty) colors.negativeFg else colors.warningFg
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = bg,
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = fg,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(
                                    when {
                                        parsedReceipt.detectedTotalKurus == null -> R.string.receipt_total_missing
                                        !parsedReceipt.isTotalMatched -> R.string.receipt_total_mismatch
                                        else -> R.string.receipt_ocr_review_needed
                                    }
                                ),
                                style = AppTypography.LabelMedium.copy(
                                    color = fg,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Text(
                                text = stringResource(
                                    R.string.receipt_mismatch_detail,
                                    parsedReceipt.formattedDetectedTotal ?: stringResource(R.string.receipt_unknown_value),
                                    parsedReceipt.formattedCalculatedTotal,
                                ),
                                style = AppTypography.BodySmall.copy(color = fg),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = if (productCount == 0) stringResource(R.string.receipt_no_products)
                else stringResource(R.string.receipt_extracted_items, productCount),
                style = AppTypography.LabelMedium.copy(color = colors.textSecondary),
            )
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(parsedReceipt.items, key = { it.id }) { item ->
                    SummaryReceiptItemRow(item = item)
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = colors.borderSubtle,
            )

            val needsAiRepair = parsedReceipt.requiresOcrReview || !parsedReceipt.isTotalMatched ||
                productCount == 0 ||
                parsedReceipt.items.any { it.confidenceWarning }

            if (needsAiRepair && !BuildConfig.DENK_PERSONAL_PILOT) {
                ReceiptAiRepairButton(
                    available = aiAvailable,
                    onClick = { onRepairWithAi(parsedReceipt) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
            }

            if (productCount == 0) {
                TextButton(onClick = onRetake, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.receipt_take_photo))
                }
            }
            DenkButton(
                label = stringResource(R.string.receipt_proceed_verify),
                fullWidth = true,
                onClick = { onProceedToVerify(parsedReceipt) },
                icon = Icons.AutoMirrored.Rounded.ArrowForward,
            )
        }
    }
}

@Composable
private fun SummaryReceiptItemRow(item: ReceiptItem) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val isDiscount = item.totalPriceKurus < 0L

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.bg,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.confidenceWarning) colors.warningFg.copy(alpha = 0.6f) else colors.borderSubtle,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (item.quantity > 1) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(colorScheme.secondaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${item.quantity}x",
                            style = AppTypography.LabelSmall.copy(
                                color = colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.name,
                        style = AppTypography.BodyMedium.copy(
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    if (isDiscount) {
                        Text(
                            text = stringResource(R.string.receipt_item_discount),
                            style = AppTypography.LabelSmall.copy(color = colors.positiveFg),
                        )
                    }
                    if (item.confidenceWarning) {
                        Text(
                            text = stringResource(R.string.receipt_item_check),
                            style = AppTypography.LabelSmall.copy(color = colors.warningFg),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = item.formattedTotalPrice,
                style = AppTypography.monetary(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDiscount) colors.positiveFg else colors.textPrimary,
                ),
            )
        }
    }
}
