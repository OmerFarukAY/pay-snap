package com.omerfarukay.paysnap.features.expenses.data

import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.omerfarukay.paysnap.BuildConfig
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseSplitEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

interface ExpenseRepository {
    suspend fun addExpense(expense: ExpenseModel)
    suspend fun createReceiptExpenseIfAbsentOrMatches(expense: ExpenseModel): Boolean
    suspend fun updateExpense(expense: ExpenseModel)
    suspend fun deleteExpense(groupId: String, expenseId: String)
    fun watchGroupExpenses(groupId: String): Flow<List<ExpenseModel>>
    suspend fun getGroupExpenses(groupId: String): List<ExpenseModel>
}

@Singleton
class FirestoreExpenseRepository @Inject constructor(
    private val firebaseProvider: FirebaseProvider,
) : ExpenseRepository {

    override suspend fun addExpense(expense: ExpenseModel) {
        ExpenseSplitEngine.validatePayers(expense.totalMinor, expense.payers)
        ExpenseSplitEngine.validateCustomSplits(expense.totalMinor, expense.splits)
        val firestore = firebaseProvider.requireFirestore()
        try {
            firestore.collection("groups")
                .document(expense.groupId)
                .collection("expenses")
                .document(expense.id)
                .set(expense.toMap())
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun createReceiptExpenseIfAbsentOrMatches(expense: ExpenseModel): Boolean {
        ExpenseSplitEngine.validatePayers(expense.totalMinor, expense.payers)
        ExpenseSplitEngine.validateCustomSplits(expense.totalMinor, expense.splits)
        val firestore = firebaseProvider.requireFirestore()
        val ref = firestore.collection("groups").document(expense.groupId)
            .collection("expenses").document(expense.id)
        val payload = expense.toMap()
        return firestore.runTransaction { transaction ->
            check(firebaseProvider.requireAuth().currentUser?.uid == expense.createdBy)
            val existing = transaction.get(ref)
            check(firebaseProvider.requireAuth().currentUser?.uid == expense.createdBy)
            if (existing.exists()) {
                existing.data == payload
            } else {
                transaction.set(ref, payload)
                true
            }
        }.await()
    }

    override suspend fun updateExpense(expense: ExpenseModel) {
        ExpenseSplitEngine.validatePayers(expense.totalMinor, expense.payers)
        ExpenseSplitEngine.validateCustomSplits(expense.totalMinor, expense.splits)
        val firestore = firebaseProvider.requireFirestore()
        try {
            val payload = expense.toMap().toMutableMap()
            if (expense.notes.isNullOrEmpty()) {
                payload["notes"] = FieldValue.delete()
            }
            firestore.collection("groups")
                .document(expense.groupId)
                .collection("expenses")
                .document(expense.id)
                .update(payload)
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun deleteExpense(groupId: String, expenseId: String) {
        val firestore = firebaseProvider.requireFirestore()
        try {
            firestore.collection("groups")
                .document(groupId)
                .collection("expenses")
                .document(expenseId)
                .delete()
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    override fun watchGroupExpenses(groupId: String): Flow<List<ExpenseModel>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        return callbackFlow {
            var hasEmitted = false
            val registration = firestore.collection("groups")
                .document(groupId)
                .collection("expenses")
                .orderBy("date", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        recordNonFatal(error)
                        Log.w("FirestoreExpenseRepo", "watchGroupExpenses error: ${error.message}")
                        // Do not wipe previously loaded expenses on transient/permission error
                        if (!hasEmitted) {
                            hasEmitted = true
                            trySend(emptyList())
                        }
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents?.mapNotNull { doc ->
                        doc.data?.let { ExpenseModel.fromMap(it, doc.id) }
                    } ?: emptyList()
                    hasEmitted = true
                    trySend(list)
                }
            awaitClose { registration.remove() }
        }
    }

    override suspend fun getGroupExpenses(groupId: String): List<ExpenseModel> {
        val firestore = firebaseProvider.requireFirestore()
        return try {
            val snapshot = firestore.collection("groups")
                .document(groupId)
                .collection("expenses")
                .orderBy("date", Query.Direction.DESCENDING)
                .get()
                .await()
            snapshot.documents.mapNotNull { doc ->
                doc.data?.let { ExpenseModel.fromMap(it, doc.id) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            recordNonFatal(e)
            throw AppException.fromFirebase(e)
        }
    }

    private fun recordNonFatal(error: Throwable) {
        if (!BuildConfig.DEBUG) {
            runCatching { FirebaseCrashlytics.getInstance().recordException(error) }
        }
    }
}
