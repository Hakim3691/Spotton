package com.daemonlogic.spotton.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.daemonlogic.spotton.data.db.entities.SlotEntity
import com.daemonlogic.spotton.data.db.entities.SymbolHistoryEntity
import com.daemonlogic.spotton.data.db.entities.SymbolRulesEntity
import com.daemonlogic.spotton.data.db.entities.TradeLedgerEntity

@Database(
    entities = [
        SymbolRulesEntity::class,
        SymbolHistoryEntity::class,
        SlotEntity::class,
        TradeLedgerEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class SpottonDatabase : RoomDatabase() {
    abstract fun universeDao(): UniverseDao

    abstract fun slotDao(): SlotDao

    abstract fun tradeLedgerDao(): TradeLedgerDao
}
