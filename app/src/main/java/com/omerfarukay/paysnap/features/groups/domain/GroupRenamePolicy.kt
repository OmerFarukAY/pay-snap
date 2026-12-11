package com.omerfarukay.paysnap.features.groups.domain

internal object GroupRenamePolicy {
    fun validName(name: String): String? =
        name.trim().takeIf { it.length in 1..60 && it.none(Char::isISOControl) }

    fun canRename(
        uid: String,
        creatorUid: String?,
        listedMember: Boolean?,
        activeMember: Boolean,
        admin: Boolean,
    ): Boolean = uid.isNotEmpty() && activeMember &&
        if (uid == creatorUid) listedMember != false else listedMember == true && admin
}
