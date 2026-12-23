package com.daemonlogic.spotton.domain.engine

import com.daemonlogic.spotton.domain.model.Slot
import com.daemonlogic.spotton.domain.model.SlotState
import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.model.SymbolRules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class SlotSizingTest {
    private val settings = SpottonSettings()

    private fun rules(symbol: String, minNotional: String): SymbolRules = SymbolRules(
        symbol = symbol,
        quoteAsset = "USDT",
        tickSize = BigDecimal("0.01"),
        stepSize = BigDecimal("0.001"),
        minQty = BigDecimal("0.001"),
        minNotional = BigDecimal(minNotional),
    )

    @Test
    fun `required notional is minNotional plus buffer`() {
        assertEquals(
            0,
            BigDecimal("5.25").compareTo(SlotSizing.requiredNotional(rules("AAAUSDT", "5.00"), settings)),
        )
        assertEquals(
            0,
            BigDecimal("10.50").compareTo(SlotSizing.requiredNotional(rules("BBBUSDT", "10.00"), settings)),
        )
    }

    @Test
    fun `free capital gate blocks a scan when one slot cannot be funded`() {
        val candidates = listOf(rules("AAAUSDT", "5.00"))
        assertFalse(SlotSizing.canFundAny(BigDecimal("5.00"), candidates, settings))
        assertTrue(SlotSizing.canFundAny(BigDecimal("5.25"), candidates, settings))
    }

    private fun manyCandidates(count: Int, minNotional: String): List<SymbolRules> =
        (1..count).map { rules("COIN${it}USDT", minNotional) }

    @Test
    fun `slot count scales with capital and minNotional`() {
        // 19 slots at 5.25 required notional each = 99.75, the 20th needs 105.00.
        assertEquals(19, SlotSizing.affordableSlotCount(BigDecimal("100.00"), manyCandidates(25, "5.00"), settings))
        // One candidate at minNotional 100.00 needs 105.00 with the buffer, so 100.00 funds none.
        assertEquals(0, SlotSizing.affordableSlotCount(BigDecimal("100.00"), manyCandidates(1, "100.00"), settings))
        assertEquals(1, SlotSizing.affordableSlotCount(BigDecimal("105.00"), manyCandidates(1, "100.00"), settings))
        assertEquals(0, SlotSizing.affordableSlotCount(BigDecimal("5.00"), manyCandidates(10, "5.00"), settings))
    }

    @Test
    fun `optional max slots caps the count`() {
        val capped = settings.copy(optionalMaxSlots = 3)
        assertEquals(3, SlotSizing.affordableSlotCount(BigDecimal("100.00"), manyCandidates(10, "5.00"), capped))
    }

    @Test
    fun `available capital subtracts deployed slots`() {
        val slot = Slot(
            slotId = 1,
            symbol = "AAAUSDT",
            state = SlotState.BUY_PENDING,
            rules = rules("AAAUSDT", "5.00"),
            orderQty = BigDecimal("5.25"),
            buyPrice = BigDecimal("1.00"),
            buyOrderId = 10,
            tBuyEtaMs = 1_000,
        )
        assertEquals(0, BigDecimal("5.25").compareTo(SlotSizing.deployedQuote(listOf(slot))))
        assertEquals(0, BigDecimal("94.75").compareTo(SlotSizing.availableQuote(BigDecimal("100.00"), listOf(slot))))
        assertEquals(0, BigDecimal.ZERO.compareTo(SlotSizing.availableQuote(BigDecimal("1.00"), listOf(slot))))
    }
}
