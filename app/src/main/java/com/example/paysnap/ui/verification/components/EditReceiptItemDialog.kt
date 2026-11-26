package com.example.paysnap.ui.verification.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.paysnap.ui.theme.tabularNumbers
import com.example.paysnap.domain.editor.PriceInputValidator
import com.example.paysnap.domain.model.ReceiptItem

@Composable
fun EditReceiptItemDialog(
    initialItem: ReceiptItem?,
    onDismissRequest: () -> Unit,
    onSave: (name: String, quantity: Int, priceKurus: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var name by remember { mutableStateOf(initialItem?.name ?: "") }
    var quantity by remember { mutableIntStateOf(initialItem?.quantity ?: 1) }

    // Fiyatı formatlı metin olarak başlat (Örn: "140.50" veya "280.00")
    var priceText by remember {
        val initialLira = initialItem?.let { it.totalPriceKurus / 100.0 }
        mutableStateOf(if (initialLira != null) String.format(java.util.Locale.US, "%.2f", initialLira) else "")
    }

    val priceValidation = remember(priceText) { PriceInputValidator.validate(priceText) }
    val isSaveEnabled = name.trim().isNotBlank() && priceValidation.isValid

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.imePadding(),
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (initialItem != null) "Kalemi Düzenle" else "Yeni Kalem Ekle",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Ürün Adı
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Ürün Adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                // Adet Stepper (1..99)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Adet:",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledIconButton(
                            onClick = { if (quantity > 1) quantity-- },
                            enabled = quantity > 1,
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = "Adet Azalt",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(40.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$quantity",
                                style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        FilledIconButton(
                            onClick = { if (quantity < 99) quantity++ },
                            enabled = quantity < 99,
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Adet Artır",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Fiyat Girişi (Lira cinsinden)
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Toplam Tutar (₺)") },
                    placeholder = { Text("Örn: 280.00 veya -15.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = !priceValidation.isValid && priceText.isNotBlank(),
                    supportingText = {
                        if (!priceValidation.isValid && priceText.isNotBlank()) {
                            Text(
                                text = priceValidation.errorMessage ?: "Geçersiz fiyat",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val kurus = priceValidation.kurus ?: return@Button
                    onSave(name.trim(), quantity, kurus)
                    onDismissRequest()
                },
                enabled = isSaveEnabled,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Kaydet")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismissRequest,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("İptal")
            }
        }
    )
}

