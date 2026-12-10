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
        val uniqueUids = participantUids.distinct()
        if (uniqueUids.isEmpty() || totalMinor <= 0L) return emptyMap()

        val count = uniqueUids.size.toLong()
        val base = totalMinor / count
        val remainder = totalMinor % count

        val splits = LinkedHashMap<String, Long>(uniqueUids.size)
        uniqueUids.forEachIndexed { index, uid ->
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

        var totalPct = 0.0
        for ((_, pct) in percentages) {
            if (!pct.isFinite() || pct < 0.0) {
                throw AppException(
                    message = "Percentages must be non-negative finite numbers.",
                    code = "invalid-percentage-value",
                )
            }
            totalPct += pct
        }
        if (!totalPct.isFinite() || abs(totalPct - 100.0) > 0.1) {
            throw AppException(
                message = "The sum of all percentages must equal 100%.",
                code = "invalid-percentage-sum",
            )
        }

        // Largest-remainder (Hamilton) allocation normalized by totalPct:
        // guarantees non-negative shares and exact conservation of totalMinor.
        data class Entry(val uid: String, val floorAmt: Long, val frac: Double)

        val entries = ArrayList<Entry>(percentages.size)
        var sumFloors = 0L
        for ((uid, pct) in percentages) {
            val exact = totalMinor.toDouble() * (pct / totalPct)
            val floorAmt = kotlin.math.floor(exact).toLong().coerceAtLeast(0L)
            entries.add(Entry(uid, floorAmt, exact - floorAmt))
            sumFloors += floorAmt
        }

        val remainder = (totalMinor - sumFloors).coerceAtLeast(0L)
        val sortedForExtra = entries.indices.sortedByDescending { entries[it].frac }
        val extras = LongArray(entries.size)
        var rem = remainder
        var idx = 0
        while (rem > 0L && sortedForExtra.isNotEmpty()) {
            extras[sortedForExtra[idx % sortedForExtra.size]] += 1L
            rem--
            idx++
        }

        val splits = LinkedHashMap<String, Long>(entries.size)
        entries.forEachIndexed { i, entry ->
            splits[entry.uid] = entry.floorAmt + extras[i]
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
            sumPayers = try {
                Math.addExact(sumPayers, value)
            } catch (_: ArithmeticException) {
                throw AppException(
                    message = "Payer amounts overflow supported limit.",
                    code = "invalid-amount",
                )
            }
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
            sumSplits = try {
                Math.addExact(sumSplits, value)
            } catch (_: ArithmeticException) {
                throw AppException(
                    message = "Participant allocations overflow supported limit.",
                    code = "invalid-amount",
                )
            }
        }
        if (sumSplits != totalMinor) {
            throw AppException(
                message = "Sum of splits ($sumSplits) does not match total expense ($totalMinor).",
                code = "split-sum-mismatch",
            )
        }
    }
}
