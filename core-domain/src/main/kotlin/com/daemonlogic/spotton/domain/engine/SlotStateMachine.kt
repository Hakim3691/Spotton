package com.daemonlogic.spotton.domain.engine

import com.daemonlogic.spotton.domain.math.OrderMath
import com.daemonlogic.spotton.domain.model.Slot
import com.daemonlogic.spotton.domain.model.SlotState
import com.daemonlogic.spotton.domain.model.SpottonSettings
import java.math.BigDecimal

sealed interface SlotEvent {
    /** Cumulative fill update from the user data stream or an active-order poll. */
    data class BuyProgress(
        val filledQty: BigDecimal,
        val avgPrice: BigDecimal,
    ) : SlotEvent

    /** Engine asks if the buy order passed T_buy_eta + grace buffer. */
    data class BuyTimeoutCheck(
        val nowMs: Long,
    ) : SlotEvent

    /** The sell order was accepted by Binance. */
    data class SellPlaced(
        val orderId: Long,
        val price: BigDecimal,
    ) : SlotEvent

    /** The sell order filled. */
    data class SellFilled(
        val nowMs: Long,
        val filledQty: BigDecimal,
        val avgPrice: BigDecimal,
    ) : SlotEvent

    /** Engine asks if the symbol cooldown is over. */
    data class CooldownElapsed(
        val nowMs: Long,
    ) : SlotEvent

    /** Kill switch step 1: cancel open buys, keep live Limit Sells on Binance. */
    data class EmergencyPause(
        val nowMs: Long,
    ) : SlotEvent
}

sealed interface SlotEffect {
    data class CancelBuy(
        val symbol: String,
        val orderId: Long?,
    ) : SlotEffect

    data class RequestSell(
        val symbol: String,
        val qty: BigDecimal,
        val entryPrice: BigDecimal,
    ) : SlotEffect

    data class LogDust(
        val symbol: String,
        val filledQty: BigDecimal,
        val filledNotional: BigDecimal,
    ) : SlotEffect

    data class RecordLedger(
        val symbol: String,
        val entryPrice: BigDecimal,
        val exitPrice: BigDecimal,
        val qty: BigDecimal,
        val netPnlQuote: BigDecimal,
    ) : SlotEffect

    data class ReleaseSlot(
        val slotId: Long,
    ) : SlotEffect
}

data class SlotTransition(
    val slot: Slot,
    val effects: List<SlotEffect> = emptyList(),
)

/**
 * Pure slot state machine. No clock, no network, no storage.
 * The caller applies the returned slot and runs the effects.
 */
object SlotStateMachine {
    fun onEvent(slot: Slot, event: SlotEvent, settings: SpottonSettings): SlotTransition =
        when (event) {
            is SlotEvent.BuyProgress -> onBuyProgress(slot, event)
            is SlotEvent.BuyTimeoutCheck -> onBuyTimeoutCheck(slot, event, settings)
            is SlotEvent.SellPlaced -> onSellPlaced(slot, event)
            is SlotEvent.SellFilled -> onSellFilled(slot, event, settings)
            is SlotEvent.CooldownElapsed -> onCooldownElapsed(slot, event)
            is SlotEvent.EmergencyPause -> onEmergencyPause(slot, event, settings)
        }

    private fun onBuyProgress(slot: Slot, event: SlotEvent.BuyProgress): SlotTransition {
        if (slot.state != SlotState.BUY_PENDING) return SlotTransition(slot)
        require(event.filledQty >= BigDecimal.ZERO) { "filledQty must not be negative" }
        val filled = minOf(event.filledQty, slot.orderQty)
        val updated = slot.copy(filledQty = filled, avgEntryPrice = event.avgPrice)
        if (filled < slot.orderQty) return SlotTransition(updated)
        return SlotTransition(
            slot = updated.copy(state = SlotState.HOLDING),
            effects = listOf(SlotEffect.RequestSell(slot.symbol, filled, event.avgPrice)),
        )
    }

    private fun onBuyTimeoutCheck(
        slot: Slot,
        event: SlotEvent.BuyTimeoutCheck,
        settings: SpottonSettings,
    ): SlotTransition {
        if (slot.state != SlotState.BUY_PENDING) return SlotTransition(slot)
        if (event.nowMs < slot.tBuyEtaMs + settings.buyGraceMs) return SlotTransition(slot)
        return cancelBuyAndSettle(slot, event.nowMs, settings)
    }

    private fun onSellPlaced(slot: Slot, event: SlotEvent.SellPlaced): SlotTransition {
        if (slot.state != SlotState.HOLDING) return SlotTransition(slot)
        return SlotTransition(
            slot = slot.copy(state = SlotState.SELL_PENDING, sellOrderId = event.orderId, sellPrice = event.price),
        )
    }

    private fun onSellFilled(
        slot: Slot,
        event: SlotEvent.SellFilled,
        settings: SpottonSettings,
    ): SlotTransition {
        if (slot.state != SlotState.SELL_PENDING) return SlotTransition(slot)
        val entry = slot.avgEntryPrice ?: slot.buyPrice
        val pnl = OrderMath.netPnl(entry, event.avgPrice, event.filledQty, settings.buyFeeRate, settings.sellFeeRate)
        return SlotTransition(
            slot = slot.copy(
                state = SlotState.COOLDOWN,
                filledQty = event.filledQty,
                sellPrice = event.avgPrice,
                cooldownUntilMs = event.nowMs + settings.symbolCooldownMs,
            ),
            effects = listOf(
                SlotEffect.RecordLedger(slot.symbol, entry, event.avgPrice, event.filledQty, pnl),
            ),
        )
    }

    private fun onCooldownElapsed(slot: Slot, event: SlotEvent.CooldownElapsed): SlotTransition {
        if (slot.state != SlotState.COOLDOWN) return SlotTransition(slot)
        val until = slot.cooldownUntilMs ?: return SlotTransition(slot)
        if (event.nowMs < until) return SlotTransition(slot)
        return SlotTransition(slot = slot, effects = listOf(SlotEffect.ReleaseSlot(slot.slotId)))
    }

    private fun onEmergencyPause(
        slot: Slot,
        event: SlotEvent.EmergencyPause,
        settings: SpottonSettings,
    ): SlotTransition {
        if (slot.state != SlotState.BUY_PENDING) return SlotTransition(slot)
        return cancelBuyAndSettle(slot, event.nowMs, settings)
    }

    /**
     * Shared path for a buy timeout and kill switch step 1.
     * Cancels the remaining buy. If the filled value still meets minNotional, the slot moves
     * to HOLDING so a sell is posted. Otherwise it is dust and the slot moves to COOLDOWN.
     */
    private fun cancelBuyAndSettle(
        slot: Slot,
        nowMs: Long,
        settings: SpottonSettings,
    ): SlotTransition {
        var effects = listOf<SlotEffect>(SlotEffect.CancelBuy(slot.symbol, slot.buyOrderId))
        if (slot.filledQty > BigDecimal.ZERO) {
            val entry = slot.avgEntryPrice ?: slot.buyPrice
            if (slot.filledNotional >= slot.rules.minNotional) {
                effects = effects + SlotEffect.RequestSell(slot.symbol, slot.filledQty, entry)
                return SlotTransition(slot = slot.copy(state = SlotState.HOLDING), effects = effects)
            }
            effects = effects + SlotEffect.LogDust(slot.symbol, slot.filledQty, slot.filledNotional)
        }
        return SlotTransition(
            slot = slot.copy(state = SlotState.COOLDOWN, cooldownUntilMs = nowMs + settings.symbolCooldownMs),
            effects = effects,
        )
    }
}
