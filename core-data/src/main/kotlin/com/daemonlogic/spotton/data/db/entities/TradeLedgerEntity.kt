package com.daemonlogic.spotton.data.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "trade_ledger")
data class TradeLedgerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val entryPrice: String,
    val exitPrice: String,
    val qty: String,
    val netPnlQuote: String,
    val entryTimestampMs: Long,
    val exitTimestampMs: Long,
    val feePaid: String? = null,
    val candidateScore: String? = null,
    val forecastSnapshot: String? = null,
)
