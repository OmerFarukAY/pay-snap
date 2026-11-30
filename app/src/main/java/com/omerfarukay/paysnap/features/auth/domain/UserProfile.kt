package com.omerfarukay.paysnap.features.auth.domain

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Minimal, privacy-first user profile model.
 * Exact 1:1 port of lib/features/auth/domain/user_profile.dart.
 */
data class UserProfile(
    val uid: String,
    val displayName: String,
    val preferredCurrency: String = "TRY",
    val languageCode: String = "en",
    val createdAt: Date = Date(),
    val updatedAt: Date = Date(),
) {
    fun toMap(): Map<String, Any> = mapOf(
        "uid" to uid,
        "displayName" to displayName,
        "preferredCurrency" to preferredCurrency,
        "languageCode" to languageCode,
        "createdAt" to Timestamp(createdAt),
        "updatedAt" to Timestamp(updatedAt),
    )

    companion object {
        fun fromMap(map: Map<String, Any?>, docId: String): UserProfile {
            return UserProfile(
                uid = (map["uid"] as? String) ?: docId,
                displayName = (map["displayName"] as? String) ?: "",
                preferredCurrency = (map["preferredCurrency"] as? String) ?: "TRY",
                languageCode = (map["languageCode"] as? String) ?: "en",
                createdAt = parseFirestoreDate(map["createdAt"]),
                updatedAt = parseFirestoreDate(map["updatedAt"]),
            )
        }
    }
}

internal fun parseFirestoreDate(value: Any?): Date = when (value) {
    is Timestamp -> value.toDate()
    is Date -> value
    is Long -> Date(value)
    is String -> parseIso8601Date(value)
    else -> Date()
}

private fun parseIso8601Date(raw: String): Date {
    val patterns = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
    )
    for (pattern in patterns) {
        runCatching {
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            sdf.parse(raw)?.let { return it }
        }
    }
    return Date()
}
