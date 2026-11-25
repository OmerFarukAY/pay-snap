package com.example.paysnap.ui.verification.components

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paysnap.ui.theme.paySnapColors

@Composable
fun AiConsentDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.CloudUpload,
                contentDescription = null,
                tint = MaterialTheme.paySnapColors.aiAccent
            )
        },
        title = {
            Text(
                text = "Bulut Yapay Zeka İzni",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "Fiş görseli ve yerel OCR metni, silik veya hatalı okunan kalemleri akıllı onarmak amacıyla Google Gemini bulut servisine gönderilecektir.\n\nBu işlem tamamen isteğe bağlıdır. Reddederseniz hiçbir veri cihazınızdan dışarı çıkmaz ve PaySnap yerel algoritmasıyla çalışmaya devam eder.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Onayla ve Devam Et")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Vazgeç")
            }
        }
    )
}

