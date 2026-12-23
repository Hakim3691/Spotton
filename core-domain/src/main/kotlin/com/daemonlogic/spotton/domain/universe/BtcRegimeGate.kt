package com.daemonlogic.spotton.domain.universe

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * BTC regime gate: pauses new buys when BTC is in a sharp breakdown.
 * Pure function over recorded BTC daily closes.
 */
object BtcRegimeGate {
    /**
     * True when new buys are allowed. Computes the rolling return over [lookbackDays]
     * (default 7) and requires it to be >= [thresholdPercent] (default -5.0).
     */
    fun allowsNewBuys(
        btcCloses: List<BigDecimal>,
        lookbackDays: Int = 7,
        thresholdPercent: BigDecimal = BigDecimal("-5.0"),
    ): Boolean {
        if (btcCloses.size < lookbackDays + 1) return true
        val start = btcCloses[btcCloses.size - 1 - lookbackDays]
        val end = btcCloses.last()
        if (start.signum() <= 0) return true
        val ret = end
            .subtract(start)
            .divide(start, 10, RoundingMode.HALF_UP)
            .multiply(BigDecimal("100"))
        return ret.compareTo(thresholdPercent) >= 0
    }
}
