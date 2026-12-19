package com.omerfarukay.paysnap.features.receipts.presentation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.pointerInput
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
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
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
import com.omerfarukay.paysnap.features.receipts.domain.parser.OverlayBoxKind
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptOverlayFilter
import com.omerfarukay.paysnap.features.receipts.util.CoordinateTransformer
import com.omerfarukay.paysnap.features.receipts.util.CropHandle
import com.omerfarukay.paysnap.features.receipts.util.ImageUtils
import com.omerfarukay.paysnap.features.receipts.util.NormalizedCropRect
import com.omerfarukay.paysnap.features.receipts.util.ReceiptCropGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val isEditingImage by viewModel.isEditingImage.collectAsStateWithLifecycle()

    var pendingCameraUriString by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val capturedUri = pendingCameraUriString?.let { Uri.parse(it) }
        if (success && capturedUri != null) {
            viewModel.onImageSelected(capturedUri)
        }
    }

    val documentScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val scannedUris = scanResult?.pages?.mapNotNull { it.imageUri }.orEmpty()
            if (scannedUris.isNotEmpty()) {
                viewModel.onImagesSelected(scannedUris)
            }
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.onImageSelected(uri)
        }
    }

    fun launchTakePictureFallback() {
        val tempUri = ImageUtils.createTempReceiptImageUri(context)
        pendingCameraUriString = tempUri.toString()
        takePictureLauncher.launch(tempUri)
    }

    fun launchCamera() {
        AppHaptics.selection(view)
        val activity = context.findActivity()
        if (activity == null) {
            launchTakePictureFallback()
            return
        }
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(false)
            .setPageLimit(4)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                try {
                    documentScannerLauncher.launch(
                        IntentSenderRequest.Builder(intentSender).build(),
                    )
                } catch (_: Exception) {
                    launchTakePictureFallback()
                }
            }
            .addOnFailureListener {
                launchTakePictureFallback()
            }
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

    var isCropMode by remember { mutableStateOf(false) }
    var cropRect by remember { mutableStateOf(NormalizedCropRect()) }
    var imageDimensions by remember(activeUri) { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(activeUri) {
        isCropMode = false
        cropRect = NormalizedCropRect()
        imageDimensions = if (activeUri != null) {
            withContext(Dispatchers.IO) {
                ImageUtils.readUprightImageDimensions(context, activeUri)?.let { it.width to it.height }
            }
        } else {
            null
        }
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

                            if (uiState is ReceiptScannerUiState.Success && showOverlay && !isCropMode) {
                                val successState = uiState as ReceiptScannerUiState.Success
                                ReceiptBoundingBoxOverlay(
                                    ocrResult = successState.ocrResult,
                                    parsedReceipt = parsedReceipt,
                                    modifier = Modifier.matchParentSize(),
                                )
                            }

                            val dims = imageDimensions
                            if (isCropMode && dims != null) {
                                ReceiptCropOverlay(
                                    imageWidth = dims.first,
                                    imageHeight = dims.second,
                                    cropRect = cropRect,
                                    onCropRectChange = { cropRect = it },
                                    onReset = { cropRect = NormalizedCropRect() },
                                    modifier = Modifier.matchParentSize(),
                                )
                            }

                            if (uiState !is ReceiptScannerUiState.Processing && !isEditingImage) {
                                if (!isCropMode) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        FilledTonalIconButton(
                                            onClick = {
                                                AppHaptics.selection(view)
                                                cropRect = NormalizedCropRect()
                                                isCropMode = true
                                            },
                                            enabled = imageDimensions != null,
                                            modifier = Modifier.size(48.dp),
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = colors.surface.copy(alpha = 0.92f),
                                                contentColor = colors.textPrimary,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Crop,
                                                contentDescription = stringResource(R.string.receipt_crop_action),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        FilledTonalIconButton(
                                            onClick = {
                                                AppHaptics.selection(view)
                                                viewModel.onRotateImage(90f)
                                            },
                                            modifier = Modifier.size(48.dp),
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = colors.surface.copy(alpha = 0.92f),
                                                contentColor = colors.textPrimary,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                                                contentDescription = stringResource(R.string.receipt_rotate_action),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        FilledTonalIconButton(
                                            onClick = { viewModel.onReset() },
                                            modifier = Modifier.size(48.dp),
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = colors.surface.copy(alpha = 0.92f),
                                                contentColor = colors.textPrimary,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.close_button_tooltip),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                } else {
                                    FilledTonalIconButton(
                                        onClick = {
                                            isCropMode = false
                                            cropRect = NormalizedCropRect()
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                            .size(48.dp),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = colors.surface.copy(alpha = 0.92f),
                                            contentColor = colors.textPrimary,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.close_button_tooltip),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }

                            if (isEditingImage) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(Color.Black.copy(alpha = 0.55f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AppLoader(size = 40.dp, color = Color.White)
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
                if (isCropMode && activeUri != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                AppHaptics.selection(view)
                                isCropMode = false
                                cropRect = NormalizedCropRect()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.common_cancel),
                                style = AppTypography.LabelMedium,
                            )
                        }
                        DenkButton(
                            label = stringResource(R.string.receipt_crop_apply),
                            modifier = Modifier.weight(1.4f),
                            onClick = if (!cropRect.isFullFrame && !isEditingImage) {
                                {
                                    AppHaptics.medium(view)
                                    isCropMode = false
                                    viewModel.onCropImage(cropRect)
                                }
                            } else {
                                null
                            },
                            icon = Icons.Rounded.Crop,
                        )
                    }
                } else {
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
                }

                if (uiState is ReceiptScannerUiState.Processing) {
                    TextButton(onClick = viewModel::onCancelScan) {
                        Text(stringResource(R.string.common_cancel))
                    }
                } else if (BuildConfig.DENK_PRESENTATION) {
                    var showOptions by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        OutlinedButton(
                            onClick = { showOptions = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.receipt_pilot_ocr_options),
                                style = AppTypography.LabelMedium.copy(color = colors.textPrimary),
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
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
                                .heightIn(min = 52.dp),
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
                                .heightIn(min = 48.dp),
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
                                .heightIn(min = 48.dp),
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
            aiAvailable = !BuildConfig.DENK_PERSONAL_PILOT,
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
    parsedReceipt: ParsedReceipt? = null,
) {
    val productAccent = DenkThemeTokens.colors.positiveFg
    val productFill = productAccent.copy(alpha = 0.14f)
    val totalAccent = MaterialTheme.colorScheme.primary
    val totalFill = totalAccent.copy(alpha = 0.18f)

    val highlights = remember(ocrResult, parsedReceipt) {
        if (parsedReceipt != null) {
            ReceiptOverlayFilter.selectHighlightBoxes(ocrResult, parsedReceipt)
        } else {
            emptyList()
        }
    }

    Canvas(modifier = modifier) {
        val viewWidth = size.width
        val viewHeight = size.height
        val productStroke = 1.75.dp.toPx()
        val totalStroke = 2.25.dp.toPx()
        val cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        if (parsedReceipt != null) {
            for (highlight in highlights) {
                val transformed = CoordinateTransformer.transform(
                    box = highlight.box,
                    imageWidth = ocrResult.imageWidth,
                    imageHeight = ocrResult.imageHeight,
                    viewWidth = viewWidth,
                    viewHeight = viewHeight,
                ) ?: continue
                val isTotal = highlight.kind == OverlayBoxKind.TOTAL
                val topLeft = Offset(transformed.left, transformed.top)
                val rectSize = Size(transformed.width, transformed.height)
                drawRoundRect(
                    color = if (isTotal) totalFill else productFill,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = cornerRadius,
                )
                drawRoundRect(
                    color = if (isTotal) totalAccent else productAccent,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = cornerRadius,
                    style = Stroke(width = if (isTotal) totalStroke else productStroke),
                )
            }
        } else {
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
                    color = productFill,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = cornerRadius,
                )
                drawRoundRect(
                    color = productAccent,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = cornerRadius,
                    style = Stroke(width = productStroke),
                )
            }
        }
    }
}

@Composable
private fun ReceiptCropOverlay(
    imageWidth: Int,
    imageHeight: Int,
    cropRect: NormalizedCropRect,
    onCropRectChange: (NormalizedCropRect) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCropRect by rememberUpdatedState(cropRect)
    val latestOnCropRectChange by rememberUpdatedState(onCropRectChange)
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(modifier = modifier) {
        val viewWidthPx = constraints.maxWidth.toFloat()
        val viewHeightPx = constraints.maxHeight.toFloat()
        val displayedRect = remember(imageWidth, imageHeight, viewWidthPx, viewHeightPx) {
            ReceiptCropGeometry.computeDisplayedImageRect(
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                viewWidth = viewWidthPx,
                viewHeight = viewHeightPx,
            )
        }

        if (displayedRect != null && displayedRect.width > 0f && displayedRect.height > 0f) {
            var activeHandle by remember { mutableStateOf<CropHandle?>(null) }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(displayedRect) {
                        val touchRadiusPx = 28.dp.toPx()
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                val cur = latestCropRect
                                val cLeft = displayedRect.left + cur.left * displayedRect.width
                                val cTop = displayedRect.top + cur.top * displayedRect.height
                                val cRight = displayedRect.left + cur.right * displayedRect.width
                                val cBottom = displayedRect.top + cur.bottom * displayedRect.height
                                activeHandle = ReceiptCropGeometry.hitTestHandle(
                                    touchX = startOffset.x,
                                    touchY = startOffset.y,
                                    cropLeft = cLeft,
                                    cropTop = cTop,
                                    cropRight = cRight,
                                    cropBottom = cBottom,
                                    handleTouchRadiusPx = touchRadiusPx,
                                )
                            },
                            onDragEnd = { activeHandle = null },
                            onDragCancel = { activeHandle = null },
                            onDrag = { change, dragAmount ->
                                val handle = activeHandle ?: return@detectDragGestures
                                change.consume()
                                val dxNorm = dragAmount.x / displayedRect.width
                                val dyNorm = dragAmount.y / displayedRect.height
                                latestOnCropRectChange(
                                    latestCropRect.resizedBy(handle, dxNorm, dyNorm),
                                )
                            },
                        )
                    },
            ) {
                val cLeft = displayedRect.left + cropRect.left * displayedRect.width
                val cTop = displayedRect.top + cropRect.top * displayedRect.height
                val cRight = displayedRect.left + cropRect.right * displayedRect.width
                val cBottom = displayedRect.top + cropRect.bottom * displayedRect.height
                val cWidth = (cRight - cLeft).coerceAtLeast(1f)
                val cHeight = (cBottom - cTop).coerceAtLeast(1f)

                val scrimColor = Color.Black.copy(alpha = 0.54f)
                // Top scrim
                if (cTop > 0f) {
                    drawRect(scrimColor, Offset.Zero, Size(size.width, cTop))
                }
                // Bottom scrim
                if (cBottom < size.height) {
                    drawRect(scrimColor, Offset(0f, cBottom), Size(size.width, size.height - cBottom))
                }
                // Left scrim
                if (cLeft > 0f) {
                    drawRect(scrimColor, Offset(0f, cTop), Size(cLeft, cHeight))
                }
                // Right scrim
                if (cRight < size.width) {
                    drawRect(scrimColor, Offset(cRight, cTop), Size(size.width - cRight, cHeight))
                }

                // Rule-of-thirds grid
                val gridColor = Color.White.copy(alpha = 0.35f)
                val gridStroke = 1.dp.toPx()
                for (step in 1..2) {
                    val x = cLeft + cWidth * (step / 3f)
                    drawLine(gridColor, Offset(x, cTop), Offset(x, cBottom), strokeWidth = gridStroke)
                    val y = cTop + cHeight * (step / 3f)
                    drawLine(gridColor, Offset(cLeft, y), Offset(cRight, y), strokeWidth = gridStroke)
                }

                // Outer frame
                drawRect(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = Offset(cLeft, cTop),
                    size = Size(cWidth, cHeight),
                    style = Stroke(width = 1.5.dp.toPx()),
                )

                // L-shaped corner handles
                val handleLen = minOf(22.dp.toPx(), cWidth * 0.3f, cHeight * 0.3f)
                val handleStroke = 3.5.dp.toPx()

                fun drawCorner(x: Float, y: Float, dx: Float, dy: Float) {
                    drawLine(accent, Offset(x, y), Offset(x + dx * handleLen, y), strokeWidth = handleStroke, cap = StrokeCap.Round)
                    drawLine(accent, Offset(x, y), Offset(x, y + dy * handleLen), strokeWidth = handleStroke, cap = StrokeCap.Round)
                }

                drawCorner(cLeft, cTop, 1f, 1f)
                drawCorner(cRight, cTop, -1f, 1f)
                drawCorner(cLeft, cBottom, 1f, -1f)
                drawCorner(cRight, cBottom, -1f, -1f)
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.65f),
            ) {
                Text(
                    text = stringResource(R.string.receipt_crop_hint),
                    style = AppTypography.BodySmall.copy(color = Color.White),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            if (!cropRect.isFullFrame) {
                Surface(
                    onClick = onReset,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.receipt_crop_reset),
                            style = AppTypography.LabelMedium.copy(color = Color.White),
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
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
