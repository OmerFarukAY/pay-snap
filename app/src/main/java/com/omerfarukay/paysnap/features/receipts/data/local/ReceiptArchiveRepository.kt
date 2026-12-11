package com.omerfarukay.paysnap.features.receipts.data.local

import android.content.Context
import android.net.Uri
import com.omerfarukay.paysnap.features.receipts.data.ai.ReceiptImagePreparer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val saveMutex = Mutex()

    suspend fun saveReceiptArchive(
        record: ArchivedReceiptRecord,
        sourceImageUri: Uri? = null,
    ): Boolean = saveMutex.withLock {
        withContext(Dispatchers.IO) {
            val (header, items) = ReceiptArchiveMapper.toEntities(record)
            val existing = dao.getByExpenseId(record.expenseId)
            if (existing != null) {
                // The file path is storage metadata. Never replace an existing archive with different data.
                return@withContext existing.receipt.copy(imagePath = null) == header.copy(imagePath = null) &&
                    existing.sortedItems == items
            }

            val persistedPath = sourceImageUri?.let { persistReceiptPhoto(record.expenseId, it) }
                ?: record.imagePath
            try {
                dao.upsertReceiptWithItems(header.copy(imagePath = persistedPath), items)
            } catch (cancelled: CancellationException) {
                // The transaction may have committed before cancellation was delivered.
                throw cancelled
            } catch (e: Exception) {
                if (sourceImageUri != null && persistedPath != null) deleteArchiveFileSafely(persistedPath)
                throw e
            }
            cleanupStaleTempCameraFiles()
            true
        }
    }

    fun observeReceiptForExpense(expenseId: String): Flow<ArchivedReceiptRecord?> =
        dao.observeByExpenseId(expenseId).map { joined -> joined?.let(ReceiptArchiveMapper::toDomain) }

    fun observeReceiptsForGroup(groupId: String): Flow<List<ArchivedReceiptRecord>> =
        dao.observeByGroupId(groupId).map { list -> list.map(ReceiptArchiveMapper::toDomain) }

    suspend fun deleteReceiptForExpense(expenseId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getByExpenseId(expenseId)
        dao.deleteByExpenseId(expenseId)
        existing?.receipt?.imagePath?.let { deleteArchiveFileSafely(it) }
    }

    suspend fun deleteReceiptsForGroup(groupId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getByGroupId(groupId)
        dao.deleteByGroupId(groupId)
        existing.forEach { item ->
            item.receipt.imagePath?.let { deleteArchiveFileSafely(it) }
        }
    }

    suspend fun clearAllLocalReceipts() = withContext(Dispatchers.IO) {
        runCatching { dao.deleteAll() }
        runCatching {
            File(context.filesDir, "receipts_archive").takeIf { it.exists() }?.deleteRecursively()
        }
        runCatching {
            File(context.cacheDir, "receipts").takeIf { it.exists() }?.deleteRecursively()
        }
    }

    private fun deleteArchiveFileSafely(path: String) {
        runCatching {
            val archiveRoot = File(context.filesDir, "receipts_archive").canonicalFile
            val target = File(path).canonicalFile
            if (target.path.startsWith(archiveRoot.path + File.separator) && target.exists()) {
                target.delete()
            }
        }
    }

    private suspend fun persistReceiptPhoto(expenseId: String, sourceUri: Uri): String? {
        return runCatching {
            val archiveDir = File(context.filesDir, "receipts_archive").apply { mkdirs() }
            val safeName = expenseId.replace(Regex("[^a-zA-Z0-9_-]"), "")
            val destFile = File(archiveDir, "receipt_${safeName}.jpg")
            // Strip EXIF/GPS metadata and compress down to <=1600px JPEG before storing
            val preparedBytes = ReceiptImagePreparer.prepareImageBytes(context, sourceUri)
            if (preparedBytes != null && preparedBytes.isNotEmpty()) {
                destFile.outputStream().use { output ->
                    output.write(preparedBytes)
                }
            } else {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: return null
            }
            if (destFile.length() > 0L) destFile.absolutePath else null
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
    }

    private fun cleanupStaleTempCameraFiles() {
        runCatching {
            val tempDir = File(context.cacheDir, "receipts")
            if (!tempDir.exists()) return@runCatching
            val cutoffMs = System.currentTimeMillis() - TEMP_FILE_MAX_AGE_MS
            tempDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name != "sample_receipt.jpg" && file.lastModified() < cutoffMs) {
                    file.delete()
                }
            }
        }
    }

    companion object {
        private const val TEMP_FILE_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    }
}
