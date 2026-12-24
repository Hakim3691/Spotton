package com.daemonlogic.spotton.domain.model

import java.math.BigDecimal

/**
 * Exchange filter rules for one Binance Spot symbol, taken from GET /api/v3/exchangeInfo.
 *
 * Maps PRICE_FILTER.tickSize, LOT_SIZE.stepSize, LOT_SIZE.minQty and NOTIONAL.minNotional.
 */
data class SymbolRules(
    val symbol: String,
    val quoteAsset: String,
    val tickSize: BigDecimal,
    val stepSize: BigDecimal,
    val minQty: BigDecimal,
    val minNotional: BigDecimal,
    val isMature24m: Boolean = true,
) {
    init {
        require(symbol.isNotBlank()) { "symbol must not be blank" }
        require(quoteAsset.isNotBlank()) { "quoteAsset must not be blank" }
        require(tickSize.signum() > 0) { "tickSize must be positive" }
        require(stepSize.signum() > 0) { "stepSize must be positive" }
        require(minQty.signum() > 0) { "minQty must be positive" }
        require(minNotional.signum() > 0) { "minNotional must be positive" }
    }
}
