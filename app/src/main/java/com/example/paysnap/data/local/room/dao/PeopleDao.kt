package com.example.paysnap.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity

/** Low-level SQL access. Use PeopleRoomStore for domain validation and atomic transitions. */
@Dao
interface PeopleDao {
    @Query("SELECT * FROM people ORDER BY position ASC")
    suspend fun people(): List<PersonEntity>

    @Query("SELECT * FROM people WHERE id = :id")
    suspend fun person(id: String): PersonEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPerson(person: PersonEntity)

    @Query("UPDATE people SET displayName = :name WHERE id = :id")
    suspend fun renamePerson(id: String, name: String): Int

    @Query("UPDATE people SET isActive = :active WHERE id = :id")
    suspend fun setPersonActive(id: String, active: Boolean): Int

    @Query("SELECT * FROM groups ORDER BY position ASC")
    suspend fun groups(): List<GroupEntity>

    @Query("SELECT * FROM groups WHERE id = :id")
    suspend fun group(id: String): GroupEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGroup(group: GroupEntity)

    @Query("UPDATE groups SET name = :name WHERE id = :id")
    suspend fun renameGroup(id: String, name: String): Int

    @Query("DELETE FROM groups WHERE id = :id")
    suspend fun deleteGroup(id: String): Int

    @Query("SELECT * FROM group_memberships WHERE groupId = :groupId ORDER BY memberOrder ASC")
    suspend fun members(groupId: String): List<GroupMembershipEntity>

    @Query("SELECT * FROM group_memberships ORDER BY groupId COLLATE BINARY ASC, memberOrder ASC")
    suspend fun memberships(): List<GroupMembershipEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMemberships(memberships: List<GroupMembershipEntity>)

    @Query("DELETE FROM group_memberships WHERE groupId = :groupId AND personId = :personId")
    suspend fun removeMember(groupId: String, personId: String): Int

    @Query("DELETE FROM group_memberships WHERE groupId = :groupId")
    suspend fun removeGroupMemberships(groupId: String): Int

    @Query("SELECT * FROM retired_group_ids ORDER BY id COLLATE BINARY ASC")
    suspend fun retiredGroupIds(): List<RetiredGroupIdEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRetiredGroupId(retiredId: RetiredGroupIdEntity)
}
