package com.omerfarukay.paysnap.features.groups

import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseSplitEngine
import com.omerfarukay.paysnap.features.expenses.domain.GroupAnalyticsCalculator
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.expenses.domain.GroupFinancialSummary
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.GroupRbac
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import com.omerfarukay.paysnap.features.groups.domain.GuestRoster
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustment
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustmentCalculator
import com.omerfarukay.paysnap.features.receipts.domain.calculator.DiscountPolicy
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentState
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitLineItem
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitParticipant
import com.omerfarukay.paysnap.features.receipts.domain.calculator.TipPolicy
import com.omerfarukay.paysnap.features.receipts.presentation.updateReceiptAssignment
import com.omerfarukay.paysnap.features.settlements.domain.GroupSummaryReportBuilder
import com.omerfarukay.paysnap.features.settlements.domain.SettlementEngine
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import java.util.Date
import org.junit.Assert.*
import org.junit.Test

class GuestFinancialIntegrationTest {
    private val owner = GroupMember("owner", "Denk", MemberRole.OWNER)
    private val ada = GuestParticipant("guest:12345678-0000-4000-8000-000000000001", "Ada")
    private val ece = GuestParticipant("guest:12345678-0000-4000-8000-000000000002", "Ece")
    private val members = listOf(owner, ada.asFinancialMember(), ece.asFinancialMember())

    @Test fun invalidNamesAndIdentityCollisionsAreRejected() {
        for (name in listOf("", "   ", "a".repeat(61), "a\nb")) assertNull(GuestRoster.validName(name))
        assertEquals("İpek", GuestRoster.validName("  İpek "))
        assertTrue(GuestParticipant.isGuestId(ada.id))
        assertFalse(GuestParticipant.isGuestId(owner.uid))
        val ids = List(500) { GuestParticipant.newId() }
        assertEquals(500, ids.toSet().size)
        assertTrue(ids.all(GuestParticipant::isGuestId))
        val roster = GuestRoster.fromMap(null).update(ada.id, ada.name, create = true)
        assertThrows(AppException::class.java) { roster.update(ada.id, "Overwrite", create = true) }
        assertThrows(AppException::class.java) { roster.update(ece.id, "Unknown guest", create = false) }
    }

    @Test fun legacyGroupAndGuestProjectionDoNotSupplyAdministrativeMembership() {
        assertTrue(GuestRoster.fromMap(null).participants.isEmpty())
        val group = GroupModel("group", "Denk", defaultCurrency = "TRY", inviteCode = "ABCDEF", createdBy = owner.uid)
        val accidentalProjection = ada.asFinancialMember().copy(role = MemberRole.ADMIN)
        val rbac = GroupRbac(group, listOf(owner, accidentalProjection), ada.id)
        assertNull(rbac.currentMember)
        assertFalse(rbac.canAcceptInvitations)
        assertEquals(MemberRole.MEMBER, ada.asFinancialMember().role)
    }

    @Test fun equalSplitPreservesOneKurusRemainderAndMultipleGuestIds() {
        assertEquals(mapOf(owner.uid to 5000L, ada.id to 5000L), equal(10000, owner.uid, ada.id))
        assertEquals(mapOf(owner.uid to 5001L, ada.id to 5000L), equal(10001, owner.uid, ada.id))
        assertEquals(mapOf(ada.id to 3334L, owner.uid to 3334L, ece.id to 3333L), equal(10001, ada.id, owner.uid, ece.id))
    }

    @Test fun percentageCustomAndMultiplePayersUseTheSameFinancialIds() {
        val pct = ExpenseSplitEngine.calculatePercentageSplits(10001, linkedMapOf(ada.id to 50.0, owner.uid to 25.0, ece.id to 25.0))
        assertEquals(mapOf(ada.id to 5001L, owner.uid to 2500L, ece.id to 2500L), pct)
        ExpenseSplitEngine.validateCustomSplits(10001, mapOf(ada.id to 4001L, owner.uid to 6000L))
        ExpenseSplitEngine.validatePayers(10001, mapOf(ada.id to 9000L, owner.uid to 1001L))
    }

    @Test fun receiptAllocationsDiscountAndTipPreserveTheGuestAndPrintedLineTotal() {
        val state = ItemAssignmentState(
            participants = listOf(SplitParticipant(owner.uid), SplitParticipant(ada.id)),
            lineItems = listOf(SplitLineItem("line", "Water", totalPriceKurus = 100, quantity = 3)),
            assignments = mapOf("line" to ada.id),
        )
        val result = BillAdjustmentCalculator.calculate(
            state,
            DiscountPolicy(BillAdjustment.Fixed("discount", 20)),
            TipPolicy(BillAdjustment.Fixed("tip", 5)),
        )
        assertEquals(100L, state.assignedTotalKurus)
        assertEquals(85L, result.totals.netKurus)
        assertEquals(ada.id, state.assignments["line"])
    }

    @Test fun replacingTheReceiptParticipantListPreservesExplicitAssignments() {
        val previous = setOf(owner.uid, ada.id)
        val selected = setOf(owner.uid, ece.id)
        assertEquals(selected, updateReceiptAssignment(previous, previous, selected))
        assertEquals(setOf(owner.uid), updateReceiptAssignment(setOf(owner.uid), previous, selected))
        assertTrue(updateReceiptAssignment(setOf(ada.id), previous, selected).isEmpty())
    }

