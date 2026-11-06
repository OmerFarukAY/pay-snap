package com.example.paysnap.ui.people.integration

import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.data.local.room.persistence.PeopleStateConflictException
import com.example.paysnap.domain.people.PeopleManagement
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.groups.GroupActionResult
import com.example.paysnap.ui.people.PeopleActionResult
import com.example.paysnap.ui.people.PeopleFilter
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** Internal test seam, not a second persistence implementation in production. */
internal interface PeopleGroupsStorage {
    suspend fun load(): PeopleManagementState
    suspend fun saveTransition(expected: PeopleManagementState, next: PeopleManagementState)
}

private class RoomPeopleGroupsStorage(private val store: PeopleRoomStore) : PeopleGroupsStorage {
    override suspend fun load() = store.load()
    override suspend fun saveTransition(expected: PeopleManagementState, next: PeopleManagementState) =
        store.saveTransition(expected, next)
}

/**
 * Owns one child coroutine and serial request queue, never the injected database/owner scope.
 * Commands execute off Main by default. An accepted command is not cancelled by cancelling
 * its returned observation Deferred; cancel the owner scope or close() to stop this holder.
 * Recreate and load after owner cancellation; no completion publication is promised then.
 */
class PeopleGroupsCoordinator internal constructor(
    private val storage: PeopleGroupsStorage,
    ownerScope: CoroutineScope,
    private val management: PeopleManagement = PeopleManagement(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO
) : AutoCloseable {
    // Transient UI restoration key, NOT a person/group ID and never written to Room.
    internal val uiSessionId: String = UUID.randomUUID().toString()

    constructor(
        store: PeopleRoomStore,
        ownerScope: CoroutineScope,
        management: PeopleManagement = PeopleManagement(),
        dispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(RoomPeopleGroupsStorage(store), ownerScope, management, dispatcher)

    private enum class Target { PEOPLE, GROUPS }
    private sealed class Command {
        val reply = CompletableDeferred<PeopleGroupsOutcome>()
        class Load : Command()
        class Mutation(
            val target: Target,
            val generation: Long,
            val change: (PeopleManagementState) -> PeopleManagementState
        ) : Command()
    }

    private val mutableState = MutableStateFlow(PeopleGroupsIntegrationState())
    val state: StateFlow<PeopleGroupsIntegrationState> = mutableState.asStateFlow()
    private val job = SupervisorJob(ownerScope.coroutineContext[Job])
    private val scope = CoroutineScope(ownerScope.coroutineContext + job + dispatcher)
    private val commands = Channel<Command>(Channel.UNLIMITED, onUndeliveredElement = { it.reply.cancel() })
    private val worker = scope.launch {
        try {
            for (command in commands) {
                try {
                    when (command) {
                        is Command.Load -> load(command)
                        is Command.Mutation -> mutate(command)
                    }
                } finally {
                    if (!command.reply.isCompleted) command.reply.cancel()
                }
            }
        } finally { commands.cancel() }
    }

    init { worker.invokeOnCompletion { commands.cancel() } }
    val initialLoad: Deferred<PeopleGroupsOutcome> = submit(Command.Load())

    fun reload(): Deferred<PeopleGroupsOutcome> = submit(Command.Load())
    fun setPeopleQuery(query: String) { mutableState.update { it.copy(peopleQuery = query) } }
    fun setPeopleFilter(filter: PeopleFilter) { mutableState.update { it.copy(peopleFilter = filter) } }
    fun setGroupQuery(query: String) { mutableState.update { it.copy(groupQuery = query) } }

    fun addPerson(name: String) = mutation(Target.PEOPLE) { management.createPerson(it, name) }
    fun renamePerson(id: String, name: String) = mutation(Target.PEOPLE) { management.renamePerson(it, id, name) }
    fun setPersonActive(id: String, active: Boolean) = mutation(Target.PEOPLE) {
        if (active) management.activatePerson(it, id) else management.deactivatePerson(it, id)
    }

    fun createGroup(name: String, memberIds: List<String>): Deferred<PeopleGroupsOutcome> {
        val detached = memberIds.toList()
        return mutation(Target.GROUPS) { management.createGroup(it, name, detached) }
    }
    fun renameGroup(id: String, name: String) = mutation(Target.GROUPS) { management.renameGroup(it, id, name) }
    fun deleteGroup(id: String) = mutation(Target.GROUPS) { management.deleteGroup(it, id) }
    fun setGroupMembers(id: String, orderedMemberIds: List<String>): Deferred<PeopleGroupsOutcome> {
        val detached = orderedMemberIds.toList()
        return mutation(Target.GROUPS) { replaceGroupMembership(it, id, detached) }
    }

    private fun mutation(target: Target, change: (PeopleManagementState) -> PeopleManagementState) =
        submit(Command.Mutation(target, state.value.generation, change))

    private fun submit(command: Command): Deferred<PeopleGroupsOutcome> {
        if (commands.trySend(command).isFailure) command.reply.cancel(CancellationException("Coordinator is closed."))
        return command.reply
    }

    private suspend fun load(command: Command.Load) {
        mutableState.update { it.copy(isLoading = true, problem = null) }
        try {
            val loaded = storage.load()
            currentCoroutineContext().ensureActive()
            mutableState.update {
                it.copy(snapshot = loaded, isLoading = false, loadFailed = false, problem = null,
                    generation = it.generation + if (it.snapshot == null) 0 else 1)
            }
            command.reply.complete(PeopleGroupsOutcome(true))
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            failLoad(command)
        } catch (_: Exception) { failLoad(command) }
    }

    private fun failLoad(command: Command.Load) {
        mutableState.update { it.copy(isLoading = false, loadFailed = true, problem = PeopleGroupsProblem.LOAD_FAILED) }
        command.reply.complete(PeopleGroupsOutcome(false, PeopleGroupsProblem.LOAD_FAILED))
    }

    private suspend fun mutate(command: Command.Mutation) {
        val before = state.value
        val expected = before.snapshot
        if (expected == null || before.loadFailed) {
            finish(command, PeopleGroupsProblem.NOT_LOADED)
            return
        }
        // Requests queued before a reload/conflict must not silently overwrite the refreshed data.
        if (command.generation != before.generation) {
            finish(command, PeopleGroupsProblem.STALE_REQUEST)
            return
        }
        mutableState.update { it.copy(isSaving = true, problem = null) }
        val next = try { command.change(expected) }
        catch (_: IllegalArgumentException) {
            finish(command, PeopleGroupsProblem.INVALID_INPUT)
            return
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            finish(command, PeopleGroupsProblem.CANCELLED)
            return
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            finish(command, PeopleGroupsProblem.SAVE_FAILED)
            return
        }
        try {
            storage.saveTransition(expected, next)
            currentCoroutineContext().ensureActive()
            finish(command, null, snapshot = next)
        } catch (_: PeopleStateConflictException) {
            recover(command, PeopleGroupsProblem.CONFLICT)
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive() // A dead owner has no UI completion guarantee.
            recover(command, PeopleGroupsProblem.CANCELLED)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            finish(command, PeopleGroupsProblem.SAVE_FAILED)
        }
    }

    private suspend fun recover(command: Command.Mutation, problem: PeopleGroupsProblem) {
        try {
            val loaded = storage.load()
            currentCoroutineContext().ensureActive()
            finish(command, problem, snapshot = loaded, invalidateQueued = true)
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            finish(command, PeopleGroupsProblem.RELOAD_FAILED, readFailed = true, invalidateQueued = true)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            finish(command, PeopleGroupsProblem.RELOAD_FAILED, readFailed = true, invalidateQueued = true)
        }
    }

    /** Snapshot + completion publish atomically; query updates made during IO are preserved. */
    private fun finish(
        command: Command.Mutation,
        problem: PeopleGroupsProblem?,
        snapshot: PeopleManagementState? = null,
        readFailed: Boolean = false,
        invalidateQueued: Boolean = false
    ) {
        val succeeded = problem == null
        mutableState.update {
            it.copy(snapshot = snapshot ?: it.snapshot, isSaving = false, loadFailed = it.loadFailed || readFailed,
                problem = problem,
                peopleResult = if (command.target == Target.PEOPLE) PeopleActionResult(Math.incrementExact(it.peopleResult?.sequence ?: 0L), succeeded) else it.peopleResult,
                groupResult = if (command.target == Target.GROUPS) GroupActionResult(Math.incrementExact(it.groupResult?.sequence ?: 0L), succeeded) else it.groupResult,
                generation = it.generation + if (invalidateQueued) 1 else 0)
        }
        command.reply.complete(PeopleGroupsOutcome(succeeded, problem))
    }

    override fun close() {
        commands.cancel()
        job.cancel()
    }
}
