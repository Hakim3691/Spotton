package com.daemonlogic.spotton.binance

/**
 * Tracks X-MBX-USED-WEIGHT-1M usage and decides backoff on 429/418.
 * Pure state holder; callers feed measured weights from response headers.
 */
class WeightTracker(
    private val limit: Int = DEFAULT_LIMIT,
    private val thresholdPercent: Int = 60,
) {
    @Volatile
    private var usedWeight: Int = 0

    fun record(result: HttpResult) {
        val header = result.headers.entries
            .firstOrNull { it.key.equals(USED_WEIGHT_HEADER, ignoreCase = true) }
            ?.value
        val parsed = header?.trim()?.toIntOrNull()
        if (parsed != null) usedWeight = parsed
    }

    fun usedWeight(): Int = usedWeight

    /** True when usage stays below the configured percentage of the limit. */
    fun isBelowThreshold(): Boolean =
        usedWeight < (limit * thresholdPercent / 100)

    /**
     * Returns a suggested backoff delay in ms for rate-limited responses, or null when the
     * response is not a rate limit. Uses Retry-After when present, otherwise exponential.
     */
    fun backoffMs(result: HttpResult, attempt: Int = 0): Long? {
        if (result.code != 429 && result.code != 418) return null
        val retryAfter = result.headers.entries
            .firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }
            ?.value
            ?.trim()
            ?.toLongOrNull()
        if (retryAfter != null) return retryAfter * 1000L
        val base = 1000L * (1L shl attempt.coerceIn(0, 6))
        return base.coerceAtMost(60_000L)
    }

    companion object {
        const val DEFAULT_LIMIT: Int = 1200
        const val USED_WEIGHT_HEADER: String = "X-MBX-USED-WEIGHT-1M"
    }
}
