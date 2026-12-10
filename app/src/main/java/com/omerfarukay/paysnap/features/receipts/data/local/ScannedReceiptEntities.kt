package com.omerfarukay.paysnap.features.receipts.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Room entity archiving a scanned receipt linked 1:1 to a Firestore ExpenseModel via [expenseId].
 * Stores local itemized breakdown, merchant name, adjustments, optional AI insight, and persisted photo path.
 */
@Entity(
    tableName = "scanned_receipts",
    indices = [Index(value = ["groupId"])],
)
data class ScannedReceiptEntity(
    @PrimaryKey
    val expenseId: String,
    val groupId: String,
    val merchantName: String?,
    val currencyCode: String,
    val grossTotalMinor: Long,
    val discountMinor: Long,
    val discountLabel: String?,
    val adjustmentMinor: Long,
    val adjustmentLabel: String?,
    val finalTotalMinor: Long,
    val detectedTotalMinor: Long?,
    val imagePath: String?,
    val aiInsightNote: String?,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "scanned_receipt_items",
    foreignKeys = [
        ForeignKey(
            entity = ScannedReceiptEntity::class,
            parentColumns = ["expenseId"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["expenseId"])],
)
data class ScannedReceiptItemEntity(
    @PrimaryKey
    val id: String,
    val expenseId: String,
    val sortOrder: Int,
    val name: String,
    val quantity: Int,
    val totalMinor: Long,
    val assignedMemberIdsJoined: String,
    val assignedMemberNamesJoined: String,
)

data class ScannedReceiptWithItems(
    @Embedded
    val receipt: ScannedReceiptEntity,
    @Relation(
        parentColumn = "expenseId",
        entityColumn = "expenseId",
    )
    val items: List<ScannedReceiptItemEntity>,
) {
    val sortedItems: List<ScannedReceiptItemEntity>
        get() = items.sortedBy { it.sortOrder }
}

/**
 * Domain-friendly view of an archived receipt + itemized member assignments.
 */
data class ArchivedReceiptRecord(
    val expenseId: String,
    val groupId: String,
    val merchantName: String?,
    val currencyCode: String,
    val grossTotalMinor: Long,
    val discountMinor: Long,
    val discountLabel: String?,
    val adjustmentMinor: Long,
    val adjustmentLabel: String?,
    val finalTotalMinor: Long,
    val detectedTotalMinor: Long?,
    val imagePath: String?,
    val aiInsightNote: String?,
    val createdAtEpochMs: Long,
    val items: List<ArchivedReceiptItem>,
)

data class ArchivedReceiptItem(
    val id: String,
    val name: String,
    val quantity: Int,
    val totalMinor: Long,
    val assignedMemberIds: List<String>,
    val assignedMemberNames: List<String>,
)

internal object ReceiptArchiveMapper {
    private const val DELIMITER = "\u001F"

    fun toEntities(record: ArchivedReceiptRecord): Pair<ScannedReceiptEntity, List<ScannedReceiptItemEntity>> {
        val header = ScannedReceiptEntity(
            expenseId = record.expenseId,
            groupId = record.groupId,
            merchantName = record.merchantName,
            currencyCode = record.currencyCode,
            grossTotalMinor = record.grossTotalMinor,
            discountMinor = record.discountMinor,
            discountLabel = record.discountLabel,
            adjustmentMinor = record.adjustmentMinor,
            adjustmentLabel = record.adjustmentLabel,
            finalTotalMinor = record.finalTotalMinor,
            detectedTotalMinor = record.detectedTotalMinor,
            imagePath = record.imagePath,
            aiInsightNote = record.aiInsightNote,
            createdAtEpochMs = record.createdAtEpochMs,
        )
        val itemEntities = record.items.mapIndexed { index, item ->
            val prefix = "${record.expenseId}_"
            val stableId = if (item.id.startsWith(prefix)) {
                item.id
            } else {
                "${prefix}${item.id}_$index"
            }
            ScannedReceiptItemEntity(
                id = stableId,
                expenseId = record.expenseId,
                sortOrder = index,
                name = item.name,
                quantity = item.quantity,
                totalMinor = item.totalMinor,
                assignedMemberIdsJoined = item.assignedMemberIds
                    .map { it.replace(DELIMITER, "") }
                    .joinToString(DELIMITER),
                assignedMemberNamesJoined = item.assignedMemberNames
                    .map { it.replace(DELIMITER, " ") }
                    .joinToString(DELIMITER),
            )
        }
        return header to itemEntities
    }

    fun toDomain(joined: ScannedReceiptWithItems): ArchivedReceiptRecord {
        val r = joined.receipt
        return ArchivedReceiptRecord(
            expenseId = r.expenseId,
            groupId = r.groupId,
            merchantName = r.merchantName,
            currencyCode = r.currencyCode,
            grossTotalMinor = r.grossTotalMinor,
            discountMinor = r.discountMinor,
            discountLabel = r.discountLabel,
            adjustmentMinor = r.adjustmentMinor,
            adjustmentLabel = r.adjustmentLabel,
            finalTotalMinor = r.finalTotalMinor,
            detectedTotalMinor = r.detectedTotalMinor,
            imagePath = r.imagePath,
            aiInsightNote = r.aiInsightNote,
            createdAtEpochMs = r.createdAtEpochMs,
            items = joined.sortedItems.map { item ->
                ArchivedReceiptItem(
                    id = item.id,
                    name = item.name,
                    quantity = item.quantity,
                    totalMinor = item.totalMinor,
                    assignedMemberIds = item.assignedMemberIdsJoined
                        .takeIf { it.isNotEmpty() }
                        ?.split(DELIMITER)
                        ?: emptyList(),
                    assignedMemberNames = item.assignedMemberNamesJoined
                        .takeIf { it.isNotEmpty() }
                        ?.split(DELIMITER)
                        ?: emptyList(),
                )
            },
        )
    }
}
