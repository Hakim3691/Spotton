package com.daemonlogic.spotton.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.daemonlogic.spotton.data.db.entities.SymbolHistoryEntity
import com.daemonlogic.spotton.data.db.entities.SymbolRulesEntity

@Dao
interface UniverseDao {
    @Query("SELECT * FROM symbol_rules")
    fun allRules(): List<SymbolRulesEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertRule(entity: SymbolRulesEntity)

    @Query("DELETE FROM symbol_rules WHERE symbol = :symbol")
    fun deleteRule(symbol: String)

    @Query("SELECT * FROM symbol_history WHERE symbol = :symbol")
    fun history(symbol: String): SymbolHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertHistory(entity: SymbolHistoryEntity)

    @Query("DELETE FROM symbol_history WHERE symbol = :symbol")
    fun deleteHistory(symbol: String)
}
