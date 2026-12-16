package com.omerfarukay.paysnap.features.receipts.presentation

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.expenses.data.ExpenseRepository
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import com.omerfarukay.paysnap.features.receipts.data.local.ReceiptArchiveRepository
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptHandoffPolicy
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSaveOperation
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePayload
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePhase
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSaveScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class ReceiptSplitSaveSession(
    val scope: ReceiptSaveScope,
    val group: GroupModel,
    val members: List<GroupMember>,
    val initialCurrencyCode: String?,
    val receipt: ConfirmedReceipt,
    val imageUri: String?,
    val operation: ReceiptSaveOperation,
) {
    val needsResume: Boolean
        get() = when (operation.state.value.phase) {
            ReceiptSavePhase.DRAFT, ReceiptSavePhase.CONFLICT -> false
            else -> true
        }
}

@HiltViewModel
class ReceiptArchiveViewModel @Inject constructor(
    private val repository: ReceiptArchiveRepository,
    private val expenses: ExpenseRepository,
    private val firebaseProvider: FirebaseProvider,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val mutableSessions = MutableStateFlow<Map<Pair<String, String>, ReceiptSplitSaveSession>>(emptyMap())
    internal val sessions = mutableSessions.asStateFlow()

    internal fun openReceiptSplit(
        scope: ReceiptSaveScope,
        group: GroupModel,
        members: List<GroupMember>,
        initialCurrencyCode: String?,
        receipt: ConfirmedReceipt,
        imageUri: String?,
    ): Boolean {
        if (scope.sessionId.isBlank() || group.id != scope.groupId) return false
        if (!ReceiptHandoffPolicy.hasValidNet(receipt)) return false
        val key = scope.ownerGroup()
        val existing = mutableSessions.value[key]
        if (existing?.needsResume == true) return existing.scope == scope
        if (existing == null && requiresRecoveryNotice(scope.groupId, scope.ownerUid)) return false
        val operation = ReceiptSaveOperation(
            scope = scope,
            isActive = { ownsSession(scope) },
            createCloud = expenses::createReceiptExpenseIfAbsentOrMatches,
            createArchive = { archive, uri -> repository.saveReceiptArchive(archive, uri?.let(Uri::parse)) },
        )
        mutableSessions.value = mutableSessions.value + (key to ReceiptSplitSaveSession(
            scope, group, members.toList(), initialCurrencyCode, receipt, imageUri, operation,
        ))
        return true
    }

    internal fun saveReceipt(session: ReceiptSplitSaveSession, draft: ReceiptSavePayload? = null) {
        val scope = session.scope
        if (mutableSessions.value[scope.ownerGroup()] !== session) return
        if (draft != null && !draft.belongsTo(scope)) return
        savedState[recoveryKey(scope.groupId, scope.ownerUid)] = scope.sessionId
        viewModelScope.launch { session.operation.save(scope, draft) }
    }

    internal fun finishReceipt(session: ReceiptSplitSaveSession): Boolean {
        val scope = session.scope
        if (mutableSessions.value[scope.ownerGroup()] !== session || !ownsSession(scope) ||
            session.operation.state.value.phase != ReceiptSavePhase.COMPLETE
        ) return false
        acknowledgeRecoveryNotice(scope.groupId, scope.ownerUid)
        mutableSessions.value = mutableSessions.value - scope.ownerGroup()
        return true
    }

    internal fun requiresRecoveryNotice(groupId: String, ownerUid: String): Boolean =
        savedState.get<String>(recoveryKey(groupId, ownerUid)) != null

    internal fun acknowledgeRecoveryNotice(groupId: String, ownerUid: String) {
        savedState.remove<String>(recoveryKey(groupId, ownerUid))
    }

    private fun ownsSession(scope: ReceiptSaveScope): Boolean =
        mutableSessions.value[scope.ownerGroup()]?.scope == scope &&
            firebaseProvider.authOrNull?.currentUser?.uid == scope.ownerUid

    private fun ReceiptSaveScope.ownerGroup() = ownerUid to groupId

    private fun recoveryKey(groupId: String, ownerUid: String): String =
        "started_receipt_save_session/$ownerUid/$groupId"

    fun observeReceiptForExpense(expenseId: String): Flow<ArchivedReceiptRecord?> =
        repository.observeReceiptForExpense(expenseId)

    suspend fun deleteReceiptForExpense(expenseId: String) {
        repository.deleteReceiptForExpense(expenseId)
    }

}
