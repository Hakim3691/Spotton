@file:Suppress("MaxLineLength")

package com.daemonlogic.spotton.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `symbol_rules` ADD COLUMN `isMature24m` INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `slots` (`slotId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `symbol` TEXT NOT NULL, `state` TEXT NOT NULL, `quoteAsset` TEXT NOT NULL, `tickSize` TEXT NOT NULL, `stepSize` TEXT NOT NULL, `minQty` TEXT NOT NULL, `minNotional` TEXT NOT NULL, `orderQty` TEXT NOT NULL, `buyPrice` TEXT NOT NULL, `buyOrderId` INTEGER, `tBuyEtaMs` INTEGER NOT NULL, `filledQty` TEXT NOT NULL, `avgEntryPrice` TEXT, `sellOrderId` INTEGER, `sellPrice` TEXT, `cooldownUntilMs` INTEGER)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `trade_ledger` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `symbol` TEXT NOT NULL, `entryPrice` TEXT NOT NULL, `exitPrice` TEXT NOT NULL, `qty` TEXT NOT NULL, `netPnlQuote` TEXT NOT NULL, `entryTimestampMs` INTEGER NOT NULL, `exitTimestampMs` INTEGER NOT NULL, `feePaid` TEXT, `candidateScore` TEXT, `forecastSnapshot` TEXT)",
        )
    }
}
