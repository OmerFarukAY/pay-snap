package com.omerfarukay.paysnap.features.groups

import com.omerfarukay.paysnap.features.groups.domain.GroupRenamePolicy
import org.junit.Assert.*
import org.junit.Test

class GroupRenamePolicyTest {
    @Test fun validNameIsTrimmedAndPreservesInternationalText() {
        assertEquals("İstanbul Cafe", GroupRenamePolicy.validName(" İstanbul Cafe "))
        assertEquals("a".repeat(60), GroupRenamePolicy.validName("a".repeat(60)))
    }

    @Test fun invalidNamesAreRejected() {
        listOf("", "   ", "a".repeat(61), "name\nother", "a\u0000b").forEach {
            assertNull(GroupRenamePolicy.validName(it))
        }
    }

    @Test fun activeOwnerAndListedAdminCanRename() {
        assertTrue(GroupRenamePolicy.canRename("owner", "owner", true, true, false))
        assertTrue(GroupRenamePolicy.canRename("owner", "owner", null, true, false))
        assertTrue(GroupRenamePolicy.canRename("admin", "owner", true, true, true))
    }

    @Test fun ordinaryFormerUnlistedAndSignedOutUsersCannotRename() {
        assertFalse(GroupRenamePolicy.canRename("member", "owner", true, true, false))
        assertFalse(GroupRenamePolicy.canRename("admin", "owner", true, false, true))
        assertFalse(GroupRenamePolicy.canRename("admin", "owner", false, true, true))
        assertFalse(GroupRenamePolicy.canRename("owner", "owner", false, true, true))
        assertFalse(GroupRenamePolicy.canRename("", "owner", true, true, true))
    }
}
