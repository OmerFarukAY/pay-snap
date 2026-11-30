package com.omerfarukay.paysnap.features.receipts.data.local

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local Room-backed archive of scanned receipts tied to Firestore expenses by [expenseId].
 */
@Singleton
class ReceiptArchiveRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ScannedReceiptDao,
) {
    suspend fun saveReceiptArchive(
        record: ArchivedReceiptRecord,
        sourceImageUri: Uri? = null,
    ) = withContext(Dispatchers.IO) {
        val persistedPath = sourceImageUri?.let { persistReceiptPhoto(record.expenseId, it) }
            ?: record.imagePath
        val finalRecord = record.copy(imagePath = persistedPath)
        val (header, items) = ReceiptArchiveMapper.toEntities(finalRecord)
        dao.upsertReceiptWithItems(header, items)
    }

    fun observeReceiptForExpense(expenseId: String): Flow<ArchivedReceiptRecord?> =
        dao.observeByExpenseId(expenseId).map { joined -> joined?.let(ReceiptArchiveMapper::toDomain) }

    fun observeReceiptsForGroup(groupId: String): Flow<List<ArchivedReceiptRecord>> =
        dao.observeByGroupId(groupId).map { list -> list.map(ReceiptArchiveMapper::toDomain) }

    suspend fun deleteReceiptForExpense(expenseId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getByExpenseId(expenseId)
        existing?.receipt?.imagePath?.let { path ->
            runCatching { File(path).takeIf { it.exists() }?.delete() }
        }
        dao.deleteByExpenseId(expenseId)
    }

    private fun persistReceiptPhoto(expenseId: String, sourceUri: Uri): String? {
        return runCatching {
            val archiveDir = File(context.filesDir, "receipts_archive").apply { mkdirs() }
            val safeName = expenseId.replace(Regex("[^a-zA-Z0-9_-]"), "")
            val destFile = File(archiveDir, "receipt_${safeName}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (destFile.length() > 0L) destFile.absolutePath else null
        }.getOrNull()
    }
}
