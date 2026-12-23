package com.daemonlogic.spotton.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class SettingsTest {
    @Test
    fun `defaults match the PRD section 9 table`() {
        val settings = SpottonSettings()
        assertEquals("USDT", settings.quoteAsset)
        assertEquals(BigDecimal("100.00"), settings.paperCapital)
        assertEquals(BigDecimal("100.00"), settings.liveCapital)
        assertEquals(SlotSizingMode.DYNAMIC_MIN_NOTIONAL, settings.slotSizingMode)
        assertEquals(null, settings.optionalMaxSlots)
        assertEquals(730, settings.minHistoryDays)
        assertEquals(BigDecimal("0.00"), settings.minReturn1YPercent)
        assertEquals(BigDecimal("-15.0"), settings.minReturn90DPercent)
        assertEquals(BigDecimal("0.25"), settings.minNetEdgePercent)
        assertTrue(settings.useBnbFees)
        assertEquals(2, settings.buyGraceBars)
        assertEquals(3, settings.symbolCooldownHours)
        assertTrue(settings.paperMode)
    }

    @Test
    fun `fee rate uses BNB discount when enabled`() {
        assertTrue(SpottonSettings(useBnbFees = true).feeRatePerSide.compareTo(BigDecimal("0.00075")) == 0)
        assertTrue(SpottonSettings(useBnbFees = false).feeRatePerSide.compareTo(BigDecimal("0.001")) == 0)
    }

    @Test
    fun `capital is editable for paper and live separately`() {
        val settings = SpottonSettings(paperCapital = BigDecimal("250.50"), liveCapital = BigDecimal("75.25"))
        assertEquals(BigDecimal("250.50"), settings.capital(paper = true))
        assertEquals(BigDecimal("75.25"), settings.capital(paper = false))
    }

    @Test
    fun `capital must be positive`() {
        assertThrows(IllegalArgumentException::class.java) {
            SpottonSettings(paperCapital = BigDecimal.ZERO)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SpottonSettings(liveCapital = BigDecimal("-1.00"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SpottonSettings(optionalMaxSlots = 0)
        }
        assertFalse(SpottonSettings().paperMode.not())
    }
}
