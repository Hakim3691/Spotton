package com.daemonlogic.spotton.domain.math

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class OrderMathTest {
    private fun bd(value: String): BigDecimal = BigDecimal(value)

    @Test
    fun `rounds quantity down to step size`() {
        assertEquals(bd("0.123"), OrderMath.roundDownToStep(bd("0.12399"), bd("0.001")))
    }

    @Test
    fun `rounds price up to tick size`() {
        assertEquals(bd("100.46"), OrderMath.roundUpToStep(bd("100.4501"), bd("0.01")))
        assertEquals(bd("100.45"), OrderMath.roundUpToStep(bd("100.45"), bd("0.01")))
    }

    @Test
    fun `required notional adds the fee and rounding buffer`() {
        val buffer = bd("0.05")
        assertEquals(0, bd("5.25").compareTo(OrderMath.requiredNotional(bd("5.00"), buffer)))
        assertEquals(0, bd("10.50").compareTo(OrderMath.requiredNotional(bd("10.00"), buffer)))
    }

    @Test
    fun `sell price floor covers both fees and minimum edge`() {
        val floor = OrderMath.sellPriceFloor(
            entryPrice = bd("100.00"),
            buyFeeRate = bd("0.001"),
            sellFeeRate = bd("0.001"),
            minNetEdge = bd("0.0025"),
            tickSize = bd("0.01"),
        )
        assertEquals(bd("100.46"), floor)
        assertTrue(OrderMath.netEdgeFraction(bd("100.00"), floor, bd("0.001"), bd("0.001")) >= bd("0.0025"))
    }

    @Test
    fun `net edge is negative below the sell floor`() {
        val edge = OrderMath.netEdgeFraction(bd("100.00"), bd("100.44"), bd("0.001"), bd("0.001"))
        assertTrue(edge < bd("0.0025"))
    }

    @Test
    fun `net pnl subtracts buy and sell fees`() {
        val pnl = OrderMath.netPnl(bd("100.00"), bd("101.00"), bd("0.05"), bd("0.001"), bd("0.001"))
        assertEquals(bd("0.03995000"), pnl)
    }

    @Test
    fun `min notional after fee rejects a dust order`() {
        assertFalse(OrderMath.meetsMinNotionalAfterFee(bd("5.00"), bd("1.00"), bd("5.00"), bd("0.001")))
        assertTrue(OrderMath.meetsMinNotionalAfterFee(bd("5.01"), bd("1.00"), bd("5.00"), bd("0.001")))
    }

    @Test
    fun `affordable quantity respects step size and post fee min notional`() {
        val qty = OrderMath.affordableQty(
            availableQuote = bd("100.00"),
            price = bd("10.00"),
            stepSize = bd("0.001"),
            minQty = bd("0.001"),
            minNotional = bd("5.00"),
            buyFeeRate = bd("0.001"),
        )
        assertEquals(bd("10.000"), qty)
        assertTrue(OrderMath.meetsMinNotionalAfterFee(qty, bd("10.00"), bd("5.00"), bd("0.001")))
    }

    @Test
    fun `affordable quantity returns zero when balance is below min notional`() {
        val qty = OrderMath.affordableQty(
            availableQuote = bd("4.00"),
            price = bd("1.00"),
            stepSize = bd("0.001"),
            minQty = bd("0.001"),
            minNotional = bd("5.00"),
            buyFeeRate = bd("0.001"),
        )
        assertEquals(0, BigDecimal.ZERO.compareTo(qty))
    }
}
