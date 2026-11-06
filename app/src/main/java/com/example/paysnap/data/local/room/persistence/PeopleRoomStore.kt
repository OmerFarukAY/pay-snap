package com.example.paysnap.data.local.room.persistence

import androidx.room.withTransaction
import com.example.paysnap.data.local.contract.toDomainState
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.domain.people.PeopleManagementState

/**
 * The safe persistence boundary. No Context, singleton or UI ownership.
 * All readers/writers of complete domain state must use this transaction boundary;
 * direct DAO/raw SQL access does not enforce the domain's cross-table rules.
 */
class PeopleRoomStore(private val database: PaySnapDatabase) {
    private val dao = database.peopleDao()

    suspend fun load(): PeopleManagementState = database.withTransaction {
        readRows().toStorageSnapshot().toDomainState()
    }

    /**
     * Optimistic content comparison inside the same Room transaction as the writes.
     * On conflict, reload and derive a new transition; never silently retry stale state.
     * Exceptions (including cancellation/SQL errors) escape so Room can roll back.
     */
    suspend fun saveTransition(expectedState: PeopleManagementState, nextState: PeopleManagementState) {
        database.withTransaction {
            val current = readRows()
            val plan = planPeopleTransition(current, expectedState, nextState)
            val oldPeople = current.people.associateBy { it.id }
            for (person in plan.newPeople) dao.insertPerson(person)
            for (person in plan.updatedPeople) {
                val old = oldPeople.getValue(person.id)
                if (old.displayName != person.displayName) {
                    check(dao.renamePerson(person.id, person.displayName) == 1) { "Person rename did not update one row." }
                }
                if (old.isActive != person.isActive) {
                    check(dao.setPersonActive(person.id, person.isActive) == 1) { "Person status did not update one row." }
                }
            }
            for (id in plan.deletedGroupIds) check(dao.deleteGroup(id) == 1) { "Group deletion did not affect one row." }
            for (id in plan.newRetiredIds) dao.insertRetiredGroupId(id)
            for (group in plan.newGroups) dao.insertGroup(group)
            for (group in plan.renamedGroups) check(dao.renameGroup(group.id, group.name) == 1) { "Group rename did not update one row." }
            for ((groupId, members) in plan.membershipReplacements) {
                dao.removeGroupMemberships(groupId)
                if (members.isNotEmpty()) dao.insertMemberships(members)
            }
            check(samePeopleState(readRows().toStorageSnapshot().toDomainState(), nextState)) {
                "Stored state does not match the requested transition."
            }
        }
    }

    private suspend fun readRows() = PeopleRoomSnapshot(dao.people(), dao.groups(), dao.memberships(), dao.retiredGroupIds())
}
