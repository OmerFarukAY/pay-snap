package com.omerfarukay.paysnap.features.receipts.domain.calculator

/**
 * Mutually exclusive distribution modes for one product line.
 * ItemAssignmentState validates and defensively copies nested collections.
 */
sealed interface ItemAllocation {
    data class Whole(val participantId: String) : ItemAllocation

    /** Consumes the whole line, regardless of its quantity; each person pays an equal share. */
    data class Shared(val participantIds: List<String>) : ItemAllocation

    /** Positive whole-unit counts; their sum may be less than the line's quantity. */
    data class Quantities(val quantitiesByParticipant: Map<String, Int>) : ItemAllocation
}

internal fun ItemAllocation.detachedCopy(): ItemAllocation = when (this) {
    is ItemAllocation.Whole -> copy()
    is ItemAllocation.Shared -> copy(participantIds = participantIds.toList())
    is ItemAllocation.Quantities -> copy(quantitiesByParticipant = quantitiesByParticipant.toMap())
}
