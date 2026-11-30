package com.omerfarukay.paysnap.features.receipts.domain.calculator

/** Allocation operations. Every edit validates a new state before returning it. */
object ItemAssignmentCalculator {

    /**
     * Assigns or moves a whole line to a participant. Repeating the same assignment
     * returns the existing state. Throws IllegalArgumentException for unknown IDs.
     */
    fun assign(
        state: ItemAssignmentState,
        lineItemId: String,
        participantId: String
    ): ItemAssignmentState {
        val items = state.lineItems
        val participants = state.participants
        require(items.any { it.id == lineItemId }) { "Unknown line item ID." }
        require(participants.any { it.id == participantId }) { "Unknown participant ID." }
        val allocation = state.allocations[lineItemId]
        require(allocation == null || allocation is ItemAllocation.Whole) {
            "Reset the line or explicitly replace its allocation before changing modes."
        }
        return replaceAllocation(state, lineItemId, ItemAllocation.Whole(participantId))
    }

    /**
     * Removes a line's assignment. An already unassigned line is unchanged.
     * Throws IllegalArgumentException if the line does not exist.
     */
    fun unassign(state: ItemAssignmentState, lineItemId: String): ItemAssignmentState {
        val items = state.lineItems
        require(items.any { it.id == lineItemId }) { "Unknown line item ID." }
        val allocations = state.allocations
        if (lineItemId !in allocations) return state

        return ItemAssignmentState(state.participants, items, allocations = allocations - lineItemId)
    }

    /** Replaces the shared membership; rounding always follows state participant order. */
    fun shareEqually(
        state: ItemAssignmentState,
        lineItemId: String,
        participantIds: List<String>
    ): ItemAssignmentState {
        requireMode(state, lineItemId) { it is ItemAllocation.Shared }
        return replaceAllocation(state, lineItemId, ItemAllocation.Shared(participantIds))
    }

    /** Replaces the complete quantity map. Zero is invalid; remove the entry to clear it. */
    fun allocateQuantities(
        state: ItemAssignmentState,
        lineItemId: String,
        quantitiesByParticipant: Map<String, Int>
    ): ItemAssignmentState {
        requireMode(state, lineItemId) { it is ItemAllocation.Quantities }
        return replaceAllocation(state, lineItemId, ItemAllocation.Quantities(quantitiesByParticipant))
    }

    /** Adds shared membership once; adding an existing person is idempotent. */
    fun addSharedParticipant(
        state: ItemAssignmentState,
        lineItemId: String,
        participantId: String
    ): ItemAssignmentState {
        requireMode(state, lineItemId) { it is ItemAllocation.Shared }
        val current = state.allocations[lineItemId] as? ItemAllocation.Shared
        val ids = current?.participantIds.orEmpty()
        return shareEqually(state, lineItemId, if (participantId in ids) ids else ids + participantId)
    }

    /** Sets a person's absolute positive unit count, supporting both increases and decreases. */
    fun setAssignedQuantity(
        state: ItemAssignmentState,
        lineItemId: String,
        participantId: String,
        quantity: Int
    ): ItemAssignmentState {
        requireMode(state, lineItemId) { it is ItemAllocation.Quantities }
        val current = state.allocations[lineItemId] as? ItemAllocation.Quantities
        return allocateQuantities(
            state, lineItemId, current?.quantitiesByParticipant.orEmpty() + (participantId to quantity)
        )
    }

    /** Removes one person's allocation in any mode. Removing the last owner clears the line. */
    fun removeParticipantAssignment(
        state: ItemAssignmentState,
        lineItemId: String,
        participantId: String
    ): ItemAssignmentState {
        require(state.lineItems.any { it.id == lineItemId }) { "Unknown line item ID." }
        require(state.participants.any { it.id == participantId }) { "Unknown participant ID." }
        return when (val allocation = state.allocations[lineItemId]) {
            null -> state
            is ItemAllocation.Whole -> if (allocation.participantId == participantId) {
                unassign(state, lineItemId)
            } else state
            is ItemAllocation.Shared -> {
                val ids = allocation.participantIds - participantId
                if (ids.isEmpty()) unassign(state, lineItemId) else shareEqually(state, lineItemId, ids)
            }
            is ItemAllocation.Quantities -> {
                val counts = allocation.quantitiesByParticipant - participantId
                if (counts.isEmpty()) unassign(state, lineItemId) else allocateQuantities(state, lineItemId, counts)
            }
        }
    }

    /**
     * Explicitly replaces ALL owners/counts and can switch allocation modes. Normal
     * setters reject cross-mode edits to prevent implicit loss of previous assignments.
     * Validation failure leaves the input state intact. unassign resets the whole line.
     */
    fun replaceAllocation(
        state: ItemAssignmentState,
        lineItemId: String,
        allocation: ItemAllocation
    ): ItemAssignmentState {
        require(state.lineItems.any { it.id == lineItemId }) { "Unknown line item ID." }
        val candidate = ItemAssignmentState(
            state.participants, state.lineItems, allocations = state.allocations + (lineItemId to allocation)
        )
        return if (candidate.allocations == state.allocations) state else candidate
    }

    private fun requireMode(
        state: ItemAssignmentState,
        lineItemId: String,
        accepts: (ItemAllocation) -> Boolean
    ) {
        require(state.lineItems.any { it.id == lineItemId }) { "Unknown line item ID." }
        val current = state.allocations[lineItemId]
        require(current == null || accepts(current)) {
            "Reset the line or explicitly replace its allocation before changing modes."
        }
    }
}
