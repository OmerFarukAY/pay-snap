package com.example.paysnap.ui.people.app

import android.content.Context
import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.database.PaySnapDatabaseFactory
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.data.local.room.persistence.BillHistoryStore
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator
import com.example.paysnap.ui.split.history.BillHistorySaver
import com.example.paysnap.ui.split.history.BillHistoryListLoader
import com.example.paysnap.ui.split.history.BillHistoryDetailController
import com.example.paysnap.ui.split.history.RoomBillHistoryWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface PeopleGroupsAppState {
    data object Opening : PeopleGroupsAppState
    data object Unavailable : PeopleGroupsAppState
    data class Ready(val coordinator: PeopleGroupsCoordinator, val history: BillHistorySaver,
                     val historyList: BillHistoryListLoader, val historyDetails: BillHistoryDetailController) : PeopleGroupsAppState
}

/**
 * Activity-scoped owner, retained across configuration and screen changes.
 * The complete database/coordinator lifetime runs on IO. coroutineScope joins the
 * coordinator's children (including a cancelled transaction) before the database closes.
 * No Activity Context, global database, destructive fallback or main-thread queries.
 */
class PeopleGroupsAppViewModel internal constructor(
    private val openDatabase: () -> PaySnapDatabase
) : ViewModel() {
    private val owner = SupervisorJob()
    private val scope = CoroutineScope(owner + Dispatchers.IO)
    private val mutableState = MutableStateFlow<PeopleGroupsAppState>(PeopleGroupsAppState.Opening)
    val state = mutableState.asStateFlow()

    init { openSession() }

    @MainThread
    fun retryOpening() {
        if (!owner.isActive || state.value != PeopleGroupsAppState.Unavailable) return
        mutableState.value = PeopleGroupsAppState.Opening
        openSession()
    }

    private fun openSession() {
        scope.launch {
            try {
                val database = openDatabase()
                try {
                    coroutineScope {
                        val coordinator = PeopleGroupsCoordinator(PeopleRoomStore(database), this)
                        try {
                            val writer = RoomBillHistoryWriter(database, coordinator)
                            val history = BillHistorySaver(this, writer::save)
                            val store = BillHistoryStore(database)
                            val historyList = BillHistoryListLoader(this, store::listRecentBefore, store::searchRecent)
                            val historyDetails = BillHistoryDetailController(this, store::getById, store::deleteById)
                            mutableState.value = PeopleGroupsAppState.Ready(coordinator, history, historyList, historyDetails)
                            awaitCancellation()
                        } finally {
                            coordinator.close()
                        }
                    }
                } finally {
                    database.close()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Never expose paths, SQL or exception text to the user.
                mutableState.value = PeopleGroupsAppState.Unavailable
            }
        }
    }

    override fun onCleared() {
        scope.cancel() // Non-blocking: the IO coroutine owns orderly shutdown.
    }

    internal suspend fun awaitClosed() { owner.join() }

    companion object {
        const val DATABASE_NAME = "paysnap.db"

        fun factory(context: Context, databaseName: String = DATABASE_NAME): ViewModelProvider.Factory {
            val applicationContext = context.applicationContext
            return factory {
                PaySnapDatabaseFactory.create(applicationContext, databaseName)
            }
        }

        /** Standard ViewModelStore injection lets Activity tests use their own database. */
        internal fun factory(openDatabase: () -> PaySnapDatabase): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass == PeopleGroupsAppViewModel::class.java)
                    @Suppress("UNCHECKED_CAST")
                    return PeopleGroupsAppViewModel(openDatabase) as T
                }
            }
    }
}
