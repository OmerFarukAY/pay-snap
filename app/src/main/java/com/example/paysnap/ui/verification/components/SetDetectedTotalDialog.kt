package com.example.paysnap.ui.verification.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.editor.PriceInputValidator

@Composable
fun SetDetectedTotalDialog(
    initialTotalKurus: Long?,
    onDismissRequest: () -> Unit,
    onSave: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    var totalText by remember {
        val initialLira = initialTotalKurus?.let { it / 100.0 }
        mutableStateOf(if (initialLira != null) String.format(java.util.Locale.US, "%.2f", initialLira) else "")
    }

    val priceValidation = remember(totalText) { PriceInputValidator.validate(totalText) }
    val isSaveEnabled = priceValidation.isValid || totalText.isBlank()

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.imePadding(),
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Resmi Fiş Toplamı",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Kağıt fişin en altında yazan resmi genel toplam tutarını girin:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = totalText,
                    onValueChange = { totalText = it },
                    label = { Text("Fiş Toplamı (₺)") },
                    placeholder = { Text("Örn: 540.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = !priceValidation.isValid && totalText.isNotBlank(),
                    supportingText = {
                        if (!priceValidation.isValid && totalText.isNotBlank()) {
                            Text(
                                text = priceValidation.errorMessage ?: "Geçersiz tutar",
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
                    val kurus = if (totalText.isBlank()) null else priceValidation.kurus
                    onSave(kurus)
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

