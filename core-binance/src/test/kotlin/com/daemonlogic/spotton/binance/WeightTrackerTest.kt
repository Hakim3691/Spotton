package com.daemonlogic.spotton.binance

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeightTrackerTest {
    @Test
    fun `records used weight from header`() {
        val tracker = WeightTracker()
        tracker.record(HttpResult(200, "", mapOf("X-MBX-USED-WEIGHT-1M" to "42")))
        assertEquals(42, tracker.usedWeight())
    }

    @Test
    fun `header lookup is case insensitive`() {
        val tracker = WeightTracker()
        tracker.record(HttpResult(200, "", mapOf("x-mbx-used-weight-1m" to "7")))
        assertEquals(7, tracker.usedWeight())
    }

    @Test
    fun `ignores missing or invalid header`() {
        val tracker = WeightTracker()
        tracker.record(HttpResult(200, "", emptyMap()))
        assertEquals(0, tracker.usedWeight())
        tracker.record(HttpResult(200, "", mapOf("X-MBX-USED-WEIGHT-1M" to "abc")))
        assertEquals(0, tracker.usedWeight())
    }

    @Test
    fun `below threshold at 60 percent`() {
        val tracker = WeightTracker(limit = 1000, thresholdPercent = 60)
        tracker.record(HttpResult(200, "", mapOf("X-MBX-USED-WEIGHT-1M" to "599")))
        assertTrue(tracker.isBelowThreshold())
        tracker.record(HttpResult(200, "", mapOf("X-MBX-USED-WEIGHT-1M" to "600")))
        assertFalse(tracker.isBelowThreshold())
    }

    @Test
    fun `backoff null for non rate limit`() {
        val tracker = WeightTracker()
        assertNull(tracker.backoffMs(HttpResult(200, "")))
    }

    @Test
    fun `backoff uses retry after header`() {
        val tracker = WeightTracker()
        val result = HttpResult(429, "", mapOf("Retry-After" to "3"))
        assertEquals(3000L, tracker.backoffMs(result))
    }

    @Test
    fun `backoff exponential and capped`() {
        val tracker = WeightTracker()
        assertEquals(1000L, tracker.backoffMs(HttpResult(429, ""), 0))
        assertEquals(2000L, tracker.backoffMs(HttpResult(429, ""), 1))
        assertEquals(60000L, tracker.backoffMs(HttpResult(418, ""), 10))
    }
}
