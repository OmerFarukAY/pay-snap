package com.omerfarukay.paysnap.features.settlements

import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.settlements.domain.SettlementEngine
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import com.omerfarukay.paysnap.features.settlements.domain.SettlementTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Date

class SettlementEngineTest {
    @Test
    fun simplifyDebts_minimizesTransfersDeterministically() {
        val netBalances = mapOf(
            "u1" to 2000L,
            "u2" to -1000L,
            "u3" to -1000L,
        )
        val names = mapOf("u1" to "Omer", "u2" to "Gokmen", "u3" to "Ali")

        val txs = SettlementEngine.simplifyDebts(netBalances, names, "TRY")
        assertEquals(2, txs.size)
        // Tie-break by UID: u2 before u3
        assertEquals("u2", txs[0].fromUid)
        assertEquals("u1", txs[0].toUid)
        assertEquals(1000L, txs[0].amountMinor)
        assertEquals("u3", txs[1].fromUid)
        assertEquals("u1", txs[1].toUid)
        assertEquals(1000L, txs[1].amountMinor)
        assertTrue(txs.size <= netBalances.size - 1)
    }

    @Test
    fun deterministicId_matchesDartFormat() {
        val id = SettlementRecord.generateDeterministicId(
            groupId = "grp-1",
            fromUid = "u_2",
            toUid = "u_1",
            currency = "try",
            amountMinor = 1500L,
            activityToken = "exp_9",
        )
        assertEquals("stl_grp1_u2_u1_TRY_1500_exp_9", id)
    }

    @Test
    fun deterministicId_staysBoundedUnderRecursiveActivityTokens() {
        var lastSettlementId = "no_stl"
        repeat(25) { step ->
            val activityToken = "10_${step}_550e8400-e29b-41d4-a716-446655440000_$lastSettlementId"
            val nextId = SettlementRecord.generateDeterministicId(
                groupId = "550e8400-e29b-41d4-a716-446655440000",
                fromUid = "JpVBpp3d5sY2DSNOcAk0YTmNVii2",
                toUid = "KpWCqq4e6tZ3ETOPdBl1ZUnOWjj3",
                currency = "TRY",
                amountMinor = 25000L,
                activityToken = activityToken,
            )
            assertTrue("Settlement ID exceeded safe length: ${nextId.length}", nextId.length < 200)
            lastSettlementId = nextId
        }
    }

    @Test
    fun simplifyDebts_emptyAndAllZeroBalances_returnsEmptyList() {
        assertTrue(SettlementEngine.simplifyDebts(emptyMap(), emptyMap(), "TRY").isEmpty())
        assertTrue(
            SettlementEngine.simplifyDebts(
                netBalances = mapOf("u1" to 0L, "u2" to 0L),
                memberNames = mapOf("u1" to "Omer", "u2" to "Ali"),
                currency = "TRY",
            ).isEmpty()
        )
    }

    @Test
    fun simplifyDebts_multiCreditorMultiDebtor_conservesFlowAndZerosEveryBalance() {
        val netBalances = mapOf(
            "c1" to 4500L,
            "c2" to 2500L,
            "d1" to -3000L,
            "d2" to -2500L,
            "d3" to -1500L,
        )
        val names = mapOf(
            "c1" to "C1",
            "c2" to "C2",
            "d1" to "D1",
            "d2" to "D2",
            "d3" to "D3",
        )

        val txs = SettlementEngine.simplifyDebts(netBalances, names, "EUR")
        assertTrue(txs.size <= netBalances.size - 1)
        assertTrue(txs.all { it.currency == "EUR" && it.amountMinor > 0L })

        val residual = netBalances.toMutableMap()
        for (tx in txs) {
            residual[tx.fromUid] = (residual[tx.fromUid] ?: 0L) + tx.amountMinor
            residual[tx.toUid] = (residual[tx.toUid] ?: 0L) - tx.amountMinor
        }
        assertTrue(residual.values.all { it == 0L })
    }

    @Test
    fun simplifyDebts_missingMemberName_fallsBackToMember() {
        val txs = SettlementEngine.simplifyDebts(
            netBalances = mapOf("u1" to 1000L, "u2" to -1000L),
            memberNames = emptyMap(),
            currency = "USD",
        )
        assertEquals(1, txs.size)
        assertEquals("Member", txs[0].fromName)
        assertEquals("Member", txs[0].toName)
    }

    @Test
    fun simplifyDebts_longMinValueDebt_clampsWithoutOverflow() {
        val txs = SettlementEngine.simplifyDebts(
            netBalances = mapOf("u1" to Long.MAX_VALUE, "u2" to Long.MIN_VALUE),
            memberNames = mapOf("u1" to "Creditor", "u2" to "Debtor"),
            currency = "TRY",
        )
        assertEquals(1, txs.size)
        assertEquals(Long.MAX_VALUE, txs[0].amountMinor)
    }

