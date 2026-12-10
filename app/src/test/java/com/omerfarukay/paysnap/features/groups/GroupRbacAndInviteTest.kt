package com.omerfarukay.paysnap.features.groups

import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.GroupRbac
import com.omerfarukay.paysnap.features.groups.domain.InviteCodeGenerator
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class GroupRbacAndInviteTest {
    private val now = Date()
    private val group = GroupModel(
        id = "g1",
        name = "Trip",
        defaultCurrency = "TRY",
        inviteCode = "DNK-7X2K9P",
        createdBy = "owner",
        createdAt = now,
        updatedAt = now,
        memberCount = 3,
        memberUids = listOf("owner", "admin", "member"),
    )
    private val owner = GroupMember("owner", "Owner", MemberRole.OWNER, now)
    private val admin = GroupMember("admin", "Admin", MemberRole.ADMIN, now)
    private val member = GroupMember("member", "Member", MemberRole.MEMBER, now)

    @Test
    fun rbacPermissions_matchFlutterRules() {
        val ownerRbac = GroupRbac(group, listOf(owner, admin, member), "owner")
        assertTrue(ownerRbac.canKick(admin))
        assertTrue(ownerRbac.canKick(member))
        assertFalse(ownerRbac.canKick(owner))
        assertTrue(ownerRbac.canPromoteToAdmin(member))
        assertTrue(ownerRbac.canDemoteFromAdmin(admin))
        assertTrue(ownerRbac.canLeave) // because admin exists
        assertTrue(ownerRbac.canDeleteGroup)

        val ownerWithoutAdmin = GroupRbac(group, listOf(owner, member), "owner")
        assertFalse(ownerWithoutAdmin.canLeave)
        assertTrue(ownerWithoutAdmin.isBlockedCreatorMustPromoteAdmin)

        val adminRbac = GroupRbac(group, listOf(owner, admin, member), "admin")
        assertTrue(adminRbac.canKick(member))
        assertFalse(adminRbac.canKick(owner))
        assertFalse(adminRbac.canPromoteToAdmin(member))
        assertFalse(adminRbac.canDeleteGroup) // creator still active

        val memberRbac = GroupRbac(group, listOf(owner, admin, member), "member")
        assertFalse(memberRbac.canKick(admin))
        assertFalse(memberRbac.canAcceptInvitations)
        assertTrue(memberRbac.canLeave)
    }

    @Test
    fun rbacPermissions_whenCreatorSoftLeaves_adminBecomesEffectiveLeader() {
        val leftOwner = owner.copy(leftAt = now)
        val secondAdmin = GroupMember("admin2", "Admin 2", MemberRole.ADMIN, now)
        val adminRbac = GroupRbac(group, listOf(leftOwner, admin, secondAdmin, member), "admin")

        assertFalse(adminRbac.isCreatorInGroup)
        assertTrue(adminRbac.isCurrentUserEffectiveLeader)
        assertTrue(adminRbac.canPromoteToAdmin(member))
        assertTrue(adminRbac.canDemoteFromAdmin(secondAdmin))
        assertTrue(adminRbac.canDeleteGroup)
        assertTrue(adminRbac.canLeave) // because secondAdmin remains
        assertFalse(adminRbac.canKick(leftOwner))
    }

    @Test
    fun inviteCodeGenerator_formatAndSanitize() {
        repeat(20) {
            val code = InviteCodeGenerator.generate()
            assertTrue("Generated invalid code: $code", InviteCodeGenerator.isValidFormat(code))
            assertEquals(10, code.length)
        }
        assertEquals("DNK-7X2K9P", InviteCodeGenerator.sanitize(" dnk 7x2k9p "))
        assertEquals("DNK-7X2K", InviteCodeGenerator.sanitize("7x2k"))
        assertTrue(InviteCodeGenerator.isValidFormat("DNK-7X2K")) // legacy 4-char
        assertFalse(InviteCodeGenerator.isValidFormat("DNK-0000")) // ambiguous 0 excluded
    }
}
