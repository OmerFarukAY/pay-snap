package com.omerfarukay.paysnap.features.expenses.domain

import com.google.firebase.Timestamp
import com.omerfarukay.paysnap.features.auth.domain.parseFirestoreDate
import java.util.Date

enum class SplitMethod(val firestoreValue: String) {
    EQUAL("equal"),
    CUSTOM("custom"),
    PERCENTAGE("percentage");

    companion object {
        fun fromString(value: String?): SplitMethod {
            if (value == null) return EQUAL
            return entries.firstOrNull { it.firestoreValue.equals(value, ignoreCase = true) } ?: EQUAL
        }
    }
}

/**
 * Expense recorded within a group.
 * All monetary amounts are strictly 64-bit integer minor units.
 * Exact 1:1 port of lib/features/expenses/domain/expense_model.dart.
 */
data class ExpenseModel(
    val id: String,
    val groupId: String,
    val title: String,
    val notes: String? = null,
    val category: ExpenseCategory,
    val currency: String,
    val totalMinor: Long,
    val date: Date,
    val splitMethod: SplitMethod,
    val payers: Map<String, Long>,
    val participants: List<String>,
    val splits: Map<String, Long>,
    val createdBy: String,
    val createdAt: Date,
    val updatedAt: Date,
) {
    init {
        require(totalMinor > 0L) { "Expense totalMinor must be strictly positive" }
        require(currency.length == 3) { "Currency must be 3-letter ISO code" }
    }

    fun getPayerPaid(uid: String): Long = payers[uid] ?: 0L

    fun getParticipantOwed(uid: String): Long = splits[uid] ?: 0L

    fun getNetForUser(uid: String): Long = getPayerPaid(uid) - getParticipantOwed(uid)

    fun isPayer(uid: String): Boolean = (payers[uid] ?: 0L) > 0L

    fun isParticipant(uid: String): Boolean = uid in participants

    fun toMap(): Map<String, Any> = buildMap {
        put("id", id)
        put("groupId", groupId)
        put("title", title)
        if (!notes.isNullOrEmpty()) put("notes", notes)
        put("category", category.id)
        put("currency", currency)
        put("totalMinor", totalMinor)
        put("date", Timestamp(date))
        put("splitMethod", splitMethod.firestoreValue)
        put("payers", payers)
        put("participants", participants)
        put("splits", splits)
        put("createdBy", createdBy)
        put("createdAt", Timestamp(createdAt))
        put("updatedAt", Timestamp(updatedAt))
    }

    companion object {
        fun fromMap(map: Map<String, Any?>, docId: String): ExpenseModel {
            fun parseMinorMap(raw: Any?): Map<String, Long> {
                if (raw !is Map<*, *>) return emptyMap()
                val result = LinkedHashMap<String, Long>()
                for ((k, v) in raw) {
                    if (k is String && v is Number) {
                        result[k] = v.toLong()
                    }
                }
                return result
            }

            fun parseList(raw: Any?): List<String> {
                if (raw !is List<*>) return emptyList()
                return raw.filterIsInstance<String>()
            }

            val rawTotal = (map["totalMinor"] as? Number)?.toLong() ?: 1L
            val safeTotal = if (rawTotal > 0L) rawTotal else 1L
            val rawCurrency = (map["currency"] as? String)?.trim()?.uppercase(java.util.Locale.ROOT)
            val safeCurrency = if (rawCurrency != null && rawCurrency.length == 3) rawCurrency else "TRY"

            return ExpenseModel(
                id = (map["id"] as? String) ?: docId,
                groupId = (map["groupId"] as? String) ?: "",
                title = (map["title"] as? String) ?: "",
                notes = map["notes"] as? String,
                category = ExpenseCategory.fromString(map["category"] as? String),
                currency = safeCurrency,
                totalMinor = safeTotal,
                date = parseFirestoreDate(map["date"]),
                splitMethod = SplitMethod.fromString(map["splitMethod"] as? String),
                payers = parseMinorMap(map["payers"]),
                participants = parseList(map["participants"]),
                splits = parseMinorMap(map["splits"]),
                createdBy = (map["createdBy"] as? String) ?: "",
                createdAt = parseFirestoreDate(map["createdAt"]),
                updatedAt = parseFirestoreDate(map["updatedAt"]),
            )
        }
    }
}
