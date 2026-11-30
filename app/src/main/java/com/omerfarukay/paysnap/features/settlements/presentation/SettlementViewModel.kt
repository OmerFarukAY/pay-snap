package com.omerfarukay.paysnap.features.settlements.presentation

import androidx.lifecycle.ViewModel
import com.omerfarukay.paysnap.features.settlements.data.SettlementRepository
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SettlementViewModel @Inject constructor(
    private val settlementRepository: SettlementRepository,
) : ViewModel() {

    suspend fun recordSettlement(record: SettlementRecord) {
        settlementRepository.recordSettlement(record)
    }

    suspend fun deleteSettlement(groupId: String, settlementId: String) {
        settlementRepository.deleteSettlement(groupId = groupId, settlementId = settlementId)
    }
}
