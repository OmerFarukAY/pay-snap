package com.omerfarukay.paysnap.features.settlements.domain

import com.google.firebase.Timestamp
import com.omerfarukay.paysnap.features.auth.domain.parseFirestoreDate
import java.security.MessageDigest
import java.util.Date
import java.util.Locale

data class SettlementTransaction(
    val fromUid: String,
    val fromName: String,
    val toUid: String,
    val toName: String,
    val amountMinor: Long,
    val currency: String,
) {
    init {
        require(amountMinor > 0L) { "Settlement amount must be positive" }
        require(fromUid != toUid) { "Payer and recipient must differ" }
    }
}

data class SettlementRecord(
    val id: String,
    val groupId: String,
    val fromUid: String,
    val fromName: String,
    val toUid: String,
    val toName: String,
    val amountMinor: Long,
    val currency: String,
    val settledAt: Date,
    val createdBy: String,
    val notes: String? = null,
) {
    val settledBy: String get() = createdBy

    init {
        require(amountMinor > 0L) { "Settlement amount must be positive" }
        require(fromUid != toUid) { "Payer and recipient must differ" }
    }

    fun toMap(): Map<String, Any> = buildMap {
        put("id", id)
        put("groupId", groupId)
        put("fromUid", fromUid)
        put("fromName", fromName)
        put("toUid", toUid)
        put("toName", toName)
        put("amountMinor", amountMinor)
        put("currency", currency)
        put("settledAt", Timestamp(settledAt))
        put("createdBy", createdBy)
        put("settledBy", createdBy)
        if (!notes.isNullOrEmpty()) put("notes", notes)
    }

    companion object {
        fun fromMap(map: Map<String, Any?>, docId: String): SettlementRecord {
            val creator = (map["createdBy"] as? String)
                ?: (map["settledBy"] as? String)
                ?: ""
            val rawAmount = (map["amountMinor"] as? Number)?.toLong() ?: 1L
            val safeAmount = if (rawAmount > 0L) rawAmount else 1L
            val fromUid = (map["fromUid"] as? String) ?: "unknown_from"
            val toUid = (map["toUid"] as? String)?.takeIf { it != fromUid } ?: "unknown_to"

            return SettlementRecord(
                id = (map["id"] as? String) ?: docId,
                groupId = (map["groupId"] as? String) ?: "",
                fromUid = fromUid,
                fromName = (map["fromName"] as? String) ?: "",
                toUid = toUid,
                toName = (map["toName"] as? String) ?: "",
                amountMinor = safeAmount,
                currency = (map["currency"] as? String)?.trim()?.uppercase(Locale.ROOT)?.ifEmpty { "TRY" } ?: "TRY",
                settledAt = parseFirestoreDate(map["settledAt"]),
                createdBy = creator,
                notes = map["notes"] as? String,
            )
        }

        fun generateDeterministicId(
            groupId: String,
            fromUid: String,
            toUid: String,
            currency: String,
            amountMinor: Long,
            activityToken: String? = null,
        ): String {
            val nonAlnum = Regex("[^a-zA-Z0-9]")
            val cleanGroup = groupId.replace(nonAlnum, "").take(40)
            val cleanFrom = fromUid.replace(nonAlnum, "").take(40)
            val cleanTo = toUid.replace(nonAlnum, "").take(40)
            val cleanCurr = currency.uppercase(Locale.ROOT).replace(Regex("[^A-Z]"), "").take(8)
            val rawToken = if (!activityToken.isNullOrEmpty()) {
                activityToken.replace(Regex("[^a-zA-Z0-9_]"), "")
            } else {
                "base"
            }
            // Prevent recursive ID growth past Firestore's 1,500-byte document ID limit
            val token = if (rawToken.length <= 48) {
                rawToken
            } else {
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawToken.toByteArray(Charsets.UTF_8))
                "h_" + digest.take(12).joinToString("") { "%02x".format(it) }
            }
            return "stl_${cleanGroup}_${cleanFrom}_${cleanTo}_${cleanCurr}_${amountMinor}_$token"
        }
    }
}
