package com.daemonlogic.spotton.domain.universe

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class BtcRegimeGateTest {
    @Test
    fun `allows buys when btc return above threshold`() {
        val closes = (1..10).map { BigDecimal((100 + it).toString()) }
        assertTrue(BtcRegimeGate.allowsNewBuys(closes))
    }

    @Test
    fun `blocks buys on sharp breakdown`() {
        val closes = listOf(BigDecimal("100"), BigDecimal("90"))
        // 7-day lookback needs 8 points; use 8 with big drop
        val series = listOf(
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("90"),
        )
        assertFalse(BtcRegimeGate.allowsNewBuys(series))
    }

    @Test
    fun `insufficient data allows buys`() {
        assertTrue(BtcRegimeGate.allowsNewBuys(listOf(BigDecimal("100"), BigDecimal("90"))))
    }

    @Test
    fun `nonpositive start allows buys`() {
        val series = listOf(BigDecimal.ZERO, BigDecimal("10")) + List(7) { BigDecimal("10") }
        assertTrue(BtcRegimeGate.allowsNewBuys(series))
    }

    @Test
    fun `custom threshold`() {
        val series = listOf(
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("96"),
        )
        assertFalse(BtcRegimeGate.allowsNewBuys(series, thresholdPercent = BigDecimal("-3.0")))
        assertTrue(BtcRegimeGate.allowsNewBuys(series, thresholdPercent = BigDecimal("-10.0")))
    }
}
