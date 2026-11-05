package com.example.paysnap.ui.verification

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
    viewModel: ReceiptVerificationViewModel = viewModel()
) {
    LaunchedEffect(initialReceipt, imageUriString) {
        viewModel.initialize(initialReceipt, imageUriString)
    }

    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val currentImageUri by viewModel.imageUriString.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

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
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Masaya Bölüştür (Geliştirici B)",
                            style = MaterialTheme.typography.titleMedium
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 18.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // 1. Üç Durumlu Canlı Sağlama Kartı (Total Banner)
            TotalValidationBanner(
                isMatched = editorState.isTotalMatched,
                detectedTotal = editorState.formattedDetectedTotal,
                calculatedTotal = editorState.formattedCalculatedTotal,
                difference = editorState.formattedDifference,
                onEditTotalClick = { isEditingTotal = true }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 2. Fiş Küçük Önizleme Kartı (Tıklanınca büyütür)
            if (currentImageUri != null) {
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
                Spacer(modifier = Modifier.height(12.dp))
            }

            // 3. Kalem Listesi Başlığı ve "+ Yeni Kalem Ekle" butonu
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

            Spacer(modifier = Modifier.height(6.dp))

            // 4. Kalemler Listesi (LazyColumn, key = id)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(editorState.items, key = { it.id }) { item ->
                    VerificationItemCard(
                        item = item,
                        onClick = { editingItem = item },
                        onDelete = {
                            viewModel.deleteItem(item.id)
                            coroutineScope.launch {
                                val result = snackbarHostState.showSnackbar(
                                    message = "${item.name} silindi",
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

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    // Kalem Düzenleme Dialog'u
    if (editingItem != null) {
        EditReceiptItemDialog(
            initialItem = editingItem,
            onDismissRequest = { editingItem = null },
            onSave = { name, quantity, priceKurus ->
                editingItem?.let { current ->
                    viewModel.updateItem(
                        current.copy(
                            name = name,
                            quantity = quantity,
                            totalPriceKurus = priceKurus
                        )
                    )
                }
                editingItem = null
            }
        )
    }

    // Yeni Kalem Ekleme Dialog'u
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

    // Fiş Toplamı Düzenleme Dialog'u
    if (isEditingTotal) {
        SetDetectedTotalDialog(
            initialTotalKurus = editorState.detectedTotalKurus,
            onDismissRequest = { isEditingTotal = false },
            onSave = { kurus ->
                viewModel.setDetectedTotal(kurus)
                isEditingTotal = false
            }
        )
    }

    // Toplam Uyuşmazlık Onay Dialog'u (Engelleyici değil, onaylatıcı)
    if (showMismatchWarningDialog) {
        AlertDialog(
            onDismissRequest = { showMismatchWarningDialog = false },
            shape = RoundedCornerShape(18.dp),
            title = {
                Text(
                    text = "Toplam Eşleşmiyor",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Fişteki resmi toplam (${editorState.formattedDetectedTotal ?: "Okunamadı"}) ile kalemlerin toplamı (${editorState.formattedCalculatedTotal}) uyuşmuyor (${editorState.formattedDifference ?: ""}).\n\nYine de masaya bölüştürmek istiyor musunuz?",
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
                OutlinedButton(onClick = { showMismatchWarningDialog = false }) {
                    Text("Düzenlemeye Dön")
                }
            }
        )
    }

    // Tam Ekran Görsel Dialog'u
    if (showFullScreenImageDialog && currentImageUri != null) {
        AlertDialog(
            onDismissRequest = { showFullScreenImageDialog = false },
            confirmButton = {
                TextButton(onClick = { showFullScreenImageDialog = false }) {
                    Text("Kapat")
                }
            },
            text = {
                AsyncImage(
                    model = currentImageUri,
                    contentDescription = "Tam Boyutlu Fiş Görseli",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit
                )
            }
        )
    }
}

/**
 * 3 Durumlu Canlı Sağlama Banner'ı:
 * 1. Matched: Yeşil onay.
 * 2. Mismatched: Fark göstergeli uyarı.
 * 3. Null: Fiş toplamı okunamadı bildirimi.
 */
@Composable
private fun TotalValidationBanner(
    isMatched: Boolean,
    detectedTotal: String?,
    calculatedTotal: String,
    difference: String?,
    onEditTotalClick: () -> Unit
) {
    if (isMatched) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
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
                        text = "✅ Fiş %100 Doğrulandı",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Toplam Tutar: $calculatedTotal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                IconButton(onClick = onEditTotalClick) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Toplamı Düzenle",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    } else if (detectedTotal != null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f))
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
                        text = "⚠️ Toplam tutmuyor! (Fark: $difference)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Fiş: $detectedTotal | Kalemler: $calculatedTotal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                IconButton(onClick = onEditTotalClick) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Toplamı Düzenle",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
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
