package com.omerfarukay.paysnap.features.receipts.domain.calculator

/** One explicitly identified adjustment. 100 basis points = 1%; 10_000 = 100%. */
sealed interface BillAdjustment {
    val id: String

    data class Fixed(override val id: String, val amountKurus: Long) : BillAdjustment {
        init {
            require(id.isNotBlank()) { "Adjustment ID must not be blank." }
            require(amountKurus >= 0L) { "Adjustment amount must not be negative." }
        }
    }

    data class Percentage(override val id: String, val basisPoints: Int) : BillAdjustment {
        init {
            require(id.isNotBlank()) { "Adjustment ID must not be blank." }
            require(basisPoints >= 0) { "Basis points must not be negative." }
        }
    }
}
