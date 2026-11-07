package com.example.paysnap.data.local.room.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Additive only. The four v1 people/group tables, their rows, indices and ordering are untouched. */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `bill_records` (
            `id` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `title` TEXT NOT NULL, `type` TEXT NOT NULL, `currency` TEXT NOT NULL,
            `grossKurus` INTEGER NOT NULL, `discountKurus` INTEGER NOT NULL, `tipKurus` INTEGER NOT NULL, `netKurus` INTEGER NOT NULL,
            `discountKind` TEXT NOT NULL, `discountId` TEXT, `discountValue` INTEGER, `discountDistribution` TEXT NOT NULL, `discountBase` TEXT NOT NULL,
            `tipKind` TEXT NOT NULL, `tipId` TEXT, `tipValue` INTEGER, `tipDistribution` TEXT NOT NULL, `tipBase` TEXT NOT NULL, `tipCalculationBase` TEXT NOT NULL,
            PRIMARY KEY(`id`))""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bill_records_createdAtEpochMillis_id` ON `bill_records` (`createdAtEpochMillis`, `id`)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `bill_participants` (
            `billId` TEXT NOT NULL, `participantId` TEXT NOT NULL, `position` INTEGER NOT NULL, `displayName` TEXT NOT NULL,
            `grossKurus` INTEGER NOT NULL, `discountKurus` INTEGER NOT NULL, `tipKurus` INTEGER NOT NULL, `netKurus` INTEGER NOT NULL,
            PRIMARY KEY(`billId`, `participantId`), FOREIGN KEY(`billId`) REFERENCES `bill_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bill_participants_billId_position` ON `bill_participants` (`billId`, `position`)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `bill_items` (
            `billId` TEXT NOT NULL, `itemId` TEXT NOT NULL, `position` INTEGER NOT NULL, `name` TEXT NOT NULL,
            `quantity` INTEGER NOT NULL, `lineTotalKurus` INTEGER NOT NULL, `allocationMode` TEXT NOT NULL,
            PRIMARY KEY(`billId`, `itemId`), FOREIGN KEY(`billId`) REFERENCES `bill_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bill_items_billId_position` ON `bill_items` (`billId`, `position`)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `bill_item_shares` (
            `billId` TEXT NOT NULL, `itemId` TEXT NOT NULL, `participantId` TEXT NOT NULL, `position` INTEGER NOT NULL, `grossKurus` INTEGER NOT NULL, `quantity` INTEGER,
            PRIMARY KEY(`billId`, `itemId`, `participantId`),
            FOREIGN KEY(`billId`, `itemId`) REFERENCES `bill_items`(`billId`, `itemId`) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(`billId`, `participantId`) REFERENCES `bill_participants`(`billId`, `participantId`) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bill_item_shares_billId_itemId_position` ON `bill_item_shares` (`billId`, `itemId`, `position`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bill_item_shares_billId_participantId` ON `bill_item_shares` (`billId`, `participantId`)")
    }
}
