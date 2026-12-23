package com.daemonlogic.spotton.domain.math

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Deterministic order math. All values are BigDecimal; no Double or Float enters this path.
 */
object OrderMath {
    const val SCALE: Int = 8

    /** Rounds [value] down to the nearest multiple of [step] (LOT_SIZE.stepSize, PRICE_FILTER.tickSize). */
    fun roundDownToStep(value: BigDecimal, step: BigDecimal): BigDecimal {
        require(step.signum() > 0) { "step must be positive" }
        require(value.signum() >= 0) { "value must not be negative" }
        val units = value.divide(step, 0, RoundingMode.DOWN)
        return units.multiply(step).setScale(step.scale().coerceAtLeast(0), RoundingMode.DOWN)
    }

    /** Rounds [value] up to the nearest multiple of [step]. */
    fun roundUpToStep(value: BigDecimal, step: BigDecimal): BigDecimal {
        require(step.signum() > 0) { "step must be positive" }
        require(value.signum() >= 0) { "value must not be negative" }
        val units = value.divide(step, 0, RoundingMode.CEILING)
        return units.multiply(step).setScale(step.scale().coerceAtLeast(0), RoundingMode.CEILING)
    }

    /**
     * Required order notional for one slot:
     * RequiredNotional = minNotional * (1 + feeAndRoundingBuffer).
     */
    fun requiredNotional(minNotional: BigDecimal, feeAndRoundingBuffer: BigDecimal): BigDecimal {
        require(minNotional.signum() > 0) { "minNotional must be positive" }
        require(feeAndRoundingBuffer.signum() >= 0) { "buffer must not be negative" }
        return minNotional.multiply(BigDecimal.ONE.add(feeAndRoundingBuffer)).setScale(SCALE, RoundingMode.CEILING)
    }

    /**
     * Sell price floor. It meets the PRD clamp SellPrice >= EntryPrice * (1 + BuyFee + SellFee + MinNetEdge)
     * and is solved exactly so that the fee-net edge after both fees is at least minNetEdge:
     * entry * (1 + buyFee) * (1 + minNetEdge) / (1 - sellFee), rounded up to the symbol tick size.
     */
    fun sellPriceFloor(
        entryPrice: BigDecimal,
        buyFeeRate: BigDecimal,
        sellFeeRate: BigDecimal,
        minNetEdge: BigDecimal,
        tickSize: BigDecimal,
    ): BigDecimal {
        require(entryPrice.signum() > 0) { "entryPrice must be positive" }
        require(sellFeeRate < BigDecimal.ONE) { "sellFeeRate must be below 1" }
        val numerator = entryPrice
            .multiply(BigDecimal.ONE.add(buyFeeRate))
            .multiply(BigDecimal.ONE.add(minNetEdge))
        val exact = numerator.divide(BigDecimal.ONE.subtract(sellFeeRate), 16, RoundingMode.CEILING)
        val docClamp = entryPrice.multiply(
            BigDecimal.ONE
                .add(buyFeeRate)
                .add(sellFeeRate)
                .add(minNetEdge),
        )
        val floor = exact.max(docClamp)
        return roundUpToStep(floor.setScale(SCALE, RoundingMode.CEILING), tickSize)
    }

    /** Net profit fraction of a round trip: (exit * (1 - sellFee) - entry * (1 + buyFee)) / entry. */
    fun netEdgeFraction(
        entryPrice: BigDecimal,
        exitPrice: BigDecimal,
        buyFeeRate: BigDecimal,
        sellFeeRate: BigDecimal,
    ): BigDecimal {
        require(entryPrice.signum() > 0) { "entryPrice must be positive" }
        require(exitPrice.signum() >= 0) { "exitPrice must not be negative" }
        val cost = entryPrice.multiply(BigDecimal.ONE.add(buyFeeRate))
        val proceeds = exitPrice.multiply(BigDecimal.ONE.subtract(sellFeeRate))
        return proceeds.subtract(cost).divide(entryPrice, 10, RoundingMode.HALF_UP)
    }

    /** Realized net P&L in quote asset, after both fees. */
    fun netPnl(
        entryPrice: BigDecimal,
        exitPrice: BigDecimal,
        qty: BigDecimal,
        buyFeeRate: BigDecimal,
        sellFeeRate: BigDecimal,
    ): BigDecimal {
        require(qty.signum() >= 0) { "qty must not be negative" }
        val cost = entryPrice.multiply(qty).multiply(BigDecimal.ONE.add(buyFeeRate))
        val proceeds = exitPrice.multiply(qty).multiply(BigDecimal.ONE.subtract(sellFeeRate))
        return proceeds.subtract(cost).setScale(SCALE, RoundingMode.HALF_UP)
    }

    /**
     * True when the buy order still meets minNotional after a non-BNB fee is taken from
     * the received base quantity: qty * (1 - buyFeeRate) * price >= minNotional.
     */
    fun meetsMinNotionalAfterFee(
        qty: BigDecimal,
        price: BigDecimal,
        minNotional: BigDecimal,
        buyFeeRate: BigDecimal,
    ): Boolean {
        val effectiveQty = qty.multiply(BigDecimal.ONE.subtract(buyFeeRate))
        return effectiveQty.multiply(price) >= minNotional
    }

    /**
     * Largest compliant buy quantity for a price and quote balance. Rounds down to stepSize,
     * never exceeds the balance, and enforces minQty and minNotional after fees.
     */
    fun affordableQty(
        availableQuote: BigDecimal,
        price: BigDecimal,
        stepSize: BigDecimal,
        minQty: BigDecimal,
        minNotional: BigDecimal,
        buyFeeRate: BigDecimal,
    ): BigDecimal {
        require(price.signum() > 0) { "price must be positive" }
        if (availableQuote.signum() <= 0) return BigDecimal.ZERO
        val rawQty = availableQuote.divide(price, 16, RoundingMode.DOWN)
        var qty = roundDownToStep(rawQty, stepSize)
        // Fees reduce the effective base quantity, so step down until the filtered notional holds.
        while (qty >= minQty && !meetsMinNotionalAfterFee(qty, price, minNotional, buyFeeRate)) {
            qty = qty.subtract(stepSize)
        }
        return if (qty >= minQty) qty else BigDecimal.ZERO
    }
}
