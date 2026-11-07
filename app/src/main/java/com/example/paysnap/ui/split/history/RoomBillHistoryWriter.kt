package com.example.paysnap.ui.split.history

import androidx.room.withTransaction
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.persistence.BillHistoryStore
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.history.BillHistoryRecord
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator

/** Borrows the Activity owner's database; never creates or closes a connection. */
internal class RoomBillHistoryWriter(
    private val database: PaySnapDatabase,
    private val coordinator: PeopleGroupsCoordinator
) {
    suspend fun save(request: BillHistorySaveRequest, record: BillHistoryRecord) {
        database.withTransaction {
            val history = BillHistoryStore(database)
            val existing = history.getById(record.id)
            if (existing != null) {
                // Reconcile a retry after an uncertain acknowledgement, without replacing history.
                check(sameHistorySnapshot(existing, record)) { "History ID collision." }
            } else {
                val source = coordinator.state.value
                require(!source.isLoading && !source.loadFailed && !source.isSaving)
                // The validation and insertion share one write transaction, including other writers.
                require(request.isCurrent(PeopleRoomStore(database).load()))
                history.save(record)
            }
        }
    }
}
