package com.example.paysnap.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.paysnap.data.local.room.entity.*

/** Low-level rows. Complete history reads/writes must use BillHistoryStore's transaction boundary. */
@Dao
interface BillHistoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertRecord(record: BillRecordEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertParticipants(rows: List<BillParticipantEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertItems(rows: List<BillItemEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertShares(rows: List<BillItemShareEntity>)
    @Query("SELECT * FROM bill_records WHERE id = :id") suspend fun record(id: String): BillRecordEntity?
    @Query("SELECT * FROM bill_records ORDER BY createdAtEpochMillis DESC, id COLLATE BINARY DESC LIMIT :limit OFFSET :offset")
    suspend fun recent(limit: Int, offset: Int): List<BillRecordEntity>
    @Query("""SELECT * FROM bill_records
        WHERE createdAtEpochMillis < :time OR (createdAtEpochMillis = :time AND id COLLATE BINARY < :id)
        ORDER BY createdAtEpochMillis DESC, id COLLATE BINARY DESC LIMIT :limit""")
    suspend fun recentBefore(limit: Int, time: Long, id: String): List<BillRecordEntity>
    @Query("SELECT * FROM bill_participants WHERE billId IN (:ids) ORDER BY billId, position")
    suspend fun participants(ids: List<String>): List<BillParticipantEntity>
    @Query("SELECT * FROM bill_items WHERE billId IN (:ids) ORDER BY billId, position")
    suspend fun items(ids: List<String>): List<BillItemEntity>
    @Query("SELECT * FROM bill_item_shares WHERE billId IN (:ids) ORDER BY billId, itemId, position")
    suspend fun shares(ids: List<String>): List<BillItemShareEntity>
    @Query("DELETE FROM bill_records WHERE id = :id") suspend fun delete(id: String): Int
}
