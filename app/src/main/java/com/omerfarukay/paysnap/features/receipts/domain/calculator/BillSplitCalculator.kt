package com.omerfarukay.paysnap.features.receipts.domain.calculator

/** Pure Kotlin calculations for splitting a bill, independent of Android and storage. */
object BillSplitCalculator {

    /**
     * Splits [totalKurus] equally while preserving the supplied participant order.
     * The first `totalKurus % participants.size` participants receive one extra kurus.
     * Shares sum exactly to the original total and differ by at most one kurus.
     *
     * Supports every non-negative Long, including [Long.MAX_VALUE]. Division and
     * remainder avoid intermediate multiplication or addition of the total. If an
     * extra kurus is needed, there are at least two participants, so base + 1 is safe.
     * Runs in O(n) time and space, where n is the number of participants.
     *
     * @throws IllegalArgumentException if the total is negative, the list is empty,
     * or participant IDs are repeated.
     */
    fun splitEqually(
        totalKurus: Long,
        participants: List<SplitParticipant>
    ): List<PersonShare> {
        require(totalKurus >= 0L) { "Total amount must not be negative." }
        require(participants.isNotEmpty()) { "At least one participant is required." }

        val orderedParticipants = participants.toList()
        val participantIds = HashSet<String>()
        for (participant in orderedParticipants) {
            require(participantIds.add(participant.id)) { "Participant IDs must be unique." }
        }

        val count = orderedParticipants.size.toLong()
        val baseShare = totalKurus / count
        val remainder = totalKurus % count

        return orderedParticipants.mapIndexed { index, participant ->
            PersonShare(
                participant = participant,
                amountKurus = baseShare + if (index.toLong() < remainder) 1L else 0L
            )
        }
    }
}
