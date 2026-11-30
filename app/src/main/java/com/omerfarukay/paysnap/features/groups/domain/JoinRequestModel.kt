package com.omerfarukay.paysnap.features.groups.domain

import com.google.firebase.Timestamp
import com.omerfarukay.paysnap.features.auth.domain.parseFirestoreDate
import java.util.Date

enum class JoinRequestStatus(val firestoreValue: String) {
    PENDING("pending"),
    APPROVED("approved"),
    REJECTED("rejected"),
    CANCELLED("cancelled");

    companion object {
        fun fromString(value: String?): JoinRequestStatus {
            if (value == null) return PENDING
            return entries.firstOrNull { it.firestoreValue.equals(value, ignoreCase = true) } ?: PENDING
        }
    }
}

data class JoinRequestModel(
    val id: String,
    val groupId: String,
    val uid: String,
    val displayName: String,
    val status: JoinRequestStatus,
    val inviteCode: String,
    val createdAt: Date,
    val updatedAt: Date,
    val resolvedAt: Date? = null,
    val resolvedBy: String? = null,
    val rejectionCount: Int = 0,
    val groupName: String? = null,
    val defaultCurrency: String? = null,
) {
    val isPending: Boolean get() = status == JoinRequestStatus.PENDING
    val isApproved: Boolean get() = status == JoinRequestStatus.APPROVED
    val isRejected: Boolean get() = status == JoinRequestStatus.REJECTED
    val isCancelled: Boolean get() = status == JoinRequestStatus.CANCELLED
    val isLimitReached: Boolean get() = rejectionCount >= 3

    fun toMap(): Map<String, Any> = buildMap {
        put("id", id)
        put("groupId", groupId)
        put("uid", uid)
        put("displayName", displayName)
        put("status", status.firestoreValue)
        put("inviteCode", inviteCode)
        put("createdAt", Timestamp(createdAt))
        put("updatedAt", Timestamp(updatedAt))
        put("rejectionCount", rejectionCount)
        if (resolvedAt != null) put("resolvedAt", Timestamp(resolvedAt))
        if (resolvedBy != null) put("resolvedBy", resolvedBy)
    }

    companion object {
        fun fromMap(map: Map<String, Any?>, documentId: String): JoinRequestModel {
            return JoinRequestModel(
                id = documentId,
                groupId = (map["groupId"] as? String) ?: "",
                uid = (map["uid"] as? String) ?: documentId,
                displayName = (map["displayName"] as? String) ?: "",
                status = JoinRequestStatus.fromString(map["status"] as? String),
                inviteCode = (map["inviteCode"] as? String) ?: "",
                createdAt = parseFirestoreDate(map["createdAt"]),
                updatedAt = parseFirestoreDate(map["updatedAt"]),
                resolvedAt = map["resolvedAt"]?.let { parseFirestoreDate(it) },
                resolvedBy = map["resolvedBy"] as? String,
                rejectionCount = (map["rejectionCount"] as? Number)?.toInt() ?: 0,
                groupName = map["groupName"] as? String,
                defaultCurrency = map["defaultCurrency"] as? String,
            )
        }
    }
}
