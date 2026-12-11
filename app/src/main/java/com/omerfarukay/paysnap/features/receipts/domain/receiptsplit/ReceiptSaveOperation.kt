package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import java.util.Date

internal data class ReceiptSaveScope(val sessionId: String, val groupId: String, val ownerUid: String)

internal data class ReceiptSavePayload(
    val expense: ExpenseModel,
    val archive: ArchivedReceiptRecord,
    val sourceImageUri: String?,
) {
    fun belongsTo(scope: ReceiptSaveScope): Boolean =
        expense.id == scope.sessionId && archive.expenseId == scope.sessionId &&
            expense.groupId == scope.groupId && archive.groupId == scope.groupId &&
            expense.createdBy == scope.ownerUid && expense.createdAt.time == archive.createdAtEpochMs &&
            expense.currency == archive.currencyCode && expense.totalMinor == archive.finalTotalMinor

    fun frozenCopy(): ReceiptSavePayload = copy(
        expense = expense.copy(
            date = Date(expense.date.time),
            createdAt = Date(expense.createdAt.time),
            updatedAt = Date(expense.updatedAt.time),
            payers = expense.payers.toMap(),
            participants = expense.participants.toList(),
            splits = expense.splits.toMap(),
        ),
        archive = archive.copy(
            items = archive.items.map {
                it.copy(
                    assignedMemberIds = it.assignedMemberIds.toList(),
                    assignedMemberNames = it.assignedMemberNames.toList(),
                )
            },
        ),
    )
}

internal enum class ReceiptSavePhase {
    DRAFT, SAVING, CLOUD_UNCONFIRMED, ARCHIVE_PENDING, CONFLICT, COMPLETE,
}

internal data class ReceiptSaveState(
    val phase: ReceiptSavePhase = ReceiptSavePhase.DRAFT,
    val payload: ReceiptSavePayload? = null,
)

/** In-memory operation. Only a confirmed write permits the archive step. */
internal class ReceiptSaveOperation(
    private val scope: ReceiptSaveScope,
    private val isActive: () -> Boolean,
    private val createCloud: suspend (ExpenseModel) -> Boolean,
    private val createArchive: suspend (ArchivedReceiptRecord, String?) -> Boolean,
) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(ReceiptSaveState())
    val state = mutableState.asStateFlow()
    private var cloudConfirmed = false

    /** A null draft retries the frozen operation. Calls from another session cannot advance it. */
    suspend fun save(caller: ReceiptSaveScope, draft: ReceiptSavePayload? = null) {
        if (caller != scope || !mutex.tryLock()) return
        try {
            val previous = mutableState.value
            if (previous.phase == ReceiptSavePhase.COMPLETE || previous.phase == ReceiptSavePhase.CONFLICT) return
            val payload = previous.payload ?: draft?.takeIf { it.belongsTo(scope) }?.frozenCopy() ?: return
            if (draft != null && draft != payload) return

            mutableState.value = ReceiptSaveState(ReceiptSavePhase.SAVING, payload)
            try {
                if (!isActive()) {
                    setPending(payload)
                    return
                }
                if (!cloudConfirmed) {
                    if (!createCloud(payload.frozenCopy().expense)) {
                        mutableState.value = ReceiptSaveState(ReceiptSavePhase.CONFLICT, payload)
                        return
                    }
                    cloudConfirmed = true
                }
                if (!isActive()) {
                    setPending(payload)
                    return
                }
                val archived = createArchive(payload.frozenCopy().archive, payload.sourceImageUri)
                val phase = if (archived) ReceiptSavePhase.COMPLETE else ReceiptSavePhase.CONFLICT
                mutableState.value = ReceiptSaveState(phase, payload)
            } catch (cancelled: CancellationException) {
                setPending(payload)
                throw cancelled
            } catch (_: Exception) {
                setPending(payload)
            }
        } finally {
            mutex.unlock()
        }
    }

    private fun setPending(payload: ReceiptSavePayload) {
        val phase = if (cloudConfirmed) ReceiptSavePhase.ARCHIVE_PENDING else ReceiptSavePhase.CLOUD_UNCONFIRMED
        mutableState.value = ReceiptSaveState(phase, payload)
    }
}
