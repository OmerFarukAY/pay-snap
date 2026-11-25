package com.example.paysnap.ui.verification

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import com.example.paysnap.ui.verification.components.AiConsentDialog
import com.example.paysnap.ui.verification.components.AiInsightCard
import com.example.paysnap.ui.verification.components.AiRepairPreviewSheet
import com.example.paysnap.ui.verification.components.EditReceiptItemDialog
import com.example.paysnap.ui.verification.components.SetDetectedTotalDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptVerificationScreen(
    initialReceipt: ParsedReceipt,
    imageUriString: String?,
    onNavigateBack: () -> Unit,
    onConfirmHandoff: (ConfirmedReceipt) -> Unit,
    modifier: Modifier = Modifier,
    autoTriggerAi: Boolean = false,
    viewModel: ReceiptVerificationViewModel = viewModel()
) {
    val rawOcrText = remember(initialReceipt) {
        initialReceipt.rawOcrText?.takeIf { it.isNotBlank() } ?: buildString {
            appendLine("Mekan: ${initialReceipt.merchantName ?: "Bilinmiyor"}")
            initialReceipt.items.forEach { item ->
                appendLine("${item.quantity}x ${item.name} ${item.formattedTotalPrice}")
            }
            if (initialReceipt.detectedTotalKurus != null) {
                appendLine("Toplam: ${initialReceipt.formattedDetectedTotal}")
            }
        }
    }

    var hasAutoTriggeredAi by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(initialReceipt, imageUriString) {
        viewModel.initialize(initialReceipt, imageUriString)
        if (autoTriggerAi && !hasAutoTriggeredAi && viewModel.isApiKeyAvailable) {
            hasAutoTriggeredAi = true
            viewModel.requestAiRepair(imageUriString, rawOcrText)
        }
    }

    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val currentImageUri by viewModel.imageUriString.collectAsStateWithLifecycle()

    val isAiLoading by viewModel.isAiLoading.collectAsStateWithLifecycle()
    val aiPreviewResult by viewModel.aiPreviewResult.collectAsStateWithLifecycle()
    val isConsentGranted by viewModel.isConsentGranted.collectAsStateWithLifecycle()
    val showConsentDialog by viewModel.showConsentDialog.collectAsStateWithLifecycle()
    val showAiUndoConfirmation by viewModel.showAiUndoConfirmation.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    // One-shot AI hata mesajlarını Snackbar ile göster
    LaunchedEffect(Unit) {
        viewModel.aiErrorEvent.collect { errorMsg ->
            snackbarHostState.showSnackbar(message = errorMsg)
        }
    }

    var editingItem by remember { mutableStateOf<ReceiptItem?>(null) }
    var isAddingNewItem by remember { mutableStateOf(false) }
    var isEditingTotal by remember { mutableStateOf(false) }
    var showMismatchWarningDialog by remember { mutableStateOf(false) }
    var showFullScreenImageDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Adisyonu Doğrula",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = editorState.merchantName ?: "Mekan Adı Belirtilmemiş",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Geri Dön"
                        )
                    }
                },
                actions = {
                    if (isConsentGranted) {
                        IconButton(
                            onClick = {
                                viewModel.revokeConsent()
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Bulut AI izni geri alındı.")
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudOff,
                                contentDescription = "Bulut İznini Geri Al",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Button(
                        onClick = {
                            if (!editorState.isTotalMatched) {
                                showMismatchWarningDialog = true
                            } else {
                                onConfirmHandoff(viewModel.getConfirmedReceipt())
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = "Adisyonu Onayla ve Masaya Bölüştür",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "header-spacer") {
                Spacer(modifier = Modifier.height(4.dp))
            }

            // 1. Üç Durumlu Canlı Sağlama Kartı (Total Banner)
            item(key = "total-validation-banner") {
                TotalValidationBanner(
                    isMatched = editorState.isTotalMatched,
                    detectedTotal = editorState.formattedDetectedTotal,
                    calculatedTotal = editorState.formattedCalculatedTotal,
                    difference = editorState.formattedDifference,
                    onEditTotalClick = { isEditingTotal = true }
                )
            }

            // 2. Yapay Zeka Onarım ve Durum Alanı (Gemini Fallback)
            item(key = "ai-repair-controls") {
                if (isAiLoading) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Gemini fişi onarıyor...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            OutlinedButton(
                                onClick = { viewModel.cancelAiRepair() },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("İptal Et")
                            }
                        }
                    }
                } else {
                    val shouldHighlightAi = !editorState.isTotalMatched ||
                            editorState.detectedTotalKurus == null ||
                            editorState.items.isEmpty() ||
                            editorState.items.any { it.confidenceWarning }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { viewModel.requestAiRepair(currentImageUri, rawOcrText) },
                            enabled = viewModel.isApiKeyAvailable,
                            modifier = Modifier.weight(1f),
                            colors = if (shouldHighlightAi && viewModel.isApiKeyAvailable) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (viewModel.isApiKeyAvailable) "✨ Gemini ile Onar" else "AI için API anahtarı yok",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        if (editorState.canUndoAi) {
                            OutlinedButton(
                                onClick = { viewModel.onUndoAiRequested() },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("AI Geri Al")
                            }
                        }
                    }
                }
            }

            // 3. Deterministik / AI Harcama İçgörü Kartı
            if (editorState.aiInsightNote != null) {
                item(key = "ai-insight-card") {
                    AiInsightCard(
                        insightNote = editorState.aiInsightNote!!,
                        onClear = { viewModel.clearInsightNote() }
                    )
                }
            }

            // 4. Fiş Küçük Önizleme Kartı (Tıklanınca büyütür)
            if (currentImageUri != null) {
                item(key = "receipt-thumbnail") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showFullScreenImageDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = currentImageUri,
                                contentDescription = "Fiş Küçük Önizleme",
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Orijinal Fiş Görseli",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Kağıt fişle karşılaştırmak için dokunun",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 5. Kalem Listesi Başlığı ve "+ Yeni Kalem Ekle" butonu
            item(key = "items-section-header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ayrıştırılan Kalemler (${editorState.items.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    TextButton(onClick = { isAddingNewItem = true }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Yeni Kalem Ekle",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Yeni Kalem")
                    }
                }
            }

            // 6. Kalemler Listesi (LazyColumn, key = id)
            items(
                items = editorState.items,
                key = { it.id }
            ) { item ->
                VerificationItemCard(
                    item = item,
                    onClick = { editingItem = item },
                    onDelete = {
                        val deletedItemName = item.name
                        viewModel.deleteItem(item.id)
                        coroutineScope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = "\"$deletedItemName\" silindi",
                                actionLabel = "Geri Al",
                                duration = SnackbarDuration.Short
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                viewModel.undoDelete()
                            }
                        }
                    }
                )
            }

            item(key = "bottom-spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // --- İLETİŞİM KUTULARI VE MODAL SAYFALAR ---

        // 1. Bulut Açık Rıza Penceresi
        if (showConsentDialog) {
            AiConsentDialog(
                onConfirm = { viewModel.grantConsentAndStartRepair(currentImageUri, rawOcrText) },
                onDismiss = { viewModel.declineConsent() }
            )
        }

        // 2. Yapay Zeka Onarım Önizlemesi (BottomSheet)
        if (aiPreviewResult != null) {
            AiRepairPreviewSheet(
                currentState = editorState,
                previewResult = aiPreviewResult!!,
                onAccept = { viewModel.acceptAiPreview() },
                onReject = { viewModel.rejectAiPreview() }
            )
        }

        // 3. AI Geri Alma Onay Penceresi (El ile düzenleme yapıldıysa)
        if (showAiUndoConfirmation) {
            AlertDialog(
                onDismissRequest = { viewModel.dismissUndoAiConfirmation() },
                icon = {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text("Düzenlemeler Geri Alınsın mı?", fontWeight = FontWeight.Bold)
                },
                text = {
                    Text("Yapay zeka uygulandıktan sonra yaptığınız el ile düzenlemeler de sıfırlanıp AI öncesi orijinal duruma dönülecektir. Devam etmek istiyor musunuz?")
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.confirmUndoAi() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Evet, Geri Al")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissUndoAiConfirmation() }) {
                        Text("Vazgeç")
                    }
                }
            )
        }

        // 4. Kalem Düzenleme İletişim Kutusu
        if (editingItem != null) {
            EditReceiptItemDialog(
                initialItem = editingItem,
                onDismissRequest = { editingItem = null },
                onSave = { name, quantity, priceKurus ->
                    viewModel.updateItem(
                        editingItem!!.copy(
                            name = name,
                            quantity = quantity,
                            totalPriceKurus = priceKurus
                        )
                    )
                    editingItem = null
                }
            )
        }

        // 5. Yeni Kalem Ekleme İletişim Kutusu
        if (isAddingNewItem) {
            EditReceiptItemDialog(
                initialItem = null,
                onDismissRequest = { isAddingNewItem = false },
                onSave = { name, quantity, priceKurus ->
                    viewModel.addItem(name, quantity, priceKurus)
                    isAddingNewItem = false
                }
            )
        }

        // 6. Fiş Resmi Toplamı Düzenleme Kutusu
        if (isEditingTotal) {
            SetDetectedTotalDialog(
                initialTotalKurus = editorState.detectedTotalKurus,
                onDismissRequest = { isEditingTotal = false },
                onSave = { newTotal ->
                    viewModel.setDetectedTotal(newTotal)
                    isEditingTotal = false
                }
            )
        }

        // 7. Toplam Uyuşmazlığı Uyarı Kutusu
        if (showMismatchWarningDialog) {
            AlertDialog(
                onDismissRequest = { showMismatchWarningDialog = false },
                icon = {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(text = "Toplam Tutmuyor!", fontWeight = FontWeight.Bold)
                },
                text = {
                    Text(
                        text = "Fişte yazan resmi toplam (${editorState.formattedDetectedTotal ?: "Belirtilmemiş"}) ile ayrıştırılan kalemlerin toplamı (${editorState.formattedCalculatedTotal}) eşleşmiyor.\n\nYine de devam edip hesabı bölüştürmek istiyor musunuz?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showMismatchWarningDialog = false
                            onConfirmHandoff(viewModel.getConfirmedReceipt())
                        }
                    ) {
                        Text("Yine de Devam Et")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showMismatchWarningDialog = false }) {
                        Text("Düzenlemeye Dön")
                    }
                }
            )
        }

        // 8. Tam Ekran Fiş Görseli İletişim Kutusu
        if (showFullScreenImageDialog && currentImageUri != null) {
            AlertDialog(
                onDismissRequest = { showFullScreenImageDialog = false },
                title = { Text("Orijinal Fiş") },
                text = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = currentImageUri,
                            contentDescription = "Orijinal Fiş Tam Ekran",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showFullScreenImageDialog = false }) {
                        Text("Kapat")
                    }
                }
            )
        }
    }
}

