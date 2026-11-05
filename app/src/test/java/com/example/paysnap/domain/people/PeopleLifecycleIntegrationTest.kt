package com.example.paysnap.domain.people

import com.example.paysnap.domain.calculator.BillAdjustment
import com.example.paysnap.domain.calculator.BillAdjustmentCalculator
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.calculator.DiscountPolicy
import com.example.paysnap.domain.calculator.FinancialAmounts
import com.example.paysnap.domain.calculator.FinancialSplitSummary
import com.example.paysnap.domain.calculator.ItemAssignmentCalculator
import com.example.paysnap.domain.calculator.ItemAssignmentState
import com.example.paysnap.domain.calculator.SplitLineItem
import com.example.paysnap.domain.calculator.TipPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class PeopleLifecycleIntegrationTest {
    @Test fun completeThreePersonLifecyclePreservesOldFinancialSnapshot() {
        val (service, initial) = directory()
        val groupId = initial.groups.single().id
        val ids = initial.activePeople.map { it.id }
        val participants = initial.participantsForGroup(groupId)
        val originalShares = BillSplitCalculator.splitEqually(10_000L, participants)
        assertEquals(listOf(3_334L, 3_333L, 3_333L), originalShares.map { it.amountKurus })

        val renamed = service.renamePerson(initial, ids[0], "Yeni Ad")
        assertEquals(ids[0], renamed.findPerson(ids[0])!!.person.id)
        assertEquals(participants, renamed.participantsForGroup(groupId))
        val inactive = service.deactivatePerson(renamed, ids[1])
        invalid { inactive.participantsForGroup(groupId) }
        assertFalse(inactive.findPerson(ids[1])!!.isActive)
        assertEquals(originalShares, BillSplitCalculator.splitEqually(10_000L, participants))

        val reactivated = service.activatePerson(inactive, ids[1])
        assertEquals(originalShares, BillSplitCalculator.splitEqually(10_000L, reactivated.participantsForGroup(groupId)))
        val removed = service.removeMember(reactivated, groupId, ids[0])
        val secondGroup = service.createGroup(removed, "İkinci Grup")
        val secondId = secondGroup.groups.last().id
        val moved = service.addMember(secondGroup, secondId, ids[0])
        assertEquals(ids.drop(1), moved.findGroup(groupId)!!.memberIds)
        assertEquals(listOf(ids[0]), moved.findGroup(secondId)!!.memberIds)
        assertEquals(ids, initial.findGroup(groupId)!!.memberIds)
        assertEquals(ids, originalShares.map { it.participant.id })
        assertEquals(10_000L, originalShares.sumOf { it.amountKurus })
    }

    @Test fun wholeSharedPartialQuantityDiscountAndTipSurviveDirectoryEdits() {
        val (service, directory) = directory()
        val groupId = directory.groups.single().id
        val participants = directory.participantsForGroup(groupId)
        val ids = participants.map { it.id }
        val initial = ItemAssignmentState(participants, listOf(
            SplitLineItem("burger", "Burger", 25_000L),
            SplitLineItem("pizza", "Pizza", 10_000L),
            SplitLineItem("cola", "Kola", 20_000L, 4)
        ))
        val whole = ItemAssignmentCalculator.assign(initial, "burger", ids[0])
        val shared = ItemAssignmentCalculator.shareEqually(whole, "pizza", ids)
        val allocated = ItemAssignmentCalculator.allocateQuantities(shared, "cola", mapOf(ids[0] to 2, ids[1] to 1))
        val discount = DiscountPolicy(BillAdjustment.Fixed("discount", 5_500L))
        val tip = TipPolicy(BillAdjustment.Percentage("tip", 1_000))
        val summary = BillAdjustmentCalculator.calculate(allocated, discount, tip)
        assertEquals(listOf(37_950L, 8_250L, 3_300L), summary.personShares.map { it.amounts.netKurus })
        assertEquals(FinancialAmounts(5_000L, 500L, 450L), summary.unassigned)
        assertEquals(54_450L, summary.totals.netKurus)
        assertMoney(summary)

        val archived = service.deactivatePerson(service.renamePerson(directory, ids[0], "Değişmiş Ad"), ids[1])
        invalid { archived.participantsForGroup(groupId) }
        val deleted = service.deleteGroup(archived, groupId)
        assertEquals(3, deleted.people.size)
        assertEquals(ids, allocated.personShares.map { it.participant.id })
        assertEquals(summary.personShares, BillAdjustmentCalculator.calculate(allocated, discount, tip).personShares)
        assertMoney(summary)
    }

    @Test fun reactivationReconstructsExactlySameItemAllocations() {
        val (service, directory) = directory()
        val groupId = directory.groups.single().id
        val ids = directory.activePeople.map { it.id }
        val initial = ItemAssignmentState(directory.participantsForGroup(groupId), listOf(SplitLineItem("x", "Product", 101L, 3)))
        val original = ItemAssignmentCalculator.allocateQuantities(initial, "x", ids.associateWith { 1 })
        var current = directory
        for (id in ids) current = service.deactivatePerson(current, id)
        invalid { current.participantsForGroup(groupId) }
        for (id in ids.reversed()) current = service.activatePerson(current, id)
        val restored = ItemAssignmentState(current.participantsForGroup(groupId), original.lineItems, allocations = original.allocations)
        assertEquals(original.allocations, restored.allocations)
        assertEquals(original.lineDistributions, restored.lineDistributions)
        assertEquals(original.personShares, restored.personShares)
    }

    @Test fun explicitMembershipReorderingOnlyChangesNewRemainderRecipient() {
        val (service, initial) = directory()
        val groupId = initial.groups.single().id
        val ids = initial.activePeople.map { it.id }
        val old = BillSplitCalculator.splitEqually(100L, initial.participantsForGroup(groupId))
        val reordered = service.addMember(service.removeMember(initial, groupId, ids[0]), groupId, ids[0])
        val fresh = BillSplitCalculator.splitEqually(100L, reordered.participantsForGroup(groupId))
        assertEquals(listOf(ids[1], ids[2], ids[0]), fresh.map { it.participant.id })
        assertEquals(ids[0], old.first().participant.id)
        assertEquals(34L, old.first().amountKurus)
        assertEquals(34L, fresh.first().amountKurus)
        assertEquals(100L, old.sumOf { it.amountKurus })
        assertEquals(100L, fresh.sumOf { it.amountKurus })
    }

    @Test fun snapshotExportReconstructionKeepsStatusRetiredIdsAndFinancialIdentity() {
        val (service, initial) = directory()
        val mainGroupId = initial.groups.single().id
        val personId = initial.activePeople.last().id
        val oldShares = BillSplitCalculator.splitEqually(100L, initial.participantsForGroup(mainGroupId))
        val withDraft = service.createGroup(initial, "Taslak")
        val retiredId = withDraft.groups.last().id
        val archived = service.deactivatePerson(service.deleteGroup(withDraft, retiredId), personId)
        val restored = PeopleManagementState(archived.people, archived.groups, archived.retiredGroupIds)
        assertEquals(archived.people, restored.people)
        assertEquals(archived.retiredGroupIds, restored.retiredGroupIds)
        invalid { restored.participantsForGroup(mainGroupId) }
        invalid { PeopleManagement { retiredId }.createGroup(restored, "Tekrar") }
        val active = service.activatePerson(restored, personId)
        assertEquals(oldShares, BillSplitCalculator.splitEqually(100L, active.participantsForGroup(mainGroupId)))
    }

    @Test fun explicitRemovalIsNotUndoneByLaterReactivation() {
        val (service, original) = directory()
        val groupId = original.groups.single().id
        val personId = original.activePeople.first().id
        val archived = service.deactivatePerson(original, personId)
        val removed = service.removeMember(archived, groupId, personId)
        val active = service.activatePerson(removed, personId)
        assertEquals(original.groups.single().memberIds.drop(1), active.groups.single().memberIds)
        assertEquals(2, active.participantsForGroup(groupId).size)
        assertEquals(3, original.participantsForGroup(groupId).size)
    }

    @Test fun sameVisibleNamesNeverMergeFinancialParticipants() {
        val (service, original) = directory()
        val groupId = original.groups.single().id
        var current = original
        for (person in original.activePeople) current = service.renamePerson(current, person.id, "Aynı Ad")
        assertEquals(3, current.searchPeople("aynı").size)
        val shares = BillSplitCalculator.splitEqually(1L, current.participantsForGroup(groupId))
        assertEquals(3, shares.map { it.participant.id }.toSet().size)
        assertEquals(listOf(1L, 0L, 0L), shares.map { it.amountKurus })
    }

    private fun directory(): Pair<PeopleManagement, PeopleManagementState> {
        var id = 0
        val service = PeopleManagement { "id-${++id}" }
        var state = PeopleManagementState()
        for (name in listOf("Ahmet", "Mehmet", "Ayşe")) state = service.createPerson(state, name)
        state = service.createGroup(state, "Ev", state.activePeople.map { it.id })
        return service to state
    }

    private fun assertMoney(summary: FinancialSplitSummary) {
        val amounts = summary.personShares.map { it.amounts } + summary.unassigned
        fun sum(value: (FinancialAmounts) -> Long) = amounts.fold(0L) { total, part -> Math.addExact(total, value(part)) }
        assertEquals(summary.totals.grossKurus, sum { it.grossKurus })
        assertEquals(summary.totals.discountKurus, sum { it.discountKurus })
        assertEquals(summary.totals.tipKurus, sum { it.tipKurus })
        assertEquals(summary.totals.netKurus, sum { it.netKurus })
    }

    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
}
