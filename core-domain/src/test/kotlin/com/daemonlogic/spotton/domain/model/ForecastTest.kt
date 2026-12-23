package com.daemonlogic.spotton.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class ForecastTest {
    private fun forecast(): Forecast = Forecast(
        symbol = "AAAUSDT",
        quantileLevels = listOf(0.11, 0.5, 0.91),
        quantilePaths = listOf(
            listOf(BigDecimal("1.00"), BigDecimal("0.95")),
            listOf(BigDecimal("1.02"), BigDecimal("1.01")),
            listOf(BigDecimal("1.05"), BigDecimal("1.08")),
        ),
        horizonSteps = 2,
        stepMs = 60_000,
    )

    @Test
    fun `reads a quantile at a horizon step`() {
        assertEquals(BigDecimal("1.01"), forecast().quantile(0.5, 1))
    }

    @Test
    fun `reports trough and peak across the horizon`() {
        assertEquals(BigDecimal("0.95"), forecast().trough())
        assertEquals(BigDecimal("1.08"), forecast().peak())
    }

    @Test
    fun `rejects a path with the wrong horizon length`() {
        assertThrows(IllegalArgumentException::class.java) {
            Forecast(
                symbol = "AAAUSDT",
                quantileLevels = listOf(0.5),
                quantilePaths = listOf(listOf(BigDecimal("1.00"))),
                horizonSteps = 2,
                stepMs = 60_000,
            )
        }
    }

    @Test
    fun `rejects unsorted quantile levels`() {
        assertThrows(IllegalArgumentException::class.java) {
            Forecast(
                symbol = "AAAUSDT",
                quantileLevels = listOf(0.9, 0.1),
                quantilePaths = listOf(listOf(BigDecimal("1.00")), listOf(BigDecimal("1.00"))),
                horizonSteps = 1,
                stepMs = 60_000,
            )
        }
    }
}
