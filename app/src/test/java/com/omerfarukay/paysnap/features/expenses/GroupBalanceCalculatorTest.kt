package com.omerfarukay.paysnap.features.expenses

import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class GroupBalanceCalculatorTest {
    private val now = Date()
    private val members = listOf(
        GroupMember("u1", "Omer", MemberRole.OWNER, now),
        GroupMember("u2", "Gokmen", MemberRole.MEMBER, now),
        GroupMember("u3", "Ali", MemberRole.MEMBER, now),
    )

    @Test
    fun calculatesDecoupledPayersAndSettlementOffsets() {
        val expense = ExpenseModel(
            id = "e1",
            groupId = "g1",
            title = "Dinner",
            category = ExpenseCategory.FOOD,
            currency = "TRY",
            totalMinor = 3000L,
            date = now,
            splitMethod = SplitMethod.EQUAL,
            payers = mapOf("u1" to 3000L),
            participants = listOf("u2", "u3"),
            splits = mapOf("u2" to 1500L, "u3" to 1500L),
            createdBy = "u1",
            createdAt = now,
            updatedAt = now,
        )

        val before = GroupBalanceCalculator.calculateAll(
            expenses = listOf(expense),
            members = members,
            defaultCurrency = "TRY",
        )["TRY"]!!

        assertEquals(3000L, before.getUserNetMinor("u1"))
        assertEquals(-1500L, before.getUserNetMinor("u2"))
        assertEquals(-1500L, before.getUserNetMinor("u3"))
        assertEquals(0L, before.memberBalances.values.sumOf { it.netBalanceMinor })
        assertFalse(GroupBalanceCalculator.canMemberLeave("u2", listOf(expense), members, "TRY"))

        val settlement = SettlementRecord(
            id = "s1",
            groupId = "g1",
            fromUid = "u2",
            fromName = "Gokmen",
            toUid = "u1",
            toName = "Omer",
            amountMinor = 1500L,
            currency = "TRY",
            settledAt = now,
            createdBy = "u2",
        )

        assertTrue(
            GroupBalanceCalculator.canMemberLeave(
                uid = "u2",
                expenses = listOf(expense),
                members = members,
                defaultCurrency = "TRY",
                settlements = listOf(settlement),
            )
        )

        // Y8 regression: settlements must settle netBalance without inflating expense Paid / Fair Share
        val after = GroupBalanceCalculator.calculateAll(
            expenses = listOf(expense),
            members = members,
            defaultCurrency = "TRY",
            settlements = listOf(settlement),
        )["TRY"]!!
        assertEquals(3000L, after.memberBalances["u1"]!!.totalPaidMinor)
        assertEquals(0L, after.memberBalances["u1"]!!.totalOwedMinor)
        assertEquals(1500L, after.memberBalances["u1"]!!.netBalanceMinor)
        assertEquals(0L, after.memberBalances["u2"]!!.totalPaidMinor)
        assertEquals(1500L, after.memberBalances["u2"]!!.totalOwedMinor)
        assertEquals(0L, after.memberBalances["u2"]!!.netBalanceMinor)
    }

    @Test
    fun groupSpending_supportsLongMaxAndRejectsOverflow() {
        val expenses = listOf(expense("large", Long.MAX_VALUE - 1L), expense("last", 1L))
        val summary = GroupBalanceCalculator.calculateAll(expenses, members, "TRY").getValue("TRY")

        assertEquals(Long.MAX_VALUE, summary.totalGroupSpendingMinor)
        assertEquals(Long.MAX_VALUE, summary.getUserNetMinor("u1"))
        assertEquals(Long.MAX_VALUE, summary.getUserTotalDebt("u2"))
        assertBalanceOverflow {
            GroupBalanceCalculator.calculateAll(expenses + expense("extra", 1L), members, "TRY")
        }
    }

    @Test
    fun settlementTotals_rejectOverflowInEitherDirectionWithDifferentMembers() {
        val outgoing = listOf(
            settlement("large", Long.MAX_VALUE, "u2", "u1"),
            settlement("extra", 1L, "u2", "u3"),
        )
        val incoming = listOf(
            settlement("large", Long.MAX_VALUE, "u2", "u1"),
            settlement("extra", 1L, "u3", "u1"),
        )

        for (records in listOf(outgoing, incoming)) {
            assertBalanceOverflow {
                GroupBalanceCalculator.calculateAll(emptyList(), members, "TRY", settlements = records)
            }
        }
    }

    @Test
    fun memberBalance_preservesExactNetWhenIntermediateSidesExceedLong() {
        val max = Long.MAX_VALUE
        val expenses = listOf(expense("expense", max).copy(splits = mapOf("u1" to max - 1L, "u2" to 1L)))
        val settlements = listOf(
            settlement("outgoing", max, "u1", "u3"),
            settlement("incoming", max, "u3", "u1"),
        )

        val summary = GroupBalanceCalculator.calculateAll(expenses, members, "TRY", settlements).getValue("TRY")

        assertEquals(1L, summary.getUserNetMinor("u1"))
        assertEquals(-1L, summary.getUserNetMinor("u2"))
        assertEquals(0L, summary.getUserNetMinor("u3"))
    }

    @Test
    fun memberNet_rejectsBalanceBeyondLongLimitAndUnrepresentableDebtMagnitude() {
        val max = Long.MAX_VALUE
        val expenses = listOf(expense("expense", max))

        assertBalanceOverflow {
            GroupBalanceCalculator.calculateAll(
                expenses, members, "TRY", settlements = listOf(settlement("out", 1L, "u1", "u3")),
            )
        }
        assertBalanceOverflow {
            GroupBalanceCalculator.calculateAll(
                expenses, members, "TRY", settlements = listOf(settlement("in", 1L, "u3", "u2")),
            )
        }
    }

    @Test
    fun memberLeave_deniesWhenAnyCurrencyCannotBeCalculated() {
        val expenses = listOf(expense("large", Long.MAX_VALUE), expense("extra", 1L))
        assertFalse(GroupBalanceCalculator.canMemberLeave("u3", expenses, members, "USD"))
    }


    @Test
    fun perCurrencyResults_keepValidCurrenciesAvailableWhenOneOverflows() {
        val expenses = listOf(
            expense("large", Long.MAX_VALUE),
            expense("extra", 1L),
            expense("usd", 47L, "usd"),
        )
        val results = GroupBalanceCalculator.calculateByCurrency(
            expenses, members, "TRY", userPreferredCurrency = " jpy ",
        )

        assertEquals(listOf("TRY", "JPY", "USD"), results.keys.toList())
        assertEquals("balance-overflow", (results.getValue("TRY").exceptionOrNull() as AppException).code)
        assertEquals(0L, results.getValue("JPY").getOrThrow().totalGroupSpendingMinor)
        val usd = results.getValue("USD").getOrThrow()
        assertEquals(47L, usd.totalGroupSpendingMinor)
        assertEquals(-47L, usd.getUserNetMinor("u2"))
    }

    @Test
    fun accumulatedPayerAndParticipantAmounts_rejectOverflowEvenWhenGroupTotalFits() {
        val expenses = listOf(expense("first", 1L), expense("second", 1L))
        val overflowingPayers = expenses.map { it.copy(payers = mapOf("u1" to Long.MAX_VALUE)) }
        val overflowingShares = expenses.map { it.copy(splits = mapOf("u2" to Long.MAX_VALUE)) }

        for (records in listOf(overflowingPayers, overflowingShares)) {
            assertBalanceOverflow {
                GroupBalanceCalculator.calculateAll(records, members, "TRY")
            }
        }
    }

    private fun assertBalanceOverflow(calculate: () -> Unit) {
        val error = assertThrows(AppException::class.java) { calculate() }
        assertEquals("balance-overflow", error.code)
    }

    private fun expense(id: String, total: Long, currency: String = "TRY") = ExpenseModel(
        id = id,
        groupId = "g1",
        title = "Dinner",
        category = ExpenseCategory.FOOD,
        currency = currency,
        totalMinor = total,
        date = now,
        splitMethod = SplitMethod.EQUAL,
        payers = mapOf("u1" to total),
        participants = listOf("u2"),
        splits = mapOf("u2" to total),
        createdBy = "u1",
        createdAt = now,
        updatedAt = now,
    )

    private fun settlement(id: String, total: Long, fromUid: String, toUid: String) = SettlementRecord(
        id = id,
        groupId = "g1",
        fromUid = fromUid,
        fromName = fromUid,
        toUid = toUid,
        toName = toUid,
        amountMinor = total,
        currency = "TRY",
        settledAt = now,
        createdBy = fromUid,
    )
}
