package com.example.paysnap.data.local.room.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.paysnap.data.local.room.dao.PeopleDao
import com.example.paysnap.data.local.room.dao.BillHistoryDao
import com.example.paysnap.data.local.room.entity.BillRecordEntity
import com.example.paysnap.data.local.room.entity.BillParticipantEntity
import com.example.paysnap.data.local.room.entity.BillItemEntity
import com.example.paysnap.data.local.room.entity.BillItemShareEntity
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity

/** Schema and DAO access only. No builder, Context access or application startup hook. */
@Database(
    entities = [PersonEntity::class, GroupEntity::class, GroupMembershipEntity::class, RetiredGroupIdEntity::class,
        BillRecordEntity::class, BillParticipantEntity::class, BillItemEntity::class, BillItemShareEntity::class],
    version = 2,
    exportSchema = true
)
abstract class PaySnapDatabase : RoomDatabase() {
    abstract fun peopleDao(): PeopleDao
    abstract fun billHistoryDao(): BillHistoryDao
}
