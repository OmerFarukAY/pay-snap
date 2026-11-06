package com.example.paysnap.data.local.room.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Group deletion removes membership rows only, never people. Referenced people cannot
 * be physically deleted. Identity updates use NO_ACTION; renaming changes names only.
 * Read with ORDER BY memberOrder. Nonnegative order must be checked at the future
 * write/restore boundary; uniqueness is enforced by the composite index below.
 */
@Entity(
    tableName = "group_memberships",
    primaryKeys = ["groupId", "personId"],
    foreignKeys = [
        ForeignKey(
            entity = GroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["personId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["groupId", "memberOrder"], unique = true),
        Index(value = ["personId"])
    ]
)
data class GroupMembershipEntity(val groupId: String, val personId: String, val memberOrder: Int)
