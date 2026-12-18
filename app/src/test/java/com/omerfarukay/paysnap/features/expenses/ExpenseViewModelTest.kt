package com.omerfarukay.paysnap.features.expenses

import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.expenses.data.ExpenseRepository
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.expenses.presentation.ExpenseViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.util.Date

class ExpenseViewModelTest {

    private val now = Date()

    private fun sampleExpense(id: String = "exp-1") = ExpenseModel(
        id = id,
        groupId = "grp-1",
        title = "Dinner",
        notes = null,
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

    @Test
    fun addUpdateDeleteExpense_delegatesExactArgumentsToRepository() = runTest {
        val repo = FakeExpenseRepository()
        val viewModel = ExpenseViewModel(repo)
        val created = sampleExpense("exp-1")
        val updated = created.copy(title = "Updated Dinner", totalMinor = 12_000L)

        viewModel.addExpense(created)
        viewModel.updateExpense(updated)
        viewModel.deleteExpense("grp-1", "exp-1")

        assertEquals(listOf(created), repo.addedExpenses)
        assertEquals(listOf(updated), repo.updatedExpenses)
        assertEquals(listOf("grp-1" to "exp-1"), repo.deletedCalls)
    }

    @Test
    fun addUpdateDeleteExpense_propagatesRepositoryErrors() = runTest {
        val expected = AppException("Permission denied", "permission-denied")
        val repo = FakeExpenseRepository(errorToThrow = expected)
        val viewModel = ExpenseViewModel(repo)
        val expense = sampleExpense()

        try {
            viewModel.addExpense(expense)
            fail("Expected AppException from addExpense")
        } catch (e: AppException) {
            assertEquals("permission-denied", e.code)
        }

        try {
            viewModel.updateExpense(expense)
            fail("Expected AppException from updateExpense")
        } catch (e: AppException) {
            assertEquals("permission-denied", e.code)
        }

        try {
            viewModel.deleteExpense("grp-1", "exp-1")
            fail("Expected AppException from deleteExpense")
        } catch (e: AppException) {
            assertEquals("permission-denied", e.code)
        }
    }

    private class FakeExpenseRepository(
        private val errorToThrow: Throwable? = null,
    ) : ExpenseRepository {
        val addedExpenses = mutableListOf<ExpenseModel>()
        val updatedExpenses = mutableListOf<ExpenseModel>()
        val deletedCalls = mutableListOf<Pair<String, String>>()

        override suspend fun addExpense(expense: ExpenseModel) {
            errorToThrow?.let { throw it }
            addedExpenses.add(expense)
        }

        override suspend fun createReceiptExpenseIfAbsentOrMatches(expense: ExpenseModel): Boolean = true

        override suspend fun updateExpense(expense: ExpenseModel) {
            errorToThrow?.let { throw it }
            updatedExpenses.add(expense)
        }

        override suspend fun deleteExpense(groupId: String, expenseId: String) {
            errorToThrow?.let { throw it }
            deletedCalls.add(groupId to expenseId)
        }

        override fun watchGroupExpenses(groupId: String): Flow<List<ExpenseModel>> = emptyFlow()

        override suspend fun getGroupExpenses(groupId: String): List<ExpenseModel> = emptyList()
    }
}
