package com.daemonlogic.spotton.data.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "symbol_history")
data class SymbolHistoryEntity(
    @PrimaryKey val symbol: String,
    val closes: String,
)
