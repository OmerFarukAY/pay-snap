package com.omerfarukay.paysnap.features.groups.domain

import com.google.firebase.Timestamp
import com.omerfarukay.paysnap.features.auth.domain.parseFirestoreDate
import java.util.Date

enum class MemberRole {
    OWNER,
    ADMIN,
    MEMBER;

    val isOwner: Boolean get() = this == OWNER
    val isCreator: Boolean get() = this == OWNER
    val isAdmin: Boolean get() = this == ADMIN
    val isMember: Boolean get() = this == MEMBER

    val firestoreValue: String
        get() = when (this) {
            OWNER -> "owner"
            ADMIN -> "admin"
            MEMBER -> "member"
        }

    companion object {
        fun fromString(value: String?): MemberRole = when (value?.lowercase(java.util.Locale.ROOT)) {
            "owner", "creator" -> OWNER
            "admin" -> ADMIN
            else -> MEMBER
        }
    }
}

data class GroupMember(
    val uid: String,
    val displayName: String,
    val role: MemberRole = MemberRole.MEMBER,
    val joinedAt: Date = Date(),
    val leftAt: Date? = null,
    val inviteCode: String? = null,
) {
    val isOwner: Boolean get() = role == MemberRole.OWNER
    val isCreator: Boolean get() = role == MemberRole.OWNER
    val isAdmin: Boolean get() = role == MemberRole.ADMIN
    val isMember: Boolean get() = role == MemberRole.MEMBER
    val hasLeft: Boolean get() = leftAt != null
    val isGuest: Boolean get() = GuestParticipant.isGuestId(uid)

    fun toMap(): Map<String, Any> = buildMap {
        put("uid", uid)
        put("displayName", displayName)
        put("role", role.firestoreValue)
        put("joinedAt", Timestamp(joinedAt))
        if (leftAt != null) put("leftAt", Timestamp(leftAt))
        if (!inviteCode.isNullOrEmpty()) put("inviteCode", inviteCode)
    }

    companion object {
        fun fromMap(map: Map<String, Any?>, docId: String): GroupMember {
            return GroupMember(
                uid = (map["uid"] as? String) ?: docId,
                displayName = (map["displayName"] as? String) ?: "",
                role = MemberRole.fromString(map["role"] as? String),
                joinedAt = parseFirestoreDate(map["joinedAt"]),
                leftAt = map["leftAt"]?.let { parseFirestoreDate(it) },
                inviteCode = map["inviteCode"] as? String,
            )
        }
    }
}

data class GroupModel(
    val id: String,
    val name: String,
    val description: String? = null,
    val defaultCurrency: String,
    val inviteCode: String,
    val createdBy: String,
    val createdAt: Date = Date(),
    val updatedAt: Date = Date(),
    val memberCount: Int = 1,
    val memberUids: List<String> = emptyList(),
    val active: Boolean = true,
) {
    fun toMap(): Map<String, Any> = buildMap {
        put("id", id)
        put("name", name)
        if (!description.isNullOrEmpty()) put("description", description)
        put("defaultCurrency", defaultCurrency)
        put("inviteCode", inviteCode)
        put("createdBy", createdBy)
        put("createdAt", Timestamp(createdAt))
        put("updatedAt", Timestamp(updatedAt))
        put("memberCount", memberCount)
        put("memberUids", memberUids)
        put("active", active)
    }

    companion object {
        fun fromMap(map: Map<String, Any?>, docId: String): GroupModel {
            val createdByStr = (map["createdBy"] as? String) ?: ""
            val rawUids = (map["memberUids"] as? List<*>)?.mapNotNull { it?.toString() }
            val parsedMemberUids = rawUids ?: if (createdByStr.isNotEmpty()) listOf(createdByStr) else emptyList()

            return GroupModel(
                id = (map["id"] as? String) ?: docId,
                name = (map["name"] as? String) ?: "",
                description = map["description"] as? String,
                defaultCurrency = (map["defaultCurrency"] as? String) ?: "TRY",
                inviteCode = (map["inviteCode"] as? String) ?: "",
                createdBy = createdByStr,
                createdAt = parseFirestoreDate(map["createdAt"]),
                updatedAt = parseFirestoreDate(map["updatedAt"]),
                memberCount = (map["memberCount"] as? Number)?.toInt() ?: parsedMemberUids.size,
                memberUids = parsedMemberUids,
                active = (map["active"] as? Boolean) ?: true,
            )
        }
    }
}
