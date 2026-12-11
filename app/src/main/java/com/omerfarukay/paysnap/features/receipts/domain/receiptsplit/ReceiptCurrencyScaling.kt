package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitLineItem

internal class ReceiptAmountsInCurrency(
    val currency: Currency,
    // SplitLineItem keeps its legacy field name, but each amount is in currency minor units here.
    val lineItems: List<SplitLineItem>,
    val grossMinor: Long,
    val discountMinor: Long,
    val detectedTotalMinor: Long?,
    val discountLabel: String?,
) {
    val totalMinor: Long get() = grossMinor - discountMinor
}

/**
 * The source snapshot stores nominal amounts with two decimal places and carries no currency code.
 * The user-selected currency supplies the denomination and its minor-unit scale. No exchange rate
 * is applied. Every line, the receipt discount and the optional detected total must fit exactly.
 */
internal fun scaleSnapshotForCurrency(snapshot: ReceiptSplitSnapshot, currency: Currency): ReceiptAmountsInCurrency {
    val items = snapshot.lineItems.map { line ->
        line.copy(totalPriceKurus = scaleKurusToCurrencyMinor(line.totalPriceKurus, currency))
    }
    val gross = items.fold(0L) { total, line -> Math.addExact(total, line.totalPriceKurus) }
    val discount = scaleKurusToCurrencyMinor(snapshot.discountKurus, currency)
    val detected = snapshot.detectedTotalKurus?.let {
        require(it >= 0L) { "Detected receipt total must not be negative." }
        scaleKurusToCurrencyMinor(it, currency)
    }
    return ReceiptAmountsInCurrency(currency, items, gross, discount, detected, snapshot.discountLabel)
}

internal fun scaleKurusToCurrencyMinor(amount: Long, currency: Currency): Long {
    require(currency.minorUnitDigits in 0..18) { "Unsupported currency scale." }
    val scaleDifference = currency.minorUnitDigits - 2
    var factor = 1L
    repeat(kotlin.math.abs(scaleDifference)) { factor *= 10L }
    if (scaleDifference >= 0) return Math.multiplyExact(amount, factor)
    if (amount % factor != 0L) throw ArithmeticException("Receipt amount cannot be represented in ${currency.code}.")
    return amount / factor
}

/** Parses an optional tip without dropping fractional digits after a currency change. */
internal fun parseReceiptTipMinor(input: String, currency: Currency): Long? {
    val text = input.trim().replace(',', '.')
    if (text.isEmpty()) return 0L
    val fraction = text.substringAfter('.', "").trimEnd('0')
    if (fraction.length > currency.minorUnitDigits) return null
    val major = text.substringBefore('.')
    val exact = if (fraction.isEmpty()) major else "$major.$fraction"
    return currency.parseToMinor(exact)
}
