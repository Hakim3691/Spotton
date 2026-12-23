package com.daemonlogic.spotton.domain.model

import java.math.BigDecimal
import java.math.RoundingMode

enum class SlotSizingMode {
    DYNAMIC_MIN_NOTIONAL,
}

/**
 * Editable settings. Defaults follow section 9 of the Spotton PRD & TRD (v1.0).
 */
data class SpottonSettings(
    val quoteAsset: String = "USDT",
    val paperCapital: BigDecimal = BigDecimal("100.00"),
    val liveCapital: BigDecimal = BigDecimal("100.00"),
    val slotSizingMode: SlotSizingMode = SlotSizingMode.DYNAMIC_MIN_NOTIONAL,
    val optionalMaxSlots: Int? = null,
    val minHistoryDays: Int = 730,
    val minReturn1YPercent: BigDecimal = BigDecimal("0.00"),
    val minReturn90DPercent: BigDecimal = BigDecimal("-15.0"),
    val minNetEdgePercent: BigDecimal = BigDecimal("0.25"),
    val feeAndRoundingBufferPercent: BigDecimal = BigDecimal("5.00"),
    val useBnbFees: Boolean = true,
    val standardFeePercent: BigDecimal = BigDecimal("0.10"),
    val bnbDiscountedFeePercent: BigDecimal = BigDecimal("0.075"),
    val buyGraceBars: Int = 2,
    val symbolCooldownHours: Int = 3,
    val maxHoldHours: Int = 24,
    val paperMode: Boolean = true,
) {
    init {
        require(quoteAsset.isNotBlank()) { "quoteAsset must not be blank" }
        require(paperCapital.signum() > 0) { "paperCapital must be positive" }
        require(liveCapital.signum() > 0) { "liveCapital must be positive" }
        require(optionalMaxSlots == null || optionalMaxSlots > 0) { "optionalMaxSlots must be positive or null" }
        require(minHistoryDays > 0) { "minHistoryDays must be positive" }
        require(minReturn90DPercent <= BigDecimal.ZERO) { "minReturn90DPercent must be zero or negative" }
        require(minNetEdgePercent >= BigDecimal.ZERO) { "minNetEdgePercent must not be negative" }
        require(feeAndRoundingBufferPercent >= BigDecimal.ZERO) { "feeAndRoundingBufferPercent must not be negative" }
        require(standardFeePercent >= BigDecimal.ZERO) { "standardFeePercent must not be negative" }
        require(bnbDiscountedFeePercent >= BigDecimal.ZERO) { "bnbDiscountedFeePercent must not be negative" }
        require(buyGraceBars >= 0) { "buyGraceBars must not be negative" }
        require(symbolCooldownHours >= 0) { "symbolCooldownHours must not be negative" }
        require(maxHoldHours > 0) { "maxHoldHours must be positive" }
    }

    /** Active fee rate per side as a fraction (0.00075 with BNB discount, 0.001 otherwise). */
    val feeRatePerSide: BigDecimal
        get() = (if (useBnbFees) bnbDiscountedFeePercent else standardFeePercent).percentToFraction()

    val buyFeeRate: BigDecimal
        get() = feeRatePerSide

    val sellFeeRate: BigDecimal
        get() = feeRatePerSide

    /** Minimum net edge after round-trip fees as a fraction (0.0025 for 0.25%). */
    val minNetEdge: BigDecimal
        get() = minNetEdgePercent.percentToFraction()

    /** Buffer added to minNotional for fees and rounding as a fraction (0.05 for 5%). */
    val feeAndRoundingBuffer: BigDecimal
        get() = feeAndRoundingBufferPercent.percentToFraction()

    val buyGraceMs: Long
        get() = buyGraceBars * MINUTE_MS

    val symbolCooldownMs: Long
        get() = symbolCooldownHours * HOUR_MS

    val maxHoldMs: Long
        get() = maxHoldHours * HOUR_MS

    fun capital(paper: Boolean = paperMode): BigDecimal = if (paper) paperCapital else liveCapital

    fun orderFloor(price: BigDecimal, qty: BigDecimal): BigDecimal =
        price.multiply(qty).setScale(NOTIONAL_SCALE, RoundingMode.DOWN)

    companion object {
        const val MINUTE_MS: Long = 60_000L
        const val HOUR_MS: Long = 3_600_000L
        const val NOTIONAL_SCALE: Int = 8

        private fun BigDecimal.percentToFraction(): BigDecimal =
            divide(BigDecimal("100"), 10, RoundingMode.HALF_UP)
    }
}
