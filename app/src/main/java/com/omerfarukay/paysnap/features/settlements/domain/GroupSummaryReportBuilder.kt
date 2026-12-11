package com.omerfarukay.paysnap.features.settlements.domain

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupFinancialSummary
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportLabels(
    val reportTitle: String,
    val generatedOn: String,
    val totalSpending: String,
    val expensesLabel: String,
    val membersLabel: String,
    val settlementsHeader: String,
    val allSettledMessage: String,
    val balancesHeader: String,
    val paidLabel: String,
    val shareLabel: String,
    val netLabel: String,
    val recentExpensesHeader: String,
    val footerBrand: String,
    val deletedUserLabel: String = "Deleted User",
    val recentExpensesLimitNote: String = "",
)

data class ReportMemberRow(
    val displayName: String,
    val paidMinor: Long,
    val owedMinor: Long,
    val netMinor: Long,
)

data class ReportExpenseRow(
    val title: String,
    val dateFormatted: String,
    val totalMinor: Long,
)

data class GroupSummaryReportData(
    val groupName: String,
    val currency: Currency,
    val generatedAtFormatted: String,
    val totalSpendingMinor: Long,
    val expenseCount: Int,
    val memberRows: List<ReportMemberRow>,
    val settlements: List<SettlementTransaction>,
    val recentExpenses: List<ReportExpenseRow>,
) {
    val hasMoreExpenses: Boolean
        get() = expenseCount > recentExpenses.size
}

/**
 * Pure-Kotlin report assembler for both plain-text sharing and A4 PDF generation.
 */
object GroupSummaryReportBuilder {

    const val MAX_RECENT_EXPENSES = 15

    fun buildData(
        groupName: String,
        members: List<GroupMember>,
        expenses: List<ExpenseModel>,
        summary: GroupFinancialSummary,
        generatedAt: Date = Date(),
        locale: Locale = Locale.getDefault(),
        deletedUserLabel: String = "Deleted User",
    ): GroupSummaryReportData {
        val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", locale)
        val shortDateFormat = SimpleDateFormat("dd MMM yyyy", locale)

        fun normalizeDisplayName(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.isEmpty() || trimmed.equals("Deleted User", ignoreCase = true)) {
                deletedUserLabel
            } else {
                trimmed
            }
        }

        val currencyExpenses = expenses
            .filter { it.currency.equals(summary.currencyCode, ignoreCase = true) }
            .sortedByDescending { it.date }

        val memberRows = members
            .filter { member ->
                val balance = summary.memberBalances[member.uid]
                !member.hasLeft || (balance != null && (
                    balance.netBalanceMinor != 0L ||
                        (member.isGuest && (balance.totalPaidMinor != 0L || balance.totalOwedMinor != 0L))
                    ))
            }
            .map { member ->
                val bal = summary.memberBalances[member.uid]
                ReportMemberRow(
                    displayName = normalizeDisplayName(member.displayName),
                    paidMinor = bal?.totalPaidMinor ?: 0L,
                    owedMinor = bal?.totalOwedMinor ?: 0L,
                    netMinor = bal?.netBalanceMinor ?: 0L,
                )
            }
            .sortedByDescending { it.netMinor }

        val recentExpenses = currencyExpenses.take(MAX_RECENT_EXPENSES).map { exp ->
            ReportExpenseRow(
                title = exp.title,
                dateFormatted = shortDateFormat.format(exp.date),
                totalMinor = exp.totalMinor,
            )
        }

        val netBalances = summary.memberBalances.mapValues { it.value.netBalanceMinor }
        val memberNames = summary.memberBalances.mapValues { normalizeDisplayName(it.value.displayName) }
        val settlements = SettlementEngine.simplifyDebts(
            netBalances = netBalances,
            memberNames = memberNames,
            currency = summary.currencyCode,
        )

        return GroupSummaryReportData(
            groupName = groupName,
            currency = summary.currency,
            generatedAtFormatted = dateFormat.format(generatedAt),
            totalSpendingMinor = summary.totalGroupSpendingMinor,
            expenseCount = currencyExpenses.size,
            memberRows = memberRows,
            settlements = settlements,
            recentExpenses = recentExpenses,
        )
    }

    fun buildPlainText(
        data: GroupSummaryReportData,
        labels: ReportLabels,
    ): String = buildString {
        val currency = data.currency
        appendLine("${data.groupName} — ${labels.reportTitle}")
        appendLine("${labels.generatedOn}: ${data.generatedAtFormatted}")
        appendLine("--------------------------------")
        appendLine("${labels.totalSpending}: ${currency.formatMinor(data.totalSpendingMinor)} (${data.expenseCount} ${labels.expensesLabel})")
        appendLine()

        appendLine(labels.settlementsHeader)
        if (data.settlements.isEmpty()) {
            appendLine("• ${labels.allSettledMessage}")
        } else {
            data.settlements.forEach { tx ->
                appendLine("• ${tx.fromName} -> ${tx.toName}: ${currency.formatMinor(tx.amountMinor)}")
            }
        }
        appendLine()

        appendLine(labels.balancesHeader)
        data.memberRows.forEach { row ->
            val netSign = if (row.netMinor > 0L) "+" else ""
            appendLine(
                "• ${row.displayName}: $netSign${currency.formatMinor(row.netMinor)} " +
                    "(${labels.paidLabel}: ${currency.formatMinor(row.paidMinor)}, " +
                    "${labels.shareLabel}: ${currency.formatMinor(row.owedMinor)})"
            )
        }
        appendLine()
        append(labels.footerBrand)
    }
}
