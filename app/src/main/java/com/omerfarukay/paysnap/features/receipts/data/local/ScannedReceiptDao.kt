package com.omerfarukay.paysnap.features.receipts.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScannedReceiptDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReceipt(receipt: ScannedReceiptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ScannedReceiptItemEntity>)

    @Query("DELETE FROM scanned_receipt_items WHERE expenseId = :expenseId")
    suspend fun deleteItemsByExpenseId(expenseId: String)

    @Transaction
    suspend fun upsertReceiptWithItems(
        receipt: ScannedReceiptEntity,
        items: List<ScannedReceiptItemEntity>,
    ) {
        insertReceipt(receipt)
        deleteItemsByExpenseId(receipt.expenseId)
        if (items.isNotEmpty()) {
            insertItems(items)
        }
    }

    @Transaction
    @Query("SELECT * FROM scanned_receipts WHERE expenseId = :expenseId LIMIT 1")
    fun observeByExpenseId(expenseId: String): Flow<ScannedReceiptWithItems?>

    @Transaction
    @Query("SELECT * FROM scanned_receipts WHERE expenseId = :expenseId LIMIT 1")
    suspend fun getByExpenseId(expenseId: String): ScannedReceiptWithItems?

    @Transaction
    @Query("SELECT * FROM scanned_receipts WHERE groupId = :groupId ORDER BY createdAtEpochMs DESC")
    fun observeByGroupId(groupId: String): Flow<List<ScannedReceiptWithItems>>

    @Transaction
    @Query("SELECT * FROM scanned_receipts WHERE groupId = :groupId")
    suspend fun getByGroupId(groupId: String): List<ScannedReceiptWithItems>

    @Query("DELETE FROM scanned_receipts WHERE expenseId = :expenseId")
    suspend fun deleteByExpenseId(expenseId: String)

    @Query("DELETE FROM scanned_receipts WHERE groupId = :groupId")
    suspend fun deleteByGroupId(groupId: String)

    @Query("DELETE FROM scanned_receipts")
    suspend fun deleteAll()
}
