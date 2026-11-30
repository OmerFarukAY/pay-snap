package com.omerfarukay.paysnap.features.receipts.presentation

import android.net.Uri
import androidx.lifecycle.ViewModel
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import com.omerfarukay.paysnap.features.receipts.data.local.ReceiptArchiveRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

@HiltViewModel
class ReceiptArchiveViewModel @Inject constructor(
    private val repository: ReceiptArchiveRepository,
) : ViewModel() {

    fun observeReceiptForExpense(expenseId: String): Flow<ArchivedReceiptRecord?> =
        repository.observeReceiptForExpense(expenseId)

    suspend fun saveReceiptArchive(
        record: ArchivedReceiptRecord,
        sourceImageUri: Uri? = null,
    ) {
        repository.saveReceiptArchive(record, sourceImageUri)
    }

    suspend fun deleteReceiptForExpense(expenseId: String) {
        repository.deleteReceiptForExpense(expenseId)
    }
}
