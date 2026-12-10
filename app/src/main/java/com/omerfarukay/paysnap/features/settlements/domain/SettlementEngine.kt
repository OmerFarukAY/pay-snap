package com.omerfarukay.paysnap.features.settlements.domain

import kotlin.math.abs
import kotlin.math.min

private data class PartyBalance(
    val uid: String,
    val displayName: String,
    var amountMinor: Long,
)

/**
 * Deterministic greedy bipartite debt simplification engine.
 * Exact 1:1 port of lib/features/settlements/domain/settlement_engine.dart.
 */
object SettlementEngine {
    fun simplifyDebts(
        netBalances: Map<String, Long>,
        memberNames: Map<String, String>,
        currency: String,
    ): List<SettlementTransaction> {
        val debtors = mutableListOf<PartyBalance>()
        val creditors = mutableListOf<PartyBalance>()

        for ((uid, netMinor) in netBalances) {
            val name = memberNames[uid] ?: "Member"
            when {
                netMinor < 0L -> {
                    val debt = if (netMinor == Long.MIN_VALUE) Long.MAX_VALUE else -netMinor
                    debtors.add(PartyBalance(uid, name, debt))
                }
                netMinor > 0L -> creditors.add(PartyBalance(uid, name, netMinor))
            }
        }

        val comparator = Comparator<PartyBalance> { a, b ->
            val cmp = b.amountMinor.compareTo(a.amountMinor)
            if (cmp != 0) cmp else a.uid.compareTo(b.uid)
        }

        val transactions = mutableListOf<SettlementTransaction>()

        while (debtors.isNotEmpty() && creditors.isNotEmpty()) {
            debtors.sortWith(comparator)
            creditors.sortWith(comparator)

            val debtor = debtors.first()
            val creditor = creditors.first()

            val settleAmount = min(debtor.amountMinor, creditor.amountMinor)
            if (settleAmount <= 0L) break
            transactions.add(
                SettlementTransaction(
                    fromUid = debtor.uid,
                    fromName = debtor.displayName,
                    toUid = creditor.uid,
                    toName = creditor.displayName,
                    amountMinor = settleAmount,
                    currency = currency,
                )
            )
            debtor.amountMinor -= settleAmount
            creditor.amountMinor -= settleAmount

            if (debtor.amountMinor == 0L) debtors.removeAt(0)
            if (creditor.amountMinor == 0L) creditors.removeAt(0)
        }

        return transactions
    }
}
