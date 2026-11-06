package com.example.paysnap.data.local.room.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.paysnap.data.local.room.dao.PeopleDao
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity

/** Schema and DAO access only. No builder, Context access or application startup hook. */
@Database(
    entities = [PersonEntity::class, GroupEntity::class, GroupMembershipEntity::class, RetiredGroupIdEntity::class],
    version = 1,
    exportSchema = true
)
abstract class PaySnapDatabase : RoomDatabase() {
    abstract fun peopleDao(): PeopleDao
}
