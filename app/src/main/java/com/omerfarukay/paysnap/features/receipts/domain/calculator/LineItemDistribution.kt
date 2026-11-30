package com.omerfarukay.paysnap.features.receipts.domain.calculator

/**
 * A calculated line result. Shares follow the state's participant order and include
 * allocated people even when their charge is zero. Unassigned quantity remains meaningful
 * for free products too. Shared/whole-line modes consume all units.
 */
data class LineItemDistribution(
    val lineItemId: String,
    val personShares: List<PersonShare>,
    val unassignedQuantity: Int,
    val unassignedTotalKurus: Long
)
