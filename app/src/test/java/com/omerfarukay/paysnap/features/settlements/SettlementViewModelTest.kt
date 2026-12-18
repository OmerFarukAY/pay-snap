package com.omerfarukay.paysnap.features.settlements

import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.settlements.data.SettlementRepository
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import com.omerfarukay.paysnap.features.settlements.presentation.SettlementViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.util.Date

class SettlementViewModelTest {

    private val now = Date()

    private fun sampleSettlement(id: String = "stl-1") = SettlementRecord(
        id = id,
        groupId = "grp-1",
        fromUid = "u2",
        fromName = "Ali",
        toUid = "u1",
        toName = "Omer",
        amountMinor = 5_000L,
        currency = "TRY",
        settledAt = now,
        createdBy = "u2",
    )

    @Test
    fun recordAndDeleteSettlement_delegatesExactArgumentsToRepository() = runTest {
        val repo = FakeSettlementRepository()
        val viewModel = SettlementViewModel(repo)
        val record = sampleSettlement()

        viewModel.recordSettlement(record)
        viewModel.deleteSettlement("grp-1", "stl-1")

        assertEquals(listOf(record), repo.recordedSettlements)
        assertEquals(listOf("grp-1" to "stl-1"), repo.deletedCalls)
    }

    @Test
    fun recordAndDeleteSettlement_propagatesRepositoryErrors() = runTest {
        val expected = AppException("Failed to record settlement", "settlement-record-failed")
        val repo = FakeSettlementRepository(errorToThrow = expected)
        val viewModel = SettlementViewModel(repo)

        try {
            viewModel.recordSettlement(sampleSettlement())
            fail("Expected AppException from recordSettlement")
        } catch (e: AppException) {
            assertEquals("settlement-record-failed", e.code)
        }

        try {
            viewModel.deleteSettlement("grp-1", "stl-1")
            fail("Expected AppException from deleteSettlement")
        } catch (e: AppException) {
            assertEquals("settlement-record-failed", e.code)
        }
    }

    private class FakeSettlementRepository(
        private val errorToThrow: Throwable? = null,
    ) : SettlementRepository {
        val recordedSettlements = mutableListOf<SettlementRecord>()
        val deletedCalls = mutableListOf<Pair<String, String>>()

        override fun watchGroupSettlements(groupId: String): Flow<List<SettlementRecord>> = emptyFlow()

        override suspend fun recordSettlement(settlement: SettlementRecord) {
            errorToThrow?.let { throw it }
            recordedSettlements.add(settlement)
        }

        override suspend fun deleteSettlement(groupId: String, settlementId: String) {
            errorToThrow?.let { throw it }
            deletedCalls.add(groupId to settlementId)
        }
    }
}
