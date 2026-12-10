package com.omerfarukay.paysnap.features.settlements

import com.omerfarukay.paysnap.features.settlements.domain.SettlementEngine
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
