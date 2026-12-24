package com.daemonlogic.spotton.domain.universe

import com.daemonlogic.spotton.domain.model.SymbolRules
import java.math.BigDecimal

/** Raw symbol entry parsed from GET /api/v3/exchangeInfo before funnel filtering. */
data class RawSymbol(
    val symbol: String,
    val baseAsset: String,
    val quoteAsset: String,
    val status: String,
    val tickSize: BigDecimal,
    val stepSize: BigDecimal,
    val minQty: BigDecimal,
    val minNotional: BigDecimal,
) {
    init {
        require(symbol.isNotBlank()) { "symbol must not be blank" }
        require(baseAsset.isNotBlank()) { "baseAsset must not be blank" }
        require(quoteAsset.isNotBlank()) { "quoteAsset must not be blank" }
        require(status.isNotBlank()) { "status must not be blank" }
    }

    fun toRules(isMature24m: Boolean = true): SymbolRules = SymbolRules(
        symbol = symbol,
        quoteAsset = quoteAsset,
        tickSize = tickSize,
        stepSize = stepSize,
        minQty = minQty,
        minNotional = minNotional,
        isMature24m = isMature24m,
    )
}

/** Recorded daily close series used by the 24-month and 12-month gates. */
data class SymbolHistory(
    val symbol: String,
    val dailyCloses: List<BigDecimal>,
) {
    init {
        require(symbol.isNotBlank()) { "symbol must not be blank" }
        require(dailyCloses.all { it.signum() >= 0 }) { "closes must not be negative" }
    }
}
