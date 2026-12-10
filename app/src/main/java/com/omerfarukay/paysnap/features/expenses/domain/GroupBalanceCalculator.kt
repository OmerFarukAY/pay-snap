package com.omerfarukay.paysnap.features.expenses.domain

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import kotlin.math.abs

data class MemberBalance(
    val uid: String,
    val displayName: String,
    val totalPaidMinor: Long,
    val totalOwedMinor: Long,
    val settledOutMinor: Long = 0L,
    val settledInMinor: Long = 0L,
) {
    val netBalanceMinor: Long get() = (totalPaidMinor + settledOutMinor) - (totalOwedMinor + settledInMinor)
    val isCreditor: Boolean get() = netBalanceMinor > 0L
    val isDebtor: Boolean get() = netBalanceMinor < 0L
    val isSettled: Boolean get() = netBalanceMinor == 0L
}

data class GroupFinancialSummary(
    val currencyCode: String,
    val currency: Currency,
    val totalGroupSpendingMinor: Long,
    val memberBalances: Map<String, MemberBalance>,
) {
    fun getUserNetMinor(uid: String): Long = memberBalances[uid]?.netBalanceMinor ?: 0L

    fun getUserTotalOwed(uid: String): Long {
        val net = getUserNetMinor(uid)
        return if (net > 0L) net else 0L
    }

    fun getUserTotalDebt(uid: String): Long {
        val net = getUserNetMinor(uid)
        return if (net < 0L) abs(net) else 0L
    }
}

/**
 * Computes financial summaries grouped by currency.
 * Exact 1:1 port of lib/features/expenses/domain/group_balance_calculator.dart.
 */
object GroupBalanceCalculator {
    fun calculateAll(
        expenses: List<ExpenseModel>,
        members: List<GroupMember>,
        defaultCurrency: String,
        settlements: List<SettlementRecord> = emptyList(),
        userPreferredCurrency: String? = null,
    ): Map<String, GroupFinancialSummary> {
        val usedCurrencies = LinkedHashSet<String>()
        usedCurrencies.add(defaultCurrency.uppercase(java.util.Locale.ROOT))
        if (!userPreferredCurrency.isNullOrBlank()) {
            usedCurrencies.add(userPreferredCurrency.trim().uppercase(java.util.Locale.ROOT))
        }
        expenses.forEach { usedCurrencies.add(it.currency.uppercase(java.util.Locale.ROOT)) }
        settlements.forEach { usedCurrencies.add(it.currency.uppercase(java.util.Locale.ROOT)) }

        val summaries = LinkedHashMap<String, GroupFinancialSummary>()

        for (currCode in usedCurrencies) {
            val currency = Currency.fromCode(currCode)
            var totalSpending = 0L

            val paidByMember = LinkedHashMap<String, Long>()
            val owedByMember = LinkedHashMap<String, Long>()
            val settledOutByMember = LinkedHashMap<String, Long>()
            val settledInByMember = LinkedHashMap<String, Long>()

            for (m in members) {
                paidByMember[m.uid] = 0L
                owedByMember[m.uid] = 0L
                settledOutByMember[m.uid] = 0L
                settledInByMember[m.uid] = 0L
            }

            for (expense in expenses) {
                if (expense.currency.uppercase(java.util.Locale.ROOT) == currCode) {
                    totalSpending += expense.totalMinor
                    expense.payers.forEach { (uid, paid) ->
                        paidByMember[uid] = (paidByMember[uid] ?: 0L) + paid
                    }
                    expense.splits.forEach { (uid, owed) ->
                        owedByMember[uid] = (owedByMember[uid] ?: 0L) + owed
                    }
                }
            }

            for (settlement in settlements) {
                if (settlement.currency.uppercase(java.util.Locale.ROOT) == currCode) {
                    settledOutByMember[settlement.fromUid] =
                        (settledOutByMember[settlement.fromUid] ?: 0L) + settlement.amountMinor
                    settledInByMember[settlement.toUid] =
                        (settledInByMember[settlement.toUid] ?: 0L) + settlement.amountMinor
                }
            }

            val memberMap = members.associateBy { it.uid }
            val allUids = LinkedHashSet<String>().apply {
                members.forEach { add(it.uid) }
                addAll(paidByMember.keys)
                addAll(owedByMember.keys)
                addAll(settledOutByMember.keys)
                addAll(settledInByMember.keys)
            }

            val nameMap = HashMap<String, String>()
            settlements.asReversed().forEach { s ->
                nameMap[s.fromUid] = s.fromName
                nameMap[s.toUid] = s.toName
            }
            members.forEach { m ->
                nameMap[m.uid] = m.displayName
            }

            val memberBalances = LinkedHashMap<String, MemberBalance>()
            for (uid in allUids) {
                val m = memberMap[uid]
                val rawName = m?.displayName ?: nameMap[uid] ?: "Member"
                memberBalances[uid] = MemberBalance(
                    uid = uid,
                    displayName = rawName,
                    totalPaidMinor = paidByMember[uid] ?: 0L,
                    totalOwedMinor = owedByMember[uid] ?: 0L,
                    settledOutMinor = settledOutByMember[uid] ?: 0L,
                    settledInMinor = settledInByMember[uid] ?: 0L,
                )
            }

            summaries[currCode] = GroupFinancialSummary(
                currencyCode = currCode,
                currency = currency,
                totalGroupSpendingMinor = totalSpending,
                memberBalances = memberBalances,
            )
        }

        return summaries
    }

    fun canMemberLeave(
        uid: String,
        expenses: List<ExpenseModel>,
        members: List<GroupMember>,
        defaultCurrency: String,
        settlements: List<SettlementRecord> = emptyList(),
    ): Boolean {
        val summaries = calculateAll(
            expenses = expenses,
            members = members,
            defaultCurrency = defaultCurrency,
            settlements = settlements,
        )
        return summaries.values.all { summary ->
            (summary.memberBalances[uid]?.netBalanceMinor ?: 0L) == 0L
        }
    }
}
