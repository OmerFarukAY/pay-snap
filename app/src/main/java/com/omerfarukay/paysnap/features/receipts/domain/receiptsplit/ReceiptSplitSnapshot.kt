package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentState
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitLineItem
import java.util.Collections

/** Receipt-total observations only; none of these modifies money or rejects A's approval. */
enum class ReceiptTotalWarning {
    MISSING_DETECTED_TOTAL,
    DETECTED_TOTAL_MISMATCH,
    INCONSISTENT_MATCH_FLAG
}

/** Validated B import data. Obtain it through [ConfirmedReceiptSplitAdapter.adapt]. */
class ReceiptSplitSnapshot internal constructor(
    lineItems: List<SplitLineItem>,
    val totalKurus: Long,
    val detectedTotalKurus: Long?,
    val sourceIsTotalMatched: Boolean,
    confidenceWarningItemIds: List<String>,
    totalWarnings: List<ReceiptTotalWarning>,
    val merchantName: String?,
    val aiInsightNote: String?,
    val discountKurus: Long = 0L,
    val discountLabel: String? = null,
    val grossTotalKurus: Long = Math.addExact(totalKurus, discountKurus)
) {
    // SplitLineItem contains immutable scalar fields; neither list is backed by source data.
    val lineItems: List<SplitLineItem> = Collections.unmodifiableList(ArrayList(lineItems))
    val confidenceWarningItemIds: List<String> = Collections.unmodifiableList(ArrayList(confidenceWarningItemIds))
    val totalWarnings: List<ReceiptTotalWarning> = Collections.unmodifiableList(ArrayList(totalWarnings))

    /** No selected people or allocations. People must be chosen before assigning products. */
    fun toUnassignedState(): ItemAssignmentState = ItemAssignmentState(emptyList(), lineItems)
}
