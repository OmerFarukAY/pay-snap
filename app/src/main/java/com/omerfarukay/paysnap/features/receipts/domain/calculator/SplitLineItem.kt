package com.omerfarukay.paysnap.features.receipts.domain.calculator

/** A whole product line. Its caller-supplied stable ID, not its name, identifies it. */
data class SplitLineItem @JvmOverloads constructor(
    val id: String,
    val name: String,
    val totalPriceKurus: Long,
    val quantity: Int = 1
) {
    init {
        require(id.isNotBlank()) { "Line item ID must not be blank." }
        require(name.isNotBlank()) { "Line item name must not be blank." }
        require(quantity > 0) { "Line item quantity must be positive." }
        require(totalPriceKurus >= 0L) {
            "Negative product amounts are not supported. Discounts require separate handling."
        }
    }
}
