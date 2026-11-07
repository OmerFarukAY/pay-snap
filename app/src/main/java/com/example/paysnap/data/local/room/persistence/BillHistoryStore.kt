package com.example.paysnap.data.local.room.persistence

import androidx.room.withTransaction
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.entity.BillRecordEntity
import com.example.paysnap.domain.history.BillHistoryRecord
import com.example.paysnap.domain.history.historyText
import java.util.Locale

/** A literal substring, not a user-authored LIKE expression or SQL fragment. */
internal fun historySearchPattern(query: String): String {
    require('\u0000' !in query)
    val folded = query.trim().lowercase(Locale.forLanguageTag("tr-TR"))
    return "%" + buildString {
        folded.forEach { character ->
            if (character == '\\' || character == '%' || character == '_') append('\\')
            append(character)
        }
    } + "%"
}

/** Exact last-seen ordering key. Newly inserted records cannot shift subsequent pages. */
data class BillHistoryCursor(val createdAtEpochMillis: Long, val id: String) {
    init { require(createdAtEpochMillis >= 0); historyText(id) }
}

/** Single existing database, no singleton. Insert-only: an existing ID fails atomically, never replaces history. */
class BillHistoryStore(private val database: PaySnapDatabase) {
    private val dao = database.billHistoryDao()

    suspend fun save(record: BillHistoryRecord) {
        database.withTransaction {
            dao.insertRecord(record.headerEntity())
            dao.insertParticipants(record.participantEntities())
            dao.insertItems(record.itemEntities())
            dao.insertShares(record.shareEntities())
        }
    }

    suspend fun getById(id: String): BillHistoryRecord? {
        historyText(id)
        return database.withTransaction { dao.record(id)?.let { read(listOf(it)).single() } }
    }

    /** Newest first, ID descending on equal timestamps. Bounded, batched reads avoid N+1 queries. */
    suspend fun listRecent(limit: Int = 50, offset: Int = 0): List<BillHistoryRecord> {
        require(limit in 1..100 && offset >= 0)
        return database.withTransaction { read(dao.recent(limit, offset)) }
    }

    /** Backward-compatible keyset alternative; the existing offset API remains unchanged. */
    suspend fun listRecentBefore(limit: Int = 50, before: BillHistoryCursor? = null): List<BillHistoryRecord> {
        require(limit in 1..100)
        return database.withTransaction {
            read(if (before == null) dao.recent(limit, 0) else dao.recentBefore(limit, before.createdAtEpochMillis, before.id))
        }
    }

    /** Searches all persisted titles and historical participant names, with the same keyset order. */
    suspend fun searchRecent(query: String, limit: Int = 50, before: BillHistoryCursor? = null): List<BillHistoryRecord> {
        require(limit in 1..100)
        val pattern = historySearchPattern(query)
        if (query.isBlank()) return listRecentBefore(limit, before)
        return database.withTransaction {
            read(dao.searchRecent(pattern, limit, before?.createdAtEpochMillis, before?.id))
        }
    }

    suspend fun deleteById(id: String): Boolean {
        historyText(id)
        return database.withTransaction { dao.delete(id) == 1 }
    }

    private suspend fun read(headers: List<BillRecordEntity>): List<BillHistoryRecord> {
        if (headers.isEmpty()) return emptyList()
        val ids = headers.map { it.id }
        val people = dao.participants(ids).groupBy { it.billId }
        val items = dao.items(ids).groupBy { it.billId }
        val shares = dao.shares(ids).groupBy { it.billId }
        return headers.map { restoreBillHistory(it, people[it.id].orEmpty(), items[it.id].orEmpty(), shares[it.id].orEmpty()) }
    }
}
