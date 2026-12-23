package com.daemonlogic.spotton.domain.engine

import com.daemonlogic.spotton.domain.math.OrderMath
import com.daemonlogic.spotton.domain.model.Slot
import com.daemonlogic.spotton.domain.model.SlotState
import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.model.SymbolRules
import java.math.BigDecimal

/**
 * Dynamic slot sizing from real exchange minNotional. No fixed slot count or fixed order size.
 */
object SlotSizing {
    /** Required notional for one slot on this symbol: minNotional * (1 + fee/rounding buffer). */
    fun requiredNotional(rules: SymbolRules, settings: SpottonSettings): BigDecimal =
        OrderMath.requiredNotional(rules.minNotional, settings.feeAndRoundingBuffer)

    /** True when availableQuote can fund at least one candidate slot. */
    fun canFundAny(
        availableQuote: BigDecimal,
        candidates: Collection<SymbolRules>,
        settings: SpottonSettings,
    ): Boolean = availableQuote.signum() > 0 &&
        candidates.any { availableQuote >= requiredNotional(it, settings) }

    /**
     * How many concurrent slots availableQuote can fund. Cheapest required notional first.
     * Capped by settings.optionalMaxSlots when the user sets one.
     */
    fun affordableSlotCount(
        availableQuote: BigDecimal,
        candidates: Collection<SymbolRules>,
        settings: SpottonSettings,
    ): Int {
        if (availableQuote.signum() <= 0) return 0
        val cap = settings.optionalMaxSlots ?: Int.MAX_VALUE
        var remaining = availableQuote
        var count = 0
        for (cost in candidates.map { requiredNotional(it, settings) }.sorted()) {
            if (count >= cap || remaining < cost) break
            remaining = remaining.subtract(cost)
            count++
        }
        return count
    }

    /** Estimated additional slots: affordable slots minus slots that already hold capital. */
    fun estimatedAdditionalSlots(
        availableQuote: BigDecimal,
        candidates: Collection<SymbolRules>,
        settings: SpottonSettings,
        activeSlots: Int,
    ): Int {
        val cap = settings.optionalMaxSlots ?: Int.MAX_VALUE
        val affordable = affordableSlotCount(availableQuote, candidates, settings)
        return maxOf(0, minOf(affordable, maxOf(0, cap - activeSlots)))
    }

    /**
     * Slots that tie up capital: BUY_PENDING, HOLDING and SELL_PENDING.
     * A filled slot counts its filled notional; an unfilled buy counts its reserved notional.
     */
    fun deployedQuote(slots: Collection<Slot>): BigDecimal =
        slots
            .filter { it.state != SlotState.COOLDOWN }
            .fold(BigDecimal.ZERO) { acc, slot ->
                val used = if (slot.filledQty.signum() > 0) slot.filledNotional else slot.orderQty.multiply(slot.buyPrice)
                acc.add(used)
            }

    /** Available capital = configured capital cap minus deployed capital, never below zero. */
    fun availableQuote(
        capitalCap: BigDecimal,
        slots: Collection<Slot>,
    ): BigDecimal = capitalCap.subtract(deployedQuote(slots)).max(BigDecimal.ZERO)
}
