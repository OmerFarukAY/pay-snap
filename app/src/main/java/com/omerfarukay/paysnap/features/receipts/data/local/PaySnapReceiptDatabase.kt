package com.omerfarukay.paysnap.features.receipts.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ScannedReceiptEntity::class,
        ScannedReceiptItemEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class PaySnapReceiptDatabase : RoomDatabase() {
    abstract fun scannedReceiptDao(): ScannedReceiptDao

    companion object {
        const val DATABASE_NAME = "paysnap_receipts.db"
    }
}