    @Test
    fun settlementRecordAndTransaction_invalidAmountOrSameParties_throwsIllegalArgument() {
        val now = Date()
        try {
            SettlementTransaction("u1", "A", "u2", "B", 0L, "TRY")
            fail("Expected IllegalArgumentException for zero transaction amount")
        } catch (_: IllegalArgumentException) {
        }
        try {
            SettlementTransaction("u1", "A", "u1", "A", 100L, "TRY")
            fail("Expected IllegalArgumentException for same payer/recipient in transaction")
        } catch (_: IllegalArgumentException) {
        }
        try {
            SettlementRecord("id", "g1", "u1", "A", "u2", "B", -5L, "TRY", now, "u1")
            fail("Expected IllegalArgumentException for negative record amount")
        } catch (_: IllegalArgumentException) {
        }
        try {
            SettlementRecord("id", "g1", "u1", "A", "u1", "A", 100L, "TRY", now, "u1")
            fail("Expected IllegalArgumentException for same payer/recipient in record")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun settlementRecord_fromMap_normalizesInvalidAmountsSelfTransferCurrencyAndLegacySettledBy() {
        val parsed = SettlementRecord.fromMap(
            map = mapOf(
                "groupId" to "g1",
                "fromUid" to "u1",
                "toUid" to "u1", // self-transfer sanitized
                "amountMinor" to -200L, // non-positive clamped to 1L
                "currency" to " usd ",
                "settledBy" to "legacy-actor",
            ),
            docId = "doc-fallback-id",
        )
        assertEquals("doc-fallback-id", parsed.id)
        assertEquals("u1", parsed.fromUid)
        assertEquals("unknown_to", parsed.toUid)
        assertEquals(1L, parsed.amountMinor)
        assertEquals("USD", parsed.currency)
        assertEquals("legacy-actor", parsed.createdBy)
        assertEquals("legacy-actor", parsed.settledBy)
    }

    @Test
    fun deterministicId_idempotentForSameInputs_variesWithActivityToken_andHandlesNullOrSpecialChars() {
        val id1 = SettlementRecord.generateDeterministicId("grp-1", "u-2", "u-1", "try", 500L, null)
        val id2 = SettlementRecord.generateDeterministicId("grp-1", "u-2", "u-1", "TRY", 500L, "")
        val id3 = SettlementRecord.generateDeterministicId("grp-1", "u-2", "u-1", "TRY", 500L, "tok_2")
        val idSpecial = SettlementRecord.generateDeterministicId("grp-1", "u-2", "u-1", "TRY", 500L, "a!@#b$%c")

        assertEquals(id1, id2)
        assertTrue(id1.endsWith("_base"))
        assertNotEquals(id1, id3)
        assertTrue(idSpecial.endsWith("_abc"))
    }

    @Test
    fun settlementLifecycle_partialPaymentDoublePaymentAndRevert_updatesBalancesAndSimplifiedTransfersAccurately() {
        val now = Date()
        val members = listOf(
            GroupMember("u1", "Omer", MemberRole.OWNER, now),
            GroupMember("u2", "Ali", MemberRole.MEMBER, now),
        )
        val expense = ExpenseModel(
            id = "e1",
            groupId = "g1",
            title = "Hotel",
            category = ExpenseCategory.FOOD,
            currency = "TRY",
            totalMinor = 10_000L,
            date = now,
            splitMethod = SplitMethod.EQUAL,
            payers = mapOf("u1" to 10_000L),
            participants = listOf("u1", "u2"),
            splits = mapOf("u1" to 5_000L, "u2" to 5_000L),
            createdBy = "u1",
            createdAt = now,
            updatedAt = now,
        )

        fun simplify(settlements: List<SettlementRecord>): List<com.omerfarukay.paysnap.features.settlements.domain.SettlementTransaction> {
            val summary = GroupBalanceCalculator.calculateByCurrency(
                expenses = listOf(expense),
                members = members,
                defaultCurrency = "TRY",
                settlements = settlements,
            ).getValue("TRY").getOrThrow()
            return SettlementEngine.simplifyDebts(
                netBalances = summary.memberBalances.mapValues { it.value.netBalanceMinor },
                memberNames = summary.memberBalances.mapValues { it.value.displayName },
                currency = "TRY",
            )
        }

        // Initial: u2 owes u1 5000
        val initial = simplify(emptyList())
        assertEquals(1, initial.size)
        assertEquals(5_000L, initial[0].amountMinor)

        // 1. Partial payment of 2000 reduces remaining debt to 3000
        val partial = SettlementRecord("s1", "g1", "u2", "Ali", "u1", "Omer", 2_000L, "TRY", now, "u2")
        val afterPartial = simplify(listOf(partial))
        assertEquals(1, afterPartial.size)
        assertEquals("u2", afterPartial[0].fromUid)
        assertEquals(3_000L, afterPartial[0].amountMinor)

        // 2. Full remaining 3000 + accidental duplicate 3000 flips debt direction (u1 now owes u2 3000)
        val settle1 = SettlementRecord("s2", "g1", "u2", "Ali", "u1", "Omer", 3_000L, "TRY", now, "u2")
        val duplicate = SettlementRecord("s3", "g1", "u2", "Ali", "u1", "Omer", 3_000L, "TRY", now, "u2")
        val afterDouble = simplify(listOf(partial, settle1, duplicate))
        assertEquals(1, afterDouble.size)
        assertEquals("u1", afterDouble[0].fromUid)
        assertEquals("u2", afterDouble[0].toUid)
        assertEquals(3_000L, afterDouble[0].amountMinor)

        // 3. Reverting (deleting) the duplicate restores exact settled state
        val afterRevert = simplify(listOf(partial, settle1))
        assertTrue(afterRevert.isEmpty())
    }
}
