package com.daemonlogic.spotton.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.daemonlogic.spotton.data.db.entities.TradeLedgerEntity

@Dao
interface TradeLedgerDao {
    @Query("SELECT * FROM trade_ledger ORDER BY exitTimestampMs DESC")
    fun allEntries(): List<TradeLedgerEntity>

    @Query("SELECT * FROM trade_ledger WHERE symbol = :symbol ORDER BY exitTimestampMs DESC")
    fun entriesBySymbol(symbol: String): List<TradeLedgerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(entry: TradeLedgerEntity): Long

    @Query("SELECT COUNT(*) FROM trade_ledger")
    fun count(): Int

    @Query("DELETE FROM trade_ledger")
    fun deleteAll()
}
