package com.example.paysnap.data.local.room.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "bill_records", indices = [Index(value = ["createdAtEpochMillis", "id"])])
data class BillRecordEntity(
    @PrimaryKey val id: String,
    val createdAtEpochMillis: Long, val title: String, val type: String, val currency: String,
    val grossKurus: Long, val discountKurus: Long, val tipKurus: Long, val netKurus: Long,
    val discountKind: String, val discountId: String?, val discountValue: Long?, val discountDistribution: String, val discountBase: String,
    val tipKind: String, val tipId: String?, val tipValue: Long?, val tipDistribution: String, val tipBase: String, val tipCalculationBase: String
)

@Entity(tableName = "bill_participants", primaryKeys = ["billId", "participantId"],
    foreignKeys = [ForeignKey(entity = BillRecordEntity::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["billId", "position"], unique = true)])
data class BillParticipantEntity(
    val billId: String, val participantId: String, val position: Int, val displayName: String,
    val grossKurus: Long, val discountKurus: Long, val tipKurus: Long, val netKurus: Long
)

@Entity(tableName = "bill_items", primaryKeys = ["billId", "itemId"],
    foreignKeys = [ForeignKey(entity = BillRecordEntity::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["billId", "position"], unique = true)])
data class BillItemEntity(
    val billId: String, val itemId: String, val position: Int, val name: String,
    val quantity: Int, val lineTotalKurus: Long, val allocationMode: String
)

@Entity(tableName = "bill_item_shares", primaryKeys = ["billId", "itemId", "participantId"],
    foreignKeys = [
        ForeignKey(entity = BillItemEntity::class, parentColumns = ["billId", "itemId"], childColumns = ["billId", "itemId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = BillParticipantEntity::class, parentColumns = ["billId", "participantId"], childColumns = ["billId", "participantId"], onDelete = ForeignKey.CASCADE)
    ], indices = [Index(value = ["billId", "itemId", "position"], unique = true), Index(value = ["billId", "participantId"])])
data class BillItemShareEntity(
    val billId: String, val itemId: String, val participantId: String, val position: Int, val grossKurus: Long, val quantity: Int?
)
