package com.daemonlogic.spotton.data.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "slots")
data class SlotEntity(
    @PrimaryKey(autoGenerate = true) val slotId: Long = 0,
    val symbol: String,
    val state: String,
    val quoteAsset: String,
    val tickSize: String,
    val stepSize: String,
    val minQty: String,
    val minNotional: String,
    val orderQty: String,
    val buyPrice: String,
    val buyOrderId: Long?,
    val tBuyEtaMs: Long,
    val filledQty: String,
    val avgEntryPrice: String?,
    val sellOrderId: Long?,
    val sellPrice: String?,
    val cooldownUntilMs: Long?,
)
