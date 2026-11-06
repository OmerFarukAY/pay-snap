package com.example.paysnap.ui.split

import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.calculator.PersonShare
import com.example.paysnap.domain.calculator.SplitParticipant
import com.example.paysnap.domain.people.PeopleManagementState
import java.util.Collections

enum class SplitSelectionMode { PEOPLE, GROUP }

internal const val INACTIVE_GROUP_MESSAGE =
    "Bu grupta pasif kişi bulunuyor. Hesap bölüştürmek için grubu düzenlemelisin."

internal data class SelectedSplitPerson(val participant: SplitParticipant, val name: String)
internal data class SplitRequest(val totalKurus: Long, val groupName: String?, val people: List<SelectedSplitPerson>)
data class BillSplitResultRow(val personId: String, val name: String, val amountKurus: Long, val extraKurus: Boolean)

/** Validated projection of the actual engine result; never a second distribution algorithm. */
class BillSplitResult internal constructor(
    val totalKurus: Long,
    val distributedKurus: Long,
    rows: List<BillSplitResultRow>
) {
    val rows: List<BillSplitResultRow> = Collections.unmodifiableList(ArrayList(rows))
}

class BillSplitCalculatorAdapter internal constructor(
    private val split: (Long, List<SplitParticipant>) -> List<PersonShare>
) {
    constructor() : this(BillSplitCalculator::splitEqually)

    internal fun selection(
        directory: PeopleManagementState,
        mode: SplitSelectionMode,
        ids: List<String>,
        groupId: String?
    ): Pair<String?, List<SelectedSplitPerson>> {
        val participants = when (mode) {
            SplitSelectionMode.PEOPLE -> {
                require(ids.isNotEmpty()) { "En az bir aktif kişi seç." }
                require(ids.distinct().size == ids.size) { "Aynı kişi iki kez seçilemez." }
                ids.map { id ->
                    val person = directory.findPerson(id)
                    require(person != null) { "Seçilen kişi artık bulunmuyor. Seçimini güncelle." }
                    require(person.isActive) { "Seçilen kişi pasif. Seçimini güncelle." }
                    directory.participantForPerson(id)
                }
            }
            SplitSelectionMode.GROUP -> {
                require(groupId != null) { "Bir grup seç." }
                val group = directory.findGroup(groupId)
                require(group != null) { "Seçilen grup artık bulunmuyor. Başka bir grup seç." }
                require(group.memberIds.isNotEmpty()) { "Bu grupta kişi yok. Önce grubu düzenlemelisin." }
                require(directory.groupMembers(groupId).all { it.isActive }) { INACTIVE_GROUP_MESSAGE }
                // Domain is authoritative: preserves memberIds order and rejects inactive members.
                directory.participantsForGroup(groupId)
            }
        }
        val people = participants.map { participant ->
            SelectedSplitPerson(participant, requireNotNull(directory.findPerson(participant.id)).person.displayName)
        }
        return (if (mode == SplitSelectionMode.GROUP) directory.findGroup(requireNotNull(groupId))?.name else null) to people
    }

    internal fun calculate(request: SplitRequest): BillSplitResult {
        val shares = split(request.totalKurus, request.people.map { it.participant })
        check(shares.map { it.participant } == request.people.map { it.participant }) { "Invalid engine identity/order." }
        val sum = shares.fold(0L) { total, share -> Math.addExact(total, share.amountKurus) }
        check(sum == request.totalKurus) { "Invalid engine total." }
        val minimum = shares.minOf { it.amountKurus }
        return BillSplitResult(request.totalKurus, sum, shares.mapIndexed { index, share ->
            BillSplitResultRow(share.participant.id, request.people[index].name, share.amountKurus, share.amountKurus > minimum)
        })
    }
}
