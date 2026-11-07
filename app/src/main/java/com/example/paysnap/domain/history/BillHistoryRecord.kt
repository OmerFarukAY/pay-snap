package com.example.paysnap.domain.history

import com.example.paysnap.domain.calculator.*
import java.util.Collections

enum class BillHistoryType { EQUAL, ITEM_BASED }
enum class HistoryAllocationMode { WHOLE, SHARED, QUANTITIES }

internal fun historyText(value: String) {
    require(value.isNotBlank() && value == value.trim() && value.none { it.isISOControl() }) { "Invalid history text/ID." }
}

/** Stored amounts, never recalculated from today's directory or future rounding policies. */
data class HistoryAmounts(val grossKurus: Long, val discountKurus: Long, val tipKurus: Long, val netKurus: Long) {
    init {
        require(grossKurus >= 0 && discountKurus >= 0 && tipKurus >= 0 && netKurus >= 0)
        require(discountKurus <= grossKurus)
        require(Math.addExact(grossKurus - discountKurus, tipKurus) == netKurus) { "Inconsistent financial amounts." }
    }
}

data class BillHistoryPerson(val id: String, val displayName: String) {
    init { historyText(id); historyText(displayName) }
}

data class HistoryParticipant(val person: BillHistoryPerson, val amounts: HistoryAmounts)

/** Quantity is absent for shared consumption; inventing fractional per-person counts is forbidden. */
data class HistoryItemShare(val participantId: String, val grossKurus: Long, val quantity: Int?) {
    init { historyText(participantId); require(grossKurus >= 0); require(quantity == null || quantity > 0) }
}

class HistoryItem internal constructor(
    val id: String, val name: String, val quantity: Int, val lineTotalKurus: Long,
    val mode: HistoryAllocationMode, shares: List<HistoryItemShare>
) {
    val shares: List<HistoryItemShare> = Collections.unmodifiableList(ArrayList(shares))
    init {
        historyText(id); historyText(name)
        require(quantity > 0 && lineTotalKurus >= 0)
        require(this.shares.isNotEmpty() && this.shares.map { it.participantId }.distinct().size == this.shares.size)
        require(this.shares.fold(0L) { sum, share -> Math.addExact(sum, share.grossKurus) } == lineTotalKurus)
        when (mode) {
            HistoryAllocationMode.WHOLE -> require(this.shares.size == 1 && this.shares.single().quantity == quantity)
            HistoryAllocationMode.SHARED -> require(this.shares.all { it.quantity == null })
            HistoryAllocationMode.QUANTITIES -> require(this.shares.fold(0L) { sum, share ->
                Math.addExact(sum, requireNotNull(share.quantity).toLong())
            } == quantity.toLong()) { "Incomplete or excessive quantity allocation." }
        }
    }
}

/** Complete immutable historical snapshot. There is deliberately no FK/domain lookup to live people. */
class BillHistoryRecord internal constructor(
    val id: String, val createdAtEpochMillis: Long, val title: String, val type: BillHistoryType,
    val currency: String, val totals: HistoryAmounts, participants: List<HistoryParticipant>, items: List<HistoryItem>,
    val discountPolicy: DiscountPolicy, val tipPolicy: TipPolicy
) {
    val participants: List<HistoryParticipant> = Collections.unmodifiableList(ArrayList(participants))
    val items: List<HistoryItem> = Collections.unmodifiableList(ArrayList(items))
    init {
        historyText(id); historyText(title)
        require(createdAtEpochMillis >= 0 && title.length <= 160 && currency == "TRY")
        val ids = this.participants.map { it.person.id }
        require(ids.isNotEmpty() && ids.distinct().size == ids.size) { "Duplicate or empty participants." }
        fun sum(value: (HistoryAmounts) -> Long) = this.participants.fold(0L) { acc, participant -> Math.addExact(acc, value(participant.amounts)) }
        require(sum { it.grossKurus } == totals.grossKurus && sum { it.discountKurus } == totals.discountKurus &&
            sum { it.tipKurus } == totals.tipKurus && sum { it.netKurus } == totals.netKurus) { "Person/global totals differ." }
        require(discountPolicy.adjustment == null || discountPolicy.adjustment.id != tipPolicy.adjustment?.id)
        fun validatePolicy(adjustment: BillAdjustment?, applied: Long, discount: Boolean) {
            when (adjustment) {
                null -> require(applied == 0L)
                is BillAdjustment.Fixed -> require(adjustment.amountKurus == applied)
                is BillAdjustment.Percentage -> if (discount) require(adjustment.basisPoints <= 10_000)
            }
        }
        validatePolicy(discountPolicy.adjustment, totals.discountKurus, true)
        validatePolicy(tipPolicy.adjustment, totals.tipKurus, false)
        require(this.items.map { it.id }.distinct().size == this.items.size) { "Duplicate product IDs." }
        when (type) {
            BillHistoryType.EQUAL -> require(this.items.isEmpty())
            BillHistoryType.ITEM_BASED -> {
                require(this.items.isNotEmpty())
                require(this.items.fold(0L) { acc, item -> Math.addExact(acc, item.lineTotalKurus) } == totals.grossKurus)
                val grossByPerson = ids.associateWith { 0L }.toMutableMap()
                this.items.forEach { item ->
                    val owners = item.shares.map { it.participantId }
                    require(owners.all { it in grossByPerson }) { "Unknown product owner." }
                    require(owners == ids.filter { it in owners }) { "Product owner order differs from participant order." }
                    item.shares.forEach { grossByPerson[it.participantId] = Math.addExact(grossByPerson.getValue(it.participantId), it.grossKurus) }
                }
                require(this.participants.all { grossByPerson[it.person.id] == it.amounts.grossKurus }) { "Product/person totals differ." }
            }
        }
    }
}
