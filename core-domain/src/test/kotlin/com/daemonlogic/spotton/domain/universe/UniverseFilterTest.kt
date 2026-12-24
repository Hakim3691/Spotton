package com.daemonlogic.spotton.domain.universe

import com.daemonlogic.spotton.domain.model.SpottonSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class UniverseFilterTest {
    private val settings = SpottonSettings()

    @Test
    fun `leveraged token suffixes are detected`() {
        assertTrue(UniverseFilter.isLeveragedToken("BTCUP"))
        assertTrue(UniverseFilter.isLeveragedToken("ETHDOWN"))
        assertTrue(UniverseFilter.isLeveragedToken("FOOBULL"))
        assertTrue(UniverseFilter.isLeveragedToken("BARBEAR"))
        assertTrue(UniverseFilter.isLeveragedToken("X3L"))
        assertFalse(UniverseFilter.isLeveragedToken("BTC"))
        assertFalse(UniverseFilter.isLeveragedToken("UPPER")) // length guard
    }

    @Test
    fun `stablecoin pairs are detected`() {
        assertTrue(UniverseFilter.isStablecoinPair("USDT", "USDC"))
        assertFalse(UniverseFilter.isStablecoinPair("BTC", "USDT"))
    }

    @Test
    fun `exchange filter keeps only trading matching quote`() {
        val raw =
            RawSymbol("BTCUSDT", "BTC", "USDT", "TRADING", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))
        assertTrue(UniverseFilter.passesExchangeFilter(raw, "USDT"))
        assertFalse(UniverseFilter.passesExchangeFilter(raw.copy(status = "HALT"), "USDT"))
        assertFalse(UniverseFilter.passesExchangeFilter(raw.copy(quoteAsset = "BTC"), "USDT"))
        assertFalse(UniverseFilter.passesExchangeFilter(raw.copy(baseAsset = "BTCUP"), "USDT"))
        assertFalse(UniverseFilter.passesExchangeFilter(raw.copy(baseAsset = "USDT", quoteAsset = "USDC"), "USDT"))
    }

    @Test
    fun `filterExchangeInfo filters list`() {
        val a =
            RawSymbol("BTCUSDT", "BTC", "USDT", "TRADING", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))
        val b = RawSymbol("ETHBTC", "ETH", "BTC", "TRADING", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))
        assertEquals(1, UniverseFilter.filterExchangeInfo(listOf(a, b), "USDT").size)
    }

    @Test
    fun `history gate requires 730 candles`() {
        val short = SymbolHistory("X", List(729) { BigDecimal("1") })
        val enough = SymbolHistory("X", List(730) { BigDecimal("1") })
        assertFalse(UniverseFilter.hasEnoughHistory(short, 730))
        assertTrue(UniverseFilter.hasEnoughHistory(enough, 730))
    }

    @Test
    fun `rolling return over 365 180 90 30 days`() {
        val closes = (1..400).map { BigDecimal(it.toString()) }
        val r365 = UniverseFilter.rollingReturnPercent(closes, 365)
        val r180 = UniverseFilter.rollingReturnPercent(closes, 180)
        val r90 = UniverseFilter.rollingReturnPercent(closes, 90)
        val r30 = UniverseFilter.rollingReturnPercent(closes, 30)
        assertTrue(r365 != null && r365.compareTo(BigDecimal.ZERO) > 0)
        assertTrue(r180 != null)
        assertTrue(r90 != null)
        assertTrue(r30 != null)
    }

    @Test
    fun `rolling return null when insufficient data or nonpositive start`() {
        assertNull(UniverseFilter.rollingReturnPercent(listOf(BigDecimal("1"), BigDecimal("2")), 365))
        assertNull(UniverseFilter.rollingReturnPercent(listOf(BigDecimal("0"), BigDecimal("2")), 1))
    }

    @Test
    fun `profitability gate`() {
        assertTrue(UniverseFilter.passesProfitability(BigDecimal("1.0"), BigDecimal("-10.0"), settings))
        assertFalse(UniverseFilter.passesProfitability(BigDecimal("0.0"), BigDecimal("0.0"), settings))
        assertFalse(UniverseFilter.passesProfitability(BigDecimal("1.0"), BigDecimal("-20.0"), settings))
    }

    @Test
    fun `funnel retains mature profitable symbols`() {
        val raw =
            RawSymbol("BTCUSDT", "BTC", "USDT", "TRADING", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))
        val closes = (1..800).map { BigDecimal(it.toString()) }
        val histories = mapOf("BTCUSDT" to SymbolHistory("BTCUSDT", closes))
        val result = UniverseFilter.funnel(listOf(raw), histories, settings)
        assertEquals(1, result.size)
    }
}