    @Test fun aGuestCanPayAndSettleWithoutMixingCurrencies() {
        val tryExpense = expense(payers = mapOf(ada.id to 10000L))
        val usdExpense = expense("USD", mapOf(owner.uid to 10000L))
        val summaries = GroupBalanceCalculator.calculateByCurrency(listOf(tryExpense, usdExpense), members, "TRY")
        assertEquals(5000L, summaries.getValue("TRY").getOrThrow().getUserNetMinor(ada.id))
        assertEquals(-5000L, summaries.getValue("USD").getOrThrow().getUserNetMinor(ada.id))
        assertFalse(GuestRoster.canArchive(ada.id, summaries))
        val resolved = GroupBalanceCalculator.calculateByCurrency(listOf(tryExpense), members, "TRY", listOf(settlement()))
        assertEquals(0L, resolved.getValue("TRY").getOrThrow().getUserNetMinor(ada.id))
        assertTrue(GuestRoster.canArchive(ada.id, resolved))
        val unreadable = mapOf("TRY" to Result.failure<GroupFinancialSummary>(ArithmeticException()))
        assertFalse(GuestRoster.canArchive(ada.id, unreadable))
        val summary = summaries.getValue("TRY").getOrThrow()
        val debts = SettlementEngine.simplifyDebts(
            summary.memberBalances.mapValues { it.value.netBalanceMinor },
            summary.memberBalances.mapValues { it.value.displayName },
            "TRY",
        )
        assertEquals(ada.id, debts.single().toUid)
    }

    @Test fun renamedAndArchivedGuestKeepsHistoryAndFinancialTotalsAcrossSurfaces() {
        val roster = GuestRoster.fromMap(null).update(ada.id, ada.name, create = true)
            .update(ada.id, "Ada Yılmaz", create = false)
            .update(ada.id, null, create = false)
        val archived = GuestRoster.fromMap(roster.toMap(ada.id)).participants.single()
        assertEquals("Ada Yılmaz", archived.name)
        assertEquals(ada.id, archived.id)
        assertTrue(archived.asFinancialMember().hasLeft)
        val expense = expense(payers = mapOf(ada.id to 10000L))
        val financialMembers = listOf(owner, archived.asFinancialMember())
        val summary = GroupBalanceCalculator.calculateByCurrency(
            listOf(expense), financialMembers, "TRY", listOf(settlement()),
        ).getValue("TRY").getOrThrow()
        val report = GroupSummaryReportBuilder.buildData("Denk", financialMembers, listOf(expense), summary)
        assertEquals(10000L, report.totalSpendingMinor)
        assertEquals(10000L, report.memberRows.single { it.displayName == archived.name }.paidMinor)
        assertEquals(10000L, GroupAnalyticsCalculator.calculate(listOf(expense), "TRY").totalMinor)
        assertEquals(0L, summary.getUserNetMinor(owner.uid))
        assertEquals(owner.uid, expense.createdBy)
        assertTrue(ada.id in expense.participants)
    }

    @Test fun restoredGuestReloadsAsActiveWithTheSameIdAndFinancialHistory() {
        val archived = GuestRoster.fromMap(null)
            .update(ada.id, ada.name, create = true)
            .update(ece.id, ece.name, create = true)
            .update(ada.id, null, create = false)
            .update(ece.id, null, create = false)
        val reloadedArchive = GuestRoster.fromMap(archived.toMap(ece.id))
        val updated = reloadedArchive.restore(ada.id)
        val reloaded = GuestRoster.fromMap(updated.toMap(ada.id))

        assertEquals(listOf(ada, ece.copy(archived = true)), reloaded.participants)
        assertEquals(archived.toMap(ada.id)["names"], updated.toMap(ada.id)["names"])
        assertFalse(reloaded.participants.first().asFinancialMember().hasLeft)
        assertSame(reloaded, reloaded.restore(ada.id))

        val historicalExpense = expense(payers = mapOf(ada.id to 10000L))
        val historicalSettlement = settlement().copy(amountMinor = 3000L)
        fun net(roster: GuestRoster): Long = GroupBalanceCalculator.calculateByCurrency(
            listOf(historicalExpense), listOf(owner) + roster.participants.map { it.asFinancialMember() },
            "TRY", listOf(historicalSettlement),
        ).getValue("TRY").getOrThrow().getUserNetMinor(ada.id)

        assertEquals(2000L, net(reloadedArchive))
        assertEquals(net(reloadedArchive), net(reloaded))
        assertEquals(ada.id, historicalExpense.payers.keys.single())
        assertEquals(ada.id, historicalSettlement.toUid)
    }

    @Test fun restoringAnUnknownGuestFailsWithoutAddingAnId() {
        val roster = GuestRoster.fromMap(null).update(ada.id, ada.name, create = true)
        val error = assertThrows(AppException::class.java) { roster.restore(ece.id) }
        assertEquals("not-found", error.code)
        assertEquals(listOf(ada), roster.participants)
    }

    private fun equal(total: Long, vararg ids: String) = ExpenseSplitEngine.calculateEqualSplits(total, ids.toList())

    private fun expense(currency: String = "TRY", payers: Map<String, Long>) = ExpenseModel(
        id = "expense-$currency", groupId = "group", title = "Food", category = ExpenseCategory.FOOD,
        currency = currency, totalMinor = 10000L, date = Date(0), splitMethod = SplitMethod.EQUAL,
        payers = payers, participants = listOf(owner.uid, ada.id), splits = equal(10000, owner.uid, ada.id),
        createdBy = owner.uid, createdAt = Date(0), updatedAt = Date(0),
    )

    private fun settlement() = SettlementRecord(
        id = "settlement", groupId = "group", fromUid = owner.uid, fromName = owner.displayName,
        toUid = ada.id, toName = ada.name, amountMinor = 5000L, currency = "TRY", settledAt = Date(0),
        createdBy = owner.uid,
    )
}
