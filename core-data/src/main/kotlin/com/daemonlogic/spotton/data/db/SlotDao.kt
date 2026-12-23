package com.daemonlogic.spotton.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.daemonlogic.spotton.data.db.entities.SlotEntity

@Dao
interface SlotDao {
    @Query("SELECT * FROM slots")
    fun allSlots(): List<SlotEntity>

    @Query("SELECT * FROM slots WHERE slotId = :slotId")
    fun slotById(slotId: Long): SlotEntity?

    @Query("SELECT * FROM slots WHERE symbol = :symbol")
    fun slotsBySymbol(symbol: String): List<SlotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(slot: SlotEntity): Long

    @Query("DELETE FROM slots WHERE slotId = :slotId")
    fun delete(slotId: Long)

    @Query("DELETE FROM slots")
    fun deleteAll()
}
