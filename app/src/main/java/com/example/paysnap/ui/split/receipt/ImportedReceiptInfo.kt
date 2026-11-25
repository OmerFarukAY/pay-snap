package com.example.paysnap.ui.split.receipt

import com.example.paysnap.domain.receiptsplit.ReceiptSplitSnapshot
import com.example.paysnap.domain.receiptsplit.ReceiptTotalWarning
import java.util.Collections

/** Small source observations, not a second copy of the receipt/product list. Warnings are sticky. */
class ImportedReceiptInfo private constructor(
    val deliveryId: String,
    val itemCount: Int,
    val totalKurus: Long,
    val merchantName: String?,
    val detectedTotalKurus: Long?,
    val sourceIsTotalMatched: Boolean,
    warnings: List<ReceiptTotalWarning>,
    confidenceIds: List<String>,
    val restoredDraft: Boolean,
    val discountKurus: Long = 0L,
    val discountLabel: String? = null,
    val grossTotalKurus: Long = Math.addExact(totalKurus, discountKurus)
) {
    val totalWarnings: List<ReceiptTotalWarning> = Collections.unmodifiableList(ArrayList(warnings))
    val confidenceWarningItemIds: List<String> = Collections.unmodifiableList(ArrayList(confidenceIds))

    internal fun saveDraft(): List<String> = buildList {
        add(deliveryId); add(itemCount.toString()); add(totalKurus.toString())
        add(if (merchantName == null) "0" else "1"); if (merchantName != null) add(merchantName)
        add(if (detectedTotalKurus == null) "0" else "1"); if (detectedTotalKurus != null) add(detectedTotalKurus.toString())
        add(sourceIsTotalMatched.toString())
        add(totalWarnings.size.toString()); addAll(totalWarnings.map { it.name })
        add(confidenceWarningItemIds.size.toString()); addAll(confidenceWarningItemIds)
        add(discountKurus.toString())
        add(if (discountLabel == null) "0" else "1"); if (discountLabel != null) add(discountLabel)
        add(grossTotalKurus.toString())
    }

    companion object {
        internal fun from(delivery: ReceiptSplitDelivery): ImportedReceiptInfo {
            requireDeliveryId(delivery.deliveryId)
            val source = delivery.snapshot
            return ImportedReceiptInfo(
                delivery.deliveryId,
                source.lineItems.size,
                source.totalKurus,
                source.merchantName,
                source.detectedTotalKurus,
                source.sourceIsTotalMatched,
                source.totalWarnings,
                source.confidenceWarningItemIds,
                false,
                source.discountKurus,
                source.discountLabel,
                source.grossTotalKurus
            )
        }

        internal fun restoreDraft(tokens: List<String>): ImportedReceiptInfo {
            var cursor = 0
            fun next() = tokens[cursor++]
            fun count() = next().toInt().also { require(it in 0..tokens.size) }
            fun optional(): String? = when (next()) { "0" -> null; "1" -> next(); else -> error("Invalid optional value") }
            val id = next().also(::requireDeliveryId)
            val itemCount = next().toInt().also { require(it > 0) }
            val total = next().toLong().also { require(it >= 0) }
            val merchant = optional()
            val detected = optional()?.toLong()
            val matched = next().toBooleanStrict()
            val warnings = List(count()) { ReceiptTotalWarning.valueOf(next()) }
            val confidence = List(count()) { next() }
            require(warnings.distinct().size == warnings.size && confidence.distinct().size == confidence.size)
            require(confidence.all { it.isNotBlank() && it == it.trim() && it.none(Char::isISOControl) })
            val discountKurus: Long
            val discountLabel: String?
            val grossTotalKurus: Long
            if (cursor < tokens.size) {
                discountKurus = next().toLong().also { require(it >= 0L) }
                discountLabel = optional()?.also {
                    require(it.isNotBlank() && it == it.trim() && it.none(Char::isISOControl))
                }
                grossTotalKurus = next().toLong().also {
                    require(it >= discountKurus && it - discountKurus == total)
                }
            } else {
                discountKurus = 0L
                discountLabel = null
                grossTotalKurus = total
            }
            require(cursor == tokens.size)
            return ImportedReceiptInfo(
                id, itemCount, total, merchant, detected, matched, warnings, confidence, true,
                discountKurus, discountLabel, grossTotalKurus
            )
        }
    }
}

internal fun requireDeliveryId(id: String) {
    require(id.isNotBlank() && id.length <= 160 && id == id.trim() && id.none(Char::isISOControl)) {
        "A delivery ID must be stable, trimmed, 1-160 characters and free of control characters."
    }
}
