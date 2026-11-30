package com.omerfarukay.paysnap.features.receipts.domain.calculator

/**
 * A validated snapshot of line allocations. IDs are case-sensitive and never normalized.
 * The legacy assignments argument represents whole-line assignments only. A line cannot
 * appear in both constructor maps. Use allocations to persist all distribution modes.
 * Empty product and participant lists are valid; every assignment must reference both.
 *
 * Input collections are copied and collection getters return detached copies so callers
 * cannot mutate this state. Item and participant order are preserved.
 * Totals refer only to these product lines, not to an external receipt's detected total.
 *
 * @throws IllegalArgumentException for duplicate IDs or unknown assignment references.
 * @throws ArithmeticException if the product total exceeds [Long.MAX_VALUE]. No state
 * is returned in that case; amounts are never wrapped, clamped or dropped.
 */
class ItemAssignmentState @JvmOverloads constructor(
    participants: List<SplitParticipant>,
    lineItems: List<SplitLineItem>,
    assignments: Map<String, String> = emptyMap(),
    allocations: Map<String, ItemAllocation> = emptyMap()
) {
    private val participantSnapshot = participants.toList()
    private val lineItemSnapshot = lineItems.toList()
    private val allocationSnapshot: Map<String, ItemAllocation>
    private val shareSnapshot: List<PersonShare>
    private val distributionSnapshot: List<LineItemDistribution>

    val participants: List<SplitParticipant>
        get() = participantSnapshot.toList()

    val lineItems: List<SplitLineItem>
        get() = lineItemSnapshot.toList()

    /** Compatibility view: whole-line assignments only; shared/quantity modes use allocations. */
    val assignments: Map<String, String>
        get() = allocationSnapshot.mapNotNull { (id, allocation) ->
            (allocation as? ItemAllocation.Whole)?.let { id to it.participantId }
        }.toMap()

    val allocations: Map<String, ItemAllocation>
        get() = allocationSnapshot.mapValues { it.value.detachedCopy() }

    val lineDistributions: List<LineItemDistribution>
        get() = distributionSnapshot.map { it.copy(personShares = it.personShares.toList()) }

    /** Includes participants with zero assigned amount, in the original order. */
    val personShares: List<PersonShare>
        get() = shareSnapshot.toList()

    val unassignedItems: List<SplitLineItem>
        get() = lineItemSnapshot.filterIndexed { index, _ ->
            distributionSnapshot[index].unassignedQuantity > 0
        }

    val totalKurus: Long
    val assignedTotalKurus: Long
    val unassignedTotalKurus: Long

    init {
        val participantIds = participantSnapshot.map { it.id }.toSet()
        require(participantIds.size == participantSnapshot.size) { "Participant IDs must be unique." }
        val lineItemIds = lineItemSnapshot.map { it.id }.toSet()
        require(lineItemIds.size == lineItemSnapshot.size) { "Line item IDs must be unique." }

        require(assignments.keys.none { it in allocations }) { "A line cannot have two allocation modes." }
        val combined = assignments.mapValues { ItemAllocation.Whole(it.value) } +
            allocations.mapValues { it.value.detachedCopy() }
        for (lineItemId in combined.keys) {
            require(lineItemId in lineItemIds) { "Unknown line item ID." }
        }
        allocationSnapshot = combined.mapValues { (_, allocation) ->
            when (allocation) {
                is ItemAllocation.Whole -> {
                    require(allocation.participantId in participantIds) { "Unknown participant ID." }
                    allocation
                }
                is ItemAllocation.Shared -> {
                    val ids = allocation.participantIds
                    require(ids.isNotEmpty()) { "Shared allocation requires participants." }
                    require(ids.size == ids.toSet().size) { "Shared participant IDs must be unique." }
                    require(ids.all { it in participantIds }) { "Unknown participant ID." }
                    val selectedIds = ids.toSet()
                    ItemAllocation.Shared(participantSnapshot.filter { it.id in selectedIds }.map { it.id })
                }
                is ItemAllocation.Quantities -> {
                    val counts = allocation.quantitiesByParticipant
                    require(counts.isNotEmpty()) { "Quantity allocation requires participants." }
                    require(counts.keys.all { it in participantIds }) { "Unknown participant ID." }
                    require(counts.values.all { it > 0 }) { "Assigned quantities must be positive." }
                    ItemAllocation.Quantities(participantSnapshot.mapNotNull { person ->
                        counts[person.id]?.let { person.id to it }
                    }.toMap())
                }
            }
        }

        val participantTotals = participantSnapshot.associate { it.id to 0L }.toMutableMap()
        val distributions = mutableListOf<LineItemDistribution>()
        var total = 0L
        var unassigned = 0L
        for (item in lineItemSnapshot) {
            total = Math.addExact(total, item.totalPriceKurus)
            val distribution = distribute(item, allocationSnapshot[item.id])
            distributions.add(distribution)
            unassigned = Math.addExact(unassigned, distribution.unassignedTotalKurus)
            for (share in distribution.personShares) {
                val id = share.participant.id
                participantTotals[id] = Math.addExact(
                    participantTotals.getValue(id), share.amountKurus
                )
            }
        }

        totalKurus = total
        unassignedTotalKurus = unassigned
        assignedTotalKurus = total - unassigned
        distributionSnapshot = distributions
        shareSnapshot = participantSnapshot.map { participant ->
            PersonShare(participant, participantTotals.getValue(participant.id))
        }
    }

    private fun distribute(item: SplitLineItem, allocation: ItemAllocation?): LineItemDistribution {
        if (allocation == null) {
            return LineItemDistribution(item.id, emptyList(), item.quantity, item.totalPriceKurus)
        }
        if (allocation !is ItemAllocation.Quantities) {
            val ids = when (allocation) {
                is ItemAllocation.Whole -> setOf(allocation.participantId)
                is ItemAllocation.Shared -> allocation.participantIds.toSet()
                else -> error("Unexpected allocation mode.")
            }
            val people = participantSnapshot.filter { it.id in ids }
            return LineItemDistribution(
                item.id, BillSplitCalculator.splitEqually(item.totalPriceKurus, people), 0, 0L
            )
        }

        var remaining = item.quantity
        var consumed = 0L
        val shares = mutableListOf<PersonShare>()
        for (person in participantSnapshot) {
            val count = allocation.quantitiesByParticipant[person.id] ?: continue
            require(count <= remaining) { "Assigned quantity exceeds the product quantity." }
            shares.add(PersonShare(person, unitRangeAmount(item, consumed, count)))
            remaining -= count
            consumed += count.toLong()
        }
        return LineItemDistribution(item.id, shares, remaining, unitRangeAmount(item, consumed, remaining))
    }

    /**
     * Canonical virtual units: participant groups in state order, then unassigned units.
     * The first total % quantity units cost base + 1, the others cost base. No per-unit
     * list is created. Recomputing from counts makes amounts independent of edit order.
     * Changing counts can move the extra kurus between owners under this explicit rule.
     */
    private fun unitRangeAmount(item: SplitLineItem, start: Long, count: Int): Long {
        val base = item.totalPriceKurus / item.quantity.toLong()
        val remainder = item.totalPriceKurus % item.quantity.toLong()
        val extra = minOf(count.toLong(), (remainder - start).coerceAtLeast(0L))
        return Math.addExact(Math.multiplyExact(base, count.toLong()), extra)
    }
}