@Composable
private fun TotalValidationBanner(
    isMatched: Boolean,
    detectedTotal: String?,
    calculatedTotal: String,
    difference: String?,
    onEditTotalClick: () -> Unit
) {
    if (detectedTotal != null) {
        if (isMatched) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "✅ Fiş Toplamı Doğrulandı",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Tüm kalemler fiş toplamıyla ($calculatedTotal) eksiksiz eşleşiyor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    IconButton(onClick = onEditTotalClick) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Toplamı Düzenle",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "⚠️ Toplam Tutmuyor ($difference)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "Fişteki: $detectedTotal | Kalemler: $calculatedTotal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    IconButton(onClick = onEditTotalClick) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Toplamı Düzenle",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    } else {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onEditTotalClick() },
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ℹ️ Fiş Toplamı Okunamadı",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Kalemler: $calculatedTotal (Resmi toplamı girmek için dokunun)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun VerificationItemCard(
    item: ReceiptItem,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (item.confidenceWarning) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // Adet Rozeti
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${item.quantity}x",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.quantity > 1) {
                        Text(
                            text = "${item.formattedUnitPrice} / adet",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.confidenceWarning) {
                        Text(
                            text = "⚠️ Şüpheli satır, kontrol edin",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.formattedTotalPrice,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Kalemi Sil",
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}
