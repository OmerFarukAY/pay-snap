package com.omerfarukay.paysnap.features.receipts.domain.calculator

/** One participant's allocated amount, expressed in whole kurus. */
data class PersonShare(
    val participant: SplitParticipant,
    val amountKurus: Long
) {
    init {
        require(amountKurus >= 0L) { "Share amount must not be negative." }
    }
}
