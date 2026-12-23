package com.daemonlogic.spotton.domain.model

import java.math.BigDecimal

enum class SlotState {
    BUY_PENDING,
    HOLDING,
    SELL_PENDING,
    COOLDOWN,
}

/**
 * One capital slot working on a symbol.
 *
 * BUY_PENDING -> HOLDING -> SELL_PENDING -> COOLDOWN, then released.
 * A buy timeout or dust fill goes directly to COOLDOWN.
 */
data class Slot(
    val slotId: Long,
    val symbol: String,
    val state: SlotState,
    val rules: SymbolRules,
    val orderQty: BigDecimal,
    val buyPrice: BigDecimal,
    val buyOrderId: Long?,
    val tBuyEtaMs: Long,
    val filledQty: BigDecimal = BigDecimal.ZERO,
    val avgEntryPrice: BigDecimal? = null,
    val sellOrderId: Long? = null,
    val sellPrice: BigDecimal? = null,
    val cooldownUntilMs: Long? = null,
) {
    init {
        require(slotId >= 0) { "slotId must not be negative" }
        require(orderQty.signum() > 0) { "orderQty must be positive" }
        require(buyPrice.signum() > 0) { "buyPrice must be positive" }
        require(filledQty.signum() >= 0) { "filledQty must not be negative" }
        require(filledQty <= orderQty) { "filledQty must not exceed orderQty" }
    }

    val filledNotional: BigDecimal
        get() = filledQty.multiply(avgEntryPrice ?: buyPrice)
}
