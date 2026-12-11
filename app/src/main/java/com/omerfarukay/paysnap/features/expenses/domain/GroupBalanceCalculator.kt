package com.omerfarukay.paysnap.features.expenses.domain

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import java.math.BigInteger
import java.util.Locale

data class MemberBalance(
    val uid: String,
    val displayName: String,
    val totalPaidMinor: Long,
    val totalOwedMinor: Long,
    val settledOutMinor: Long = 0L,
    val settledInMinor: Long = 0L,
) {
    val netBalanceMinor: Long = run {
        val net = BigInteger.valueOf(totalPaidMinor)
            .add(BigInteger.valueOf(settledOutMinor))
            .subtract(BigInteger.valueOf(totalOwedMinor))
            .subtract(BigInteger.valueOf(settledInMinor))
        // The debt amount must also be representable as a positive Long.
        if (net.abs().bitLength() > 63) throw ArithmeticException("Member balance exceeds the supported amount.")
        net.toLong()
    }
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
        return if (net < 0L) -net else 0L
    }
}

/** Computes financial summaries grouped by currency. */
object GroupBalanceCalculator {
    /** Returns a complete set of summaries or throws [AppException] if a currency exceeds the amount limit. */
    fun calculateAll(
        expenses: List<ExpenseModel>,
        members: List<GroupMember>,
        defaultCurrency: String,
        settlements: List<SettlementRecord> = emptyList(),
        userPreferredCurrency: String? = null,
    ): Map<String, GroupFinancialSummary> =
        calculateByCurrency(expenses, members, defaultCurrency, settlements, userPreferredCurrency)
            .mapValues { (_, result) -> result.getOrThrow() }

    /** Keeps calculation failures associated with their currency, alongside successful summaries. */
    fun calculateByCurrency(
        expenses: List<ExpenseModel>,
        members: List<GroupMember>,
        defaultCurrency: String,
        settlements: List<SettlementRecord> = emptyList(),
        userPreferredCurrency: String? = null,
    ): Map<String, Result<GroupFinancialSummary>> {
        val usedCurrencies = LinkedHashSet<String>()
        usedCurrencies.add(defaultCurrency.uppercase(Locale.ROOT))
        if (!userPreferredCurrency.isNullOrBlank()) {
            usedCurrencies.add(userPreferredCurrency.trim().uppercase(Locale.ROOT))
        }
        expenses.forEach { usedCurrencies.add(it.currency.uppercase(Locale.ROOT)) }
        settlements.forEach { usedCurrencies.add(it.currency.uppercase(Locale.ROOT)) }

        return usedCurrencies.associateWith { currencyCode ->
            try {
                Result.success(calculateCurrencySummary(currencyCode, expenses, members, settlements))
            } catch (overflow: ArithmeticException) {
                Result.failure(
                    AppException(
                        message = "Group balances exceed the supported amount for $currencyCode.",
                        code = "balance-overflow",
                        originalError = overflow,
                    )
                )
            }
        }
    }

    private fun calculateCurrencySummary(
        currencyCode: String,
        expenses: List<ExpenseModel>,
        members: List<GroupMember>,
        settlements: List<SettlementRecord>,
    ): GroupFinancialSummary {
        var totalSpending = 0L
        val paidByMember = LinkedHashMap<String, Long>()
        val owedByMember = LinkedHashMap<String, Long>()
        val settledOutByMember = LinkedHashMap<String, Long>()
        val settledInByMember = LinkedHashMap<String, Long>()

        for (expense in expenses) {
            if (expense.currency.uppercase(Locale.ROOT) == currencyCode) {
                totalSpending = Math.addExact(totalSpending, expense.totalMinor)
                expense.payers.forEach { (uid, paid) ->
                    paidByMember[uid] = Math.addExact(paidByMember[uid] ?: 0L, paid)
                }
                expense.splits.forEach { (uid, owed) ->
                    owedByMember[uid] = Math.addExact(owedByMember[uid] ?: 0L, owed)
                }
            }
        }
        for (settlement in settlements) {
            if (settlement.currency.uppercase(Locale.ROOT) == currencyCode) {
                val from = settlement.fromUid
                val to = settlement.toUid
                settledOutByMember[from] = Math.addExact(settledOutByMember[from] ?: 0L, settlement.amountMinor)
                settledInByMember[to] = Math.addExact(settledInByMember[to] ?: 0L, settlement.amountMinor)
            }
        }

        val allUids = LinkedHashSet<String>().apply {
            members.forEach { add(it.uid) }
            addAll(paidByMember.keys)
            addAll(owedByMember.keys)
            addAll(settledOutByMember.keys)
            addAll(settledInByMember.keys)
        }
        val nameMap = HashMap<String, String>()
        settlements.asReversed().forEach { settlement ->
            nameMap[settlement.fromUid] = settlement.fromName
            nameMap[settlement.toUid] = settlement.toName
        }
        members.forEach { nameMap[it.uid] = it.displayName }

        return GroupFinancialSummary(
            currencyCode = currencyCode,
            currency = Currency.fromCode(currencyCode),
            totalGroupSpendingMinor = totalSpending,
            memberBalances = allUids.associateWith { uid ->
                MemberBalance(
                    uid = uid,
                    displayName = nameMap[uid] ?: "Member",
                    totalPaidMinor = paidByMember[uid] ?: 0L,
                    totalOwedMinor = owedByMember[uid] ?: 0L,
                    settledOutMinor = settledOutByMember[uid] ?: 0L,
                    settledInMinor = settledInByMember[uid] ?: 0L,
                )
            },
        )
    }

    fun canMemberLeave(
        uid: String,
        expenses: List<ExpenseModel>,
        members: List<GroupMember>,
        defaultCurrency: String,
        settlements: List<SettlementRecord> = emptyList(),
    ): Boolean {
        val summaries = calculateByCurrency(expenses, members, defaultCurrency, settlements)
        return summaries.values.all { result -> result.getOrNull()?.getUserNetMinor(uid) == 0L }
    }
}
