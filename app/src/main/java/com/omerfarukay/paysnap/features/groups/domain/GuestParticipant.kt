package com.omerfarukay.paysnap.features.groups.domain

import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.expenses.domain.GroupFinancialSummary
import java.util.Date
import java.util.UUID

data class GuestParticipant(val id: String, val name: String, val archived: Boolean = false) {
    // Read-only projection for existing financial calculators and history.
    internal fun asFinancialMember() = GroupMember(
        uid = id,
        displayName = name,
        joinedAt = Date(0L),
        leftAt = if (archived) Date(0L) else null,
    )

    companion object {
        private val idPattern = Regex("guest:[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

        internal fun newId(): String = "guest:${UUID.randomUUID()}"
        internal fun isGuestId(id: String): Boolean = idPattern.matches(id)
    }
}

internal data class GuestRoster(private val names: Map<String, String>, private val archived: Set<String>) {
    val participants: List<GuestParticipant>
        get() = names.map { (id, name) -> GuestParticipant(id, name, id in archived) }
            .sortedWith(compareBy(GuestParticipant::archived, GuestParticipant::name, GuestParticipant::id))

    fun update(id: String, name: String?, create: Boolean): GuestRoster {
        if (create && id in names) throw AppException("Guest ID already exists.", "guest-id-conflict")
        if (!create && id !in names) throw AppException("Guest not found.", "not-found")
        if (id in archived) {
            if (name == null) return this
            throw AppException("Guest is archived.", "guest-archived")
        }
        if (name == null) {
            return copy(archived = archived + id)
        }
        if (id !in names && names.size >= MAX_GUESTS) {
            throw AppException("Guest limit reached.", "guest-limit")
        }
        return copy(names = names + (id to name))
    }

    fun restore(id: String): GuestRoster {
        if (id !in names) throw AppException("Guest not found.", "not-found")
        if (id !in archived) return this
        return copy(archived = archived - id)
    }

    fun toMap(changedId: String): Map<String, Any> = mapOf(
        "names" to names, "archived" to archived.sorted(), "changedId" to changedId,
    )

    companion object {
        const val MAX_GUESTS = 200

        fun validName(name: String): String? = GroupRenamePolicy.validName(name)

        fun fromMap(data: Map<String, Any?>?): GuestRoster {
            val names = (data?.get("names") as? Map<*, *>).orEmpty().mapNotNull { (id, name) ->
                if (id is String && name is String && GuestParticipant.isGuestId(id)) id to name else null
            }.toMap()
            val archived = (data?.get("archived") as? List<*>).orEmpty().filterIsInstance<String>().toSet()
            return GuestRoster(names, archived)
        }

        fun canArchive(id: String, summaries: Map<String, Result<GroupFinancialSummary>>): Boolean =
            summaries.values.all { it.getOrNull()?.getUserNetMinor(id) == 0L }
    }
}
