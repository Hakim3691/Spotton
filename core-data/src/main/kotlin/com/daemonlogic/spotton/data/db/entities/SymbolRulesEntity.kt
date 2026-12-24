package com.daemonlogic.spotton.data.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "symbol_rules")
data class SymbolRulesEntity(
    @PrimaryKey val symbol: String,
    val quoteAsset: String,
    val tickSize: String,
    val stepSize: String,
    val minQty: String,
    val minNotional: String,
    val isMature24m: Boolean = true,
)
