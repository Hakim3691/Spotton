package com.daemonlogic.spotton.domain.engine

import com.daemonlogic.spotton.domain.model.Slot
import com.daemonlogic.spotton.domain.model.SlotState
import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.model.SymbolRules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class SlotStateMachineTest {
    private val settings = SpottonSettings()
    private val rules = SymbolRules(
        symbol = "AAAUSDT",
        quoteAsset = "USDT",
        tickSize = BigDecimal("0.01"),
        stepSize = BigDecimal("0.001"),
        minQty = BigDecimal("0.001"),
        minNotional = BigDecimal("5.00"),
    )
    private val eta = 1_000_000L

    private fun buyPending(): Slot = Slot(
        slotId = 7,
        symbol = "AAAUSDT",
        state = SlotState.BUY_PENDING,
        rules = rules,
        orderQty = BigDecimal("5.000"),
        buyPrice = BigDecimal("1.00"),
        buyOrderId = 55,
        tBuyEtaMs = eta,
    )

    @Test
    fun `full buy fill moves to holding and requests a sell`() {
        val result = SlotStateMachine.onEvent(
            buyPending(),
            SlotEvent.BuyProgress(BigDecimal("5.000"), BigDecimal("1.00")),
            settings,
        )
        assertEquals(SlotState.HOLDING, result.slot.state)
        assertEquals(listOf(SlotEffect.RequestSell("AAAUSDT", BigDecimal("5.000"), BigDecimal("1.00"))), result.effects)
    }

    @Test
    fun `buy timeout does nothing inside the grace window`() {
        val result = SlotStateMachine.onEvent(
            buyPending(),
            SlotEvent.BuyTimeoutCheck(eta + settings.buyGraceMs - 1),
            settings,
        )
        assertEquals(SlotState.BUY_PENDING, result.slot.state)
        assertTrue(result.effects.isEmpty())
    }

    @Test
    fun `unfilled buy timeout cancels and releases the slot to cooldown`() {
        val now = eta + settings.buyGraceMs
        val result = SlotStateMachine.onEvent(buyPending(), SlotEvent.BuyTimeoutCheck(now), settings)
        assertEquals(SlotState.COOLDOWN, result.slot.state)
        assertEquals(now + settings.symbolCooldownMs, result.slot.cooldownUntilMs)
        assertEquals(listOf(SlotEffect.CancelBuy("AAAUSDT", 55)), result.effects)
    }

    @Test
    fun `partial fill above minNotional after timeout cancels remainder and posts a sell`() {
        val slot = buyPending().copy(filledQty = BigDecimal("5.000"), avgEntryPrice = BigDecimal("1.00"))
        val result = SlotStateMachine.onEvent(slot, SlotEvent.BuyTimeoutCheck(eta + settings.buyGraceMs), settings)
        assertEquals(SlotState.HOLDING, result.slot.state)
        assertEquals(
            listOf(
                SlotEffect.CancelBuy("AAAUSDT", 55),
                SlotEffect.RequestSell("AAAUSDT", BigDecimal("5.000"), BigDecimal("1.00")),
            ),
            result.effects,
        )
    }

    @Test
    fun `partial fill below minNotional is dust and goes to cooldown`() {
        val slot = buyPending().copy(filledQty = BigDecimal("1.000"), avgEntryPrice = BigDecimal("1.00"))
        val now = eta + settings.buyGraceMs
        val result = SlotStateMachine.onEvent(slot, SlotEvent.BuyTimeoutCheck(now), settings)
        assertEquals(SlotState.COOLDOWN, result.slot.state)
        assertEquals(
            listOf(
                SlotEffect.CancelBuy("AAAUSDT", 55),
                SlotEffect.LogDust("AAAUSDT", BigDecimal("1.000"), BigDecimal("1.00000")),
            ),
            result.effects,
        )
    }

    @Test
    fun `sell placed then filled records ledger and starts cooldown`() {
        val holding = buyPending().copy(
            state = SlotState.HOLDING,
            filledQty = BigDecimal("5.000"),
            avgEntryPrice = BigDecimal("1.00"),
        )
        val placed = SlotStateMachine.onEvent(holding, SlotEvent.SellPlaced(88, BigDecimal("1.01")), settings)
        assertEquals(SlotState.SELL_PENDING, placed.slot.state)
        assertEquals(88L, placed.slot.sellOrderId)

        val now = eta + 60_000
        val filled = SlotStateMachine.onEvent(
            placed.slot,
            SlotEvent.SellFilled(now, BigDecimal("5.000"), BigDecimal("1.01")),
            settings,
        )
        assertEquals(SlotState.COOLDOWN, filled.slot.state)
        assertEquals(now + settings.symbolCooldownMs, filled.slot.cooldownUntilMs)
        val ledger = filled.effects.single() as SlotEffect.RecordLedger
        assertTrue(ledger.netPnlQuote > BigDecimal.ZERO)
    }

    @Test
    fun `cooldown elapsed releases the slot`() {
        val cooling = buyPending().copy(state = SlotState.COOLDOWN, cooldownUntilMs = 5_000)
        assertEquals(emptyList<SlotEffect>(), SlotStateMachine.onEvent(cooling, SlotEvent.CooldownElapsed(4_999), settings).effects)
        assertEquals(
            listOf(SlotEffect.ReleaseSlot(7)),
            SlotStateMachine.onEvent(cooling, SlotEvent.CooldownElapsed(5_000), settings).effects,
        )
    }

    @Test
    fun `kill switch step one cancels open buys but leaves live sells alone`() {
        val paused = SlotStateMachine.onEvent(buyPending(), SlotEvent.EmergencyPause(2_000), settings)
        assertEquals(SlotState.COOLDOWN, paused.slot.state)
        assertEquals(listOf(SlotEffect.CancelBuy("AAAUSDT", 55)), paused.effects)

        val selling = buyPending().copy(state = SlotState.SELL_PENDING, sellOrderId = 88)
        val untouched = SlotStateMachine.onEvent(selling, SlotEvent.EmergencyPause(2_000), settings)
        assertEquals(SlotState.SELL_PENDING, untouched.slot.state)
        assertTrue(untouched.effects.isEmpty())
    }
}
