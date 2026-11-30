package com.omerfarukay.paysnap.features.expenses.domain

import com.omerfarukay.paysnap.core.errors.AppException
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Pure financial calculation and split engine operating strictly in 64-bit integer minor units.
 * Exact 1:1 port of lib/features/expenses/domain/expense_split_engine.dart.
 */
object ExpenseSplitEngine {

    fun calculateEqualSplits(
        totalMinor: Long,
        participantUids: List<String>,
    ): Map<String, Long> {
        if (participantUids.isEmpty() || totalMinor <= 0L) return emptyMap()

        val count = participantUids.size.toLong()
        val base = totalMinor / count
        val remainder = totalMinor % count

        val splits = LinkedHashMap<String, Long>(participantUids.size)
        participantUids.forEachIndexed { index, uid ->
            val extra = if (index.toLong() < remainder) 1L else 0L
            splits[uid] = base + extra
        }
        return splits
    }

    fun calculatePercentageSplits(
        totalMinor: Long,
        percentages: Map<String, Double>,
    ): Map<String, Long> {
        if (percentages.isEmpty() || totalMinor <= 0L) return emptyMap()

        val totalPct = percentages.values.sum()
        if (abs(totalPct - 100.0) > 0.1) {
            throw AppException(
                message = "The sum of all percentages must equal 100%.",
                code = "invalid-percentage-sum",
            )
        }

        val splits = LinkedHashMap<String, Long>(percentages.size)
        var sumAllocated = 0L

        for ((uid, pct) in percentages) {
            val amount = (totalMinor * pct / 100.0).roundToLong()
            splits[uid] = amount
            sumAllocated += amount
        }

        val diff = totalMinor - sumAllocated
        if (diff != 0L && splits.isNotEmpty()) {
            val firstKey = splits.keys.first()
            splits[firstKey] = (splits[firstKey] ?: 0L) + diff
        }

        return splits
    }

    fun validatePayers(
        totalMinor: Long,
        payers: Map<String, Long>,
    ) {
        if (totalMinor <= 0L) {
            throw AppException(
                message = "Expense amount must be greater than zero.",
                code = "invalid-amount",
            )
        }
        if (payers.isEmpty()) {
            throw AppException(
                message = "At least one payer must be specified.",
                code = "no-payers",
            )
        }
        var sumPayers = 0L
        for ((_, value) in payers) {
            if (value < 0L) {
                throw AppException(
                    message = "Payer amounts cannot be negative.",
                    code = "negative-payer-amount",
                )
            }
            sumPayers += value
        }
        if (sumPayers != totalMinor) {
            throw AppException(
                message = "Total paid ($sumPayers) does not match the expense amount ($totalMinor).",
                code = "payer-sum-mismatch",
            )
        }
    }

    fun validateCustomSplits(
        totalMinor: Long,
        splits: Map<String, Long>,
    ) {
        if (splits.isEmpty()) {
            throw AppException(
                message = "At least one participant must be included in the split.",
                code = "no-participants",
            )
        }
        var sumSplits = 0L
        for ((_, value) in splits) {
            if (value < 0L) {
                throw AppException(
                    message = "Participant allocations cannot be negative.",
                    code = "negative-split-amount",
                )
            }
            sumSplits += value
        }
        if (sumSplits != totalMinor) {
            throw AppException(
                message = "Sum of splits ($sumSplits) does not match total expense ($totalMinor).",
                code = "split-sum-mismatch",
            )
        }
    }
}
