package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptItem
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.util.Date

class ReceiptSaveOperationTest {
    @Test
    fun successfulSaveWritesCloudBeforeArchiveAndCompletesOnlyAfterBoth() = runTest {
        val f = Fixture()
        f.archiveWrite = { record, uri ->
            assertEquals(ReceiptSavePhase.SAVING, f.phase)
            assertEquals(f.draft.expense, f.cloudDocuments[record.expenseId])
            assertEquals(f.draft.sourceImageUri, uri)
            f.writeArchive(record)
        }
        f.save()
        assertEquals(listOf("cloud", "archive"), f.calls)
        assertEquals(f.draft.archive, f.archivedRecords.getValue(f.scope.sessionId))
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    @Test
    fun secondTapWhileSavingDoesNotStartAnotherWrite() = runTest {
        val f = Fixture()
        val enteredCloud = CompletableDeferred<Unit>()
        val releaseCloud = CompletableDeferred<Unit>()
        f.cloudWrite = { expense ->
            enteredCloud.complete(Unit)
            releaseCloud.await()
            f.writeCloud(expense)
        }

        val first = async { f.save() }
        enteredCloud.await()
        f.save()
        assertEquals(listOf("cloud"), f.calls)
        releaseCloud.complete(Unit)
        first.await()
        assertEquals(listOf("cloud", "archive"), f.calls)
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    @Test
    fun cloudFailureKeepsOperationUnconfirmedAndDoesNotWriteArchive() = runTest {
        val f = Fixture()
        f.cloudWrite = { throw IOException("cloud call failed") }
        f.save()
        assertEquals(ReceiptSavePhase.CLOUD_UNCONFIRMED, f.phase)
        assertEquals(listOf("cloud"), f.calls)
        assertEquals(f.draft, f.operation.state.value.payload)
    }

    @Test
    fun archiveFailureRetriesOnlyArchiveWithFrozenPayload() = runTest {
        val f = Fixture()
        f.archiveWrite = { _, _ -> throw IOException("archive write failed") }
        f.save()
        assertEquals(ReceiptSavePhase.ARCHIVE_PENDING, f.phase)
        assertEquals(listOf("cloud", "archive"), f.calls)

        f.archiveWrite = { record, _ -> f.writeArchive(record) }
        f.retry()
        assertEquals(listOf("cloud", "archive", "archive"), f.calls)
        assertEquals(listOf(f.draft.archive, f.draft.archive), f.archiveAttempts)
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    @Test
    fun lostCloudAcknowledgementRetriesSameIdentityWithoutCreatingAnotherExpense() = runTest {
        val f = Fixture()
        f.cloudWrite = { expense ->
            f.writeCloud(expense)
            throw IOException("acknowledgement lost")
        }
        f.save()
        assertEquals(ReceiptSavePhase.CLOUD_UNCONFIRMED, f.phase)
        assertEquals(1, f.cloudDocuments.size)
        assertEquals(0, f.archivedRecords.size)

        f.cloudWrite = f::writeCloud
        f.retry()
        assertEquals(1, f.cloudDocuments.size)
        assertEquals(listOf(f.draft.expense, f.draft.expense), f.cloudAttempts)
        assertEquals(listOf("cloud", "cloud", "archive"), f.calls)
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    @Test
    fun failedSaveDoesNotAcceptEditedOrMutatedPayload() = runTest {
        val f = Fixture()
        val splits = f.draft.expense.splits.toMutableMap()
        val createdAt = Date(f.draft.expense.createdAt.time)
        val draft = f.draft.copy(expense = f.draft.expense.copy(splits = splits, createdAt = createdAt))
        f.cloudWrite = { throw IOException("cloud call failed") }
        f.operation.save(f.scope, draft)

        splits["u2"] = 1L
        createdAt.time = 9999
        f.operation.save(f.scope, draft)
        assertEquals(listOf("cloud"), f.calls)

        f.cloudWrite = f::writeCloud
        f.retry()
        val saved = f.cloudDocuments.getValue(f.scope.sessionId)
        assertEquals(1000L, saved.createdAt.time)
        assertEquals(mapOf("u2" to 120L), saved.splits)
        assertEquals(f.draft.archive.createdAtEpochMs, saved.createdAt.time)
        assertEquals(saved.totalMinor, f.archivedRecords.getValue(f.scope.sessionId).finalTotalMinor)
    }

    @Test
    fun guestPayerRetryKeepsOneExpenseAndTheAuthenticatedOwner() = runTest {
        val f = Fixture()
        val guest = "guest:12345678-0000-4000-8000-000000000001"
        val original = f.draft.expense
        val expense = original.copy(
            payers = mapOf(guest to original.totalMinor),
            participants = listOf(guest),
            splits = mapOf(guest to original.totalMinor),
        )
        f.cloudWrite = {
            f.writeCloud(it)
            throw IOException("acknowledgement lost")
        }
        f.operation.save(f.scope, f.draft.copy(expense = expense))
        f.cloudWrite = f::writeCloud
        f.retry()
        assertEquals(listOf(expense, expense), f.cloudAttempts)
        assertEquals(expense, f.cloudDocuments.values.single())
        assertEquals(f.scope.ownerUid, expense.createdBy)
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    @Test
    fun completedSaveIsNotRepeated() = runTest {
        val f = Fixture()
        f.save()
        f.save()
        f.retry()
        assertEquals(listOf("cloud", "archive"), f.calls)
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    @Test
    fun changedScopeAndInvalidDraftCannotWrite() = runTest {
        val f = Fixture()
        f.operation.save(f.scope.copy(ownerUid = "other"), f.draft)
        f.operation.save(f.scope.copy(groupId = "other"), f.draft)
        f.operation.save(f.scope.copy(sessionId = "other"), f.draft)
        f.operation.save(f.scope, f.draft.copy(archive = f.draft.archive.copy(groupId = "other")))
        f.operation.save(f.scope, f.draft.copy(archive = f.draft.archive.copy(currencyCode = "USD")))
        assertEquals(emptyList<String>(), f.calls)
        assertEquals(ReceiptSavePhase.DRAFT, f.phase)
        assertNull(f.operation.state.value.payload)
    }

    @Test
    fun accountSwitchAfterCloudConfirmationBlocksArchiveUntilOriginalScopeIsActive() = runTest {
        val f = Fixture()
        f.cloudWrite = { expense ->
            f.active = false
            f.writeCloud(expense)
        }
        f.save()
        f.retry()
        assertEquals(listOf("cloud"), f.calls)
        assertEquals(ReceiptSavePhase.ARCHIVE_PENDING, f.phase)

        f.active = true
        f.retry()
        assertEquals(listOf("cloud", "archive"), f.calls)
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    @Test
    fun cloudConflictKeepsExistingContentAndNeverWritesArchive() = runTest {
        val f = Fixture()
        val other = f.draft.expense.copy(title = "Existing")
        f.cloudDocuments[f.scope.sessionId] = other
        f.save()
        f.retry()
        assertEquals(other, f.cloudDocuments.getValue(f.scope.sessionId))
        assertEquals(listOf("cloud"), f.calls)
        assertEquals(ReceiptSavePhase.CONFLICT, f.phase)
    }

    @Test
    fun archiveConflictKeepsExistingContentAndDoesNotReportSuccess() = runTest {
        val f = Fixture()
        val other = f.draft.archive.copy(merchantName = "Existing")
        f.archivedRecords[f.scope.sessionId] = other
        f.save()
        f.retry()
        assertEquals(other, f.archivedRecords.getValue(f.scope.sessionId))
        assertEquals(listOf("cloud", "archive"), f.calls)
        assertEquals(ReceiptSavePhase.CONFLICT, f.phase)
    }

    @Test
    fun cancelledCloudCallLeavesOutcomeUnconfirmedAndKeepsIdentity() = runTest {
        val f = Fixture()
        val enteredCloud = CompletableDeferred<Unit>()
        f.cloudWrite = {
            enteredCloud.complete(Unit)
            CompletableDeferred<Boolean>().await()
        }
        val first = async { f.save() }
        enteredCloud.await()
        first.cancelAndJoin()
        assertEquals(ReceiptSavePhase.CLOUD_UNCONFIRMED, f.phase)

        f.cloudWrite = f::writeCloud
        f.retry()
        assertEquals(listOf(f.draft.expense, f.draft.expense), f.cloudAttempts)
        assertEquals(ReceiptSavePhase.COMPLETE, f.phase)
    }

    private class Fixture {
        val scope = ReceiptSaveScope("session", "group", "u1")
        val draft = ReceiptSavePayload(
            expense = ExpenseModel(
                id = scope.sessionId,
                groupId = scope.groupId,
                title = "Lunch",
                category = ExpenseCategory.FOOD,
                currency = "TRY",
                totalMinor = 120L,
                date = Date(1000),
                splitMethod = SplitMethod.CUSTOM,
                payers = mapOf("u1" to 120L),
                participants = listOf("u2"),
                splits = mapOf("u2" to 120L),
                createdBy = scope.ownerUid,
                createdAt = Date(1000),
                updatedAt = Date(1000),
            ),
            archive = ArchivedReceiptRecord(
                expenseId = scope.sessionId,
                groupId = scope.groupId,
                merchantName = "Lunch",
                currencyCode = "TRY",
                grossTotalMinor = 100L,
                discountMinor = 0L,
                discountLabel = null,
                adjustmentMinor = 20L,
                adjustmentLabel = "Tip",
                finalTotalMinor = 120L,
                detectedTotalMinor = 100L,
                imagePath = null,
                aiInsightNote = null,
                createdAtEpochMs = 1000,
                items = listOf(ArchivedReceiptItem("item", "Lunch", 3, 100L, listOf("u2"), listOf("Guest"))),
            ),
            sourceImageUri = "content://test/receipt",
        )
        val calls = mutableListOf<String>()
        val cloudAttempts = mutableListOf<ExpenseModel>()
        val archiveAttempts = mutableListOf<ArchivedReceiptRecord>()
        val cloudDocuments = mutableMapOf<String, ExpenseModel>()
        val archivedRecords = mutableMapOf<String, ArchivedReceiptRecord>()
        var active = true
        var cloudWrite: suspend (ExpenseModel) -> Boolean = ::writeCloud
        var archiveWrite: suspend (ArchivedReceiptRecord, String?) -> Boolean = { record, _ -> writeArchive(record) }

        val operation = ReceiptSaveOperation(
            scope = scope,
            isActive = { active },
            createCloud = {
                calls.add("cloud")
                cloudAttempts.add(it)
                cloudWrite(it)
            },
            createArchive = { record, uri ->
                calls.add("archive")
                archiveAttempts.add(record)
                archiveWrite(record, uri)
            },
        )
        val phase get() = operation.state.value.phase

        suspend fun save() = operation.save(scope, draft)
        suspend fun retry() = operation.save(scope)

        fun writeCloud(expense: ExpenseModel): Boolean =
            cloudDocuments.putIfAbsent(expense.id, expense)?.let { it == expense } ?: true

        fun writeArchive(receipt: ArchivedReceiptRecord): Boolean =
            archivedRecords.putIfAbsent(receipt.expenseId, receipt)?.let { it == receipt } ?: true
    }
}
