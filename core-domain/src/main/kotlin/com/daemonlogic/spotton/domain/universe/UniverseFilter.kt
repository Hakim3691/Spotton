package com.daemonlogic.spotton.domain.universe

import com.daemonlogic.spotton.domain.model.SpottonSettings
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure funnel rules from Epic 2 / Phase 3.
 *
 * Reduces the Binance universe to active, mature (24+ months), 12-month profitable coins.
 * No network, no storage: callers feed parsed exchange info and recorded candle closes.
 */
object UniverseFilter {
    /** Leveraged token base-asset suffixes excluded by the funnel. */
    val LEVERAGED_SUFFIXES: List<String> = listOf("UP", "DOWN", "BULL", "BEAR", "3L", "3S", "2L", "2S", "5L", "5S")

    /** Stablecoin base assets: a stablecoin-to-stablecoin pair is excluded. */
    val STABLECOIN_BASES: Set<String> = setOf(
        "USDT",
        "USDC",
        "BUSD",
        "DAI",
        "TUSD",
        "FDUSD",
        "USDP",
        "GUSD",
        "PYUSD",
        "EUR",
        "GBP",
    )

    /** True when the base asset is a leveraged token (UP/DOWN/BULL/BEAR/...). */
    fun isLeveragedToken(baseAsset: String): Boolean {
        val upper = baseAsset.uppercase()
        return LEVERAGED_SUFFIXES.any { suffix -> upper.endsWith(suffix) && upper.length > suffix.length }
    }

    /** True when both sides are stablecoins (stablecoin-to-stablecoin pair). */
    fun isStablecoinPair(baseAsset: String, quoteAsset: String): Boolean =
        baseAsset.uppercase() in STABLECOIN_BASES && quoteAsset.uppercase() in STABLECOIN_BASES

    /**
     * Exchange-info filter: TRADING status, matching quote asset, no leveraged tokens,
     * no stablecoin pairs.
     */
    fun passesExchangeFilter(raw: RawSymbol, quoteAsset: String): Boolean {
        if (raw.status != "TRADING") return false
        if (raw.quoteAsset != quoteAsset) return false
        if (isLeveragedToken(raw.baseAsset)) return false
        if (isStablecoinPair(raw.baseAsset, raw.quoteAsset)) return false
        return true
    }

    fun filterExchangeInfo(symbols: List<RawSymbol>, quoteAsset: String): List<RawSymbol> =
        symbols.filter { passesExchangeFilter(it, quoteAsset) }

    /** 24-month gate: at least [minHistoryDays] (default 730) daily candles. */
    fun hasEnoughHistory(history: SymbolHistory, minHistoryDays: Int): Boolean =
        history.dailyCloses.size >= minHistoryDays

    /**
     * Rolling return percentage over the last [days] daily closes:
     * (close[last] / close[last - days] - 1) * 100. Null when there is not enough data.
     */
    fun rollingReturnPercent(closes: List<BigDecimal>, days: Int): BigDecimal? {
        if (days <= 0 || closes.size < days + 1) return null
        val start = closes[closes.size - 1 - days]
        val end = closes.last()
        if (start.signum() <= 0) return null
        return end
            .subtract(start)
            .divide(start, 10, RoundingMode.HALF_UP)
            .multiply(BigDecimal("100"))
            .setScale(4, RoundingMode.HALF_UP)
    }

    /**
     * 12-month profitability gate: return1Y > minReturn1YPercent (default > 0) and
     * return90D >= minReturn90DPercent (default >= -15).
     */
    fun passesProfitability(
        return1YPercent: BigDecimal,
        return90DPercent: BigDecimal,
        settings: SpottonSettings,
    ): Boolean =
        return1YPercent.compareTo(settings.minReturn1YPercent) > 0 &&
            return90DPercent.compareTo(settings.minReturn90DPercent) >= 0

    /**
     * Full funnel over already-filtered exchange symbols plus recorded history.
     * Returns the mature, profitable symbols as SymbolRules.
     */
    fun funnel(
        symbols: List<RawSymbol>,
        histories: Map<String, SymbolHistory>,
        settings: SpottonSettings,
    ): List<RawSymbol> {
        val quoteAsset = settings.quoteAsset
        return filterExchangeInfo(symbols, quoteAsset).filter { raw ->
            val history = histories[raw.symbol] ?: return@filter false
            if (!hasEnoughHistory(history, settings.minHistoryDays)) return@filter false
            val return1Y = rollingReturnPercent(history.dailyCloses, 365) ?: return@filter false
            val return90D = rollingReturnPercent(history.dailyCloses, 90) ?: return@filter false
            passesProfitability(return1Y, return90D, settings)
        }
    }
}
