package com.omerfarukay.paysnap.features.expenses.presentation

import androidx.lifecycle.ViewModel
import com.omerfarukay.paysnap.features.expenses.data.ExpenseRepository
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ExpenseViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {

    suspend fun addExpense(expense: ExpenseModel) {
        expenseRepository.addExpense(expense)
    }

    suspend fun updateExpense(expense: ExpenseModel) {
        expenseRepository.updateExpense(expense)
    }

    suspend fun deleteExpense(groupId: String, expenseId: String) {
        expenseRepository.deleteExpense(groupId = groupId, expenseId = expenseId)
    }
}
