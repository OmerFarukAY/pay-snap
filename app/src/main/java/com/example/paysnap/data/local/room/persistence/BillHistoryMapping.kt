package com.example.paysnap.data.local.room.persistence

import com.example.paysnap.data.local.room.entity.*
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.history.*

private fun BillAdjustment?.columns(): Triple<String, String?, Long?> = when (this) {
    null -> Triple("NONE", null, null)
    is BillAdjustment.Fixed -> Triple("FIXED", id, amountKurus)
    is BillAdjustment.Percentage -> Triple("PERCENTAGE", id, basisPoints.toLong())
}

internal fun BillHistoryRecord.headerEntity(): BillRecordEntity {
    val d = discountPolicy.adjustment.columns()
    val t = tipPolicy.adjustment.columns()
    return BillRecordEntity(id, createdAtEpochMillis, title, type.name, currency,
        totals.grossKurus, totals.discountKurus, totals.tipKurus, totals.netKurus,
        d.first, d.second, d.third, discountPolicy.distribution.name, discountPolicy.base.name,
        t.first, t.second, t.third, tipPolicy.distribution.name, tipPolicy.base.name, tipPolicy.calculationBase.name)
}

internal fun BillHistoryRecord.participantEntities() = participants.mapIndexed { index, row ->
    BillParticipantEntity(id, row.person.id, index, row.person.displayName, row.amounts.grossKurus,
        row.amounts.discountKurus, row.amounts.tipKurus, row.amounts.netKurus)
}
internal fun BillHistoryRecord.itemEntities() = items.mapIndexed { index, item ->
    BillItemEntity(id, item.id, index, item.name, item.quantity, item.lineTotalKurus, item.mode.name)
}
internal fun BillHistoryRecord.shareEntities() = items.flatMap { item -> item.shares.mapIndexed { index, row ->
    BillItemShareEntity(id, item.id, row.participantId, index, row.grossKurus, row.quantity)
} }

private fun adjustment(kind: String, id: String?, value: Long?): BillAdjustment? = when (kind) {
    "NONE" -> { require(id == null && value == null); null }
    "FIXED" -> BillAdjustment.Fixed(requireNotNull(id), requireNotNull(value))
    "PERCENTAGE" -> BillAdjustment.Percentage(requireNotNull(id), Math.toIntExact(requireNotNull(value)))
    else -> throw IllegalArgumentException("Unknown stored adjustment kind.")
}

/** Restores stored values verbatim, checking invariants without reading/recalculating live people. */
internal fun restoreBillHistory(header: BillRecordEntity, people: List<BillParticipantEntity>,
                                items: List<BillItemEntity>, shares: List<BillItemShareEntity>): BillHistoryRecord {
    require(people.all { it.billId == header.id } && items.all { it.billId == header.id } && shares.all { it.billId == header.id })
    require(people.map { it.position } == people.indices.toList() && items.map { it.position } == items.indices.toList())
    val personIds = people.map { it.participantId }.toSet()
    val itemIds = items.map { it.itemId }.toSet()
    require(shares.all { it.participantId in personIds && it.itemId in itemIds }) { "Orphan stored allocation." }
    val sharesByItem = shares.groupBy { it.itemId }
    val productSnapshots = items.map { item ->
        val allocated = sharesByItem[item.itemId].orEmpty()
        require(allocated.map { it.position } == allocated.indices.toList())
        HistoryItem(item.itemId, item.name, item.quantity, item.lineTotalKurus, HistoryAllocationMode.valueOf(item.allocationMode),
            allocated.map { HistoryItemShare(it.participantId, it.grossKurus, it.quantity) })
    }
    return BillHistoryRecord(header.id, header.createdAtEpochMillis, header.title, BillHistoryType.valueOf(header.type), header.currency,
        HistoryAmounts(header.grossKurus, header.discountKurus, header.tipKurus, header.netKurus),
        people.map { HistoryParticipant(BillHistoryPerson(it.participantId, it.displayName),
            HistoryAmounts(it.grossKurus, it.discountKurus, it.tipKurus, it.netKurus)) }, productSnapshots,
        DiscountPolicy(adjustment(header.discountKind, header.discountId, header.discountValue),
            AdjustmentDistribution.valueOf(header.discountDistribution), AdjustmentBase.valueOf(header.discountBase)),
        TipPolicy(adjustment(header.tipKind, header.tipId, header.tipValue),
            AdjustmentDistribution.valueOf(header.tipDistribution), AdjustmentBase.valueOf(header.tipBase),
            TipCalculationBase.valueOf(header.tipCalculationBase)))
}
