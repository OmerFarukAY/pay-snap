package com.omerfarukay.paysnap.features.expenses

import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
