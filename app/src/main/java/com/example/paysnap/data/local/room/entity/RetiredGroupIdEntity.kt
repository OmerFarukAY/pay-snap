package com.example.paysnap.data.local.room.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tombstone for a deleted group. No FK to groups: the original group no longer exists.
 * This PK prevents duplicates here, not collisions with people/groups. Future create
 * and group-delete transactions must validate and preserve the shared ID namespace.
 */
@Entity(tableName = "retired_group_ids")
data class RetiredGroupIdEntity(@PrimaryKey val id: String)
