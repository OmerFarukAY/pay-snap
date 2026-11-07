package com.example.paysnap.data.local.room.database

import android.content.Context
import androidx.room.Room

/** Shared production opening path. A caller owns/closes the returned database. No destructive fallback. */
object PaySnapDatabaseFactory {
    fun create(context: Context, name: String): PaySnapDatabase {
        require(name.isNotBlank())
        return Room.databaseBuilder(context.applicationContext, PaySnapDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2)
            .build()
    }
}
