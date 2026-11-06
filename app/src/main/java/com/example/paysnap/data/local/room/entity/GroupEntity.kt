package com.example.paysnap.data.local.room.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Memberships are separate rows; a group with no memberships is a valid draft.
 * Position is a nonnegative Long, unique within groups, read with ORDER BY position.
 * Gaps and duplicate display names are allowed. The future write boundary must
 * validate text, position and the cross-table identity namespace before writing.
 */
@Entity(tableName = "groups", indices = [Index(value = ["position"], unique = true)])
data class GroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val position: Long
)
