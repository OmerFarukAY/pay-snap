package com.omerfarukay.paysnap.features.expenses.data

import com.google.firebase.firestore.Query
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.di.FirebaseProvider
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseSplitEngine
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

interface ExpenseRepository {
    suspend fun addExpense(expense: ExpenseModel)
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
        if (expense.splitMethod == SplitMethod.CUSTOM) {
            ExpenseSplitEngine.validateCustomSplits(expense.totalMinor, expense.splits)
        }
        val firestore = firebaseProvider.requireFirestore()
        try {
            firestore.collection("groups")
                .document(expense.groupId)
                .collection("expenses")
                .document(expense.id)
                .set(expense.toMap())
                .await()
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override suspend fun updateExpense(expense: ExpenseModel) {
        ExpenseSplitEngine.validatePayers(expense.totalMinor, expense.payers)
        if (expense.splitMethod == SplitMethod.CUSTOM) {
            ExpenseSplitEngine.validateCustomSplits(expense.totalMinor, expense.splits)
        }
        val firestore = firebaseProvider.requireFirestore()
        try {
            firestore.collection("groups")
                .document(expense.groupId)
                .collection("expenses")
                .document(expense.id)
                .update(expense.toMap())
                .await()
        } catch (e: Throwable) {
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
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }

    override fun watchGroupExpenses(groupId: String): Flow<List<ExpenseModel>> {
        val firestore = firebaseProvider.firestoreOrNull ?: return flowOf(emptyList())
        return callbackFlow {
            val registration = firestore.collection("groups")
                .document(groupId)
                .collection("expenses")
                .orderBy("date", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val list = snapshot?.documents?.mapNotNull { doc ->
                        doc.data?.let { ExpenseModel.fromMap(it, doc.id) }
                    } ?: emptyList()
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
        } catch (e: Throwable) {
            throw AppException.fromFirebase(e)
        }
    }
}
