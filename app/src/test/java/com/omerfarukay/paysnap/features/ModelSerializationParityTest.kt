package com.omerfarukay.paysnap.features

import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestStatus
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ModelSerializationParityTest {

    @Test
    fun userProfileFirestoreRoundTripAndRequiredKeys() {
        val now = Date(1730000000000L)
        val profile = UserProfile(
            uid = "u1",
            displayName = "Omer",
            preferredCurrency = "TRY",
            languageCode = "tr",
            createdAt = now,
            updatedAt = now,
        )
        val map = profile.toMap()
        assertTrue(map.keys.containsAll(listOf("uid", "displayName", "preferredCurrency", "languageCode", "createdAt", "updatedAt")))

        val parsed = UserProfile.fromMap(map, "u1")
        assertEquals(profile.uid, parsed.uid)
        assertEquals(profile.displayName, parsed.displayName)
        assertEquals(profile.preferredCurrency, parsed.preferredCurrency)
        assertEquals(profile.languageCode, parsed.languageCode)
        assertEquals(now.time, parsed.createdAt.time)
    }

    @Test
    fun groupModelAndMemberFirestoreRoundTrip() {
        val now = Date(1730000000000L)
        val group = GroupModel(
            id = "g1",
            name = "Bodrum Tatili",
            description = "Yaz 2026",
            defaultCurrency = "EUR",
            inviteCode = "AB12CD",
            createdBy = "u1",
            createdAt = now,
            updatedAt = now,
            memberCount = 2,
            memberUids = listOf("u1", "u2"),
            active = true,
        )
        val map = group.toMap()
        assertTrue(
            map.keys.containsAll(
                listOf("id", "name", "defaultCurrency", "inviteCode", "createdBy", "createdAt", "updatedAt", "memberCount", "memberUids", "active")
            )
        )
        val parsed = GroupModel.fromMap(map, "g1")
        assertEquals(group.name, parsed.name)
        assertEquals(group.description, parsed.description)
        assertEquals(group.memberUids, parsed.memberUids)
        assertEquals(group.memberCount, parsed.memberCount)

        val member = GroupMember(
            uid = "u1",
            displayName = "Omer",
            role = MemberRole.OWNER,
            joinedAt = now,
            inviteCode = "AB12CD",
        )
        val parsedMember = GroupMember.fromMap(member.toMap(), "u1")
        assertEquals(MemberRole.OWNER, parsedMember.role)
        assertTrue(parsedMember.isOwner)
        assertFalse(parsedMember.hasLeft)
        // Legacy "creator" role string still parses to OWNER
        assertEquals(MemberRole.OWNER, MemberRole.fromString("creator"))
    }

    @Test
    fun joinRequestFirestoreRoundTripAndRejectionLimit() {
        val now = Date(1730000000000L)
        val req = JoinRequestModel(
            id = "u2",
            groupId = "g1",
            uid = "u2",
            displayName = "Gokmen",
            status = JoinRequestStatus.REJECTED,
            inviteCode = "AB12CD",
            createdAt = now,
            updatedAt = now,
            resolvedAt = now,
            resolvedBy = "u1",
            rejectionCount = 3,
        )
        assertTrue(req.isRejected)
        assertTrue(req.isLimitReached)

        val parsed = JoinRequestModel.fromMap(req.toMap(), "u2")
        assertEquals(JoinRequestStatus.REJECTED, parsed.status)
        assertEquals(3, parsed.rejectionCount)
        assertEquals("u1", parsed.resolvedBy)
    }

    @Test
    fun expenseModelFirestoreRoundTripAndNetCalculation() {
        val now = Date(1730000000000L)
        val expense = ExpenseModel(
            id = "e1",
            groupId = "g1",
            title = "Aksam Yemegi",
            notes = "Masa 4",
            category = ExpenseCategory.FOOD,
            currency = "TRY",
            totalMinor = 150000L,
            date = now,
            splitMethod = SplitMethod.EQUAL,
            payers = mapOf("u1" to 150000L),
            participants = listOf("u1", "u2", "u3"),
            splits = mapOf("u1" to 50000L, "u2" to 50000L, "u3" to 50000L),
            createdBy = "u1",
            createdAt = now,
            updatedAt = now,
        )
        val map = expense.toMap()
        assertTrue(
            map.keys.containsAll(
                listOf("id", "groupId", "title", "category", "currency", "totalMinor", "date", "splitMethod", "payers", "participants", "splits", "createdBy", "createdAt", "updatedAt")
            )
        )
        val parsed = ExpenseModel.fromMap(map, "e1")
        assertEquals(150000L, parsed.totalMinor)
        assertEquals(ExpenseCategory.FOOD, parsed.category)
        assertEquals(SplitMethod.EQUAL, parsed.splitMethod)
        assertEquals(100000L, parsed.getNetForUser("u1"))
        assertEquals(-50000L, parsed.getNetForUser("u2"))
    }

    @Test
    fun settlementRecordFirestoreRoundTripAndDeterministicId() {
        val now = Date(1730000000000L)
        val id = SettlementRecord.generateDeterministicId(
            groupId = "g-1",
            fromUid = "u_2",
            toUid = "u_1",
            currency = "try",
            amountMinor = 50000L,
            activityToken = "tok_123",
        )
        assertEquals("stl_g1_u2_u1_TRY_50000_tok_123", id)

        val record = SettlementRecord(
            id = id,
            groupId = "g-1",
            fromUid = "u_2",
            fromName = "Gokmen",
            toUid = "u_1",
            toName = "Omer",
            amountMinor = 50000L,
            currency = "TRY",
            settledAt = now,
            createdBy = "u_2",
        )
        val map = record.toMap()
        assertTrue(map.keys.containsAll(listOf("id", "groupId", "fromUid", "fromName", "toUid", "toName", "amountMinor", "currency", "settledAt", "createdBy", "settledBy")))

        val parsed = SettlementRecord.fromMap(map, id)
        assertEquals(record.amountMinor, parsed.amountMinor)
        assertEquals(record.createdBy, parsed.settledBy)
    }
}
