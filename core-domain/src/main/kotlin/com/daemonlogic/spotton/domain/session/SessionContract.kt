package com.daemonlogic.spotton.domain.session

enum class SessionValidationFailure {
    BLANK_CREDENTIALS,
    NETWORK,
    CLOCK_SYNC,
    INVALID_KEY,
    PERMISSION,
    UNEXPECTED,
}

/**
 * Result of validating a Binance API Key and Secret for a live session.
 * Credentials are passed as CharArray and must not be turned into String by callers that log or store them.
 */
data class SessionValidationResult(
    val ok: Boolean,
    val clockOffsetMs: Long = 0L,
    val recvWindowMs: Long = SessionValidator.DEFAULT_RECV_WINDOW_MS,
    val canTrade: Boolean = false,
    val spotPermission: Boolean = false,
    val failure: SessionValidationFailure? = null,
)

/**
 * Validates credentials against Binance before the session is unlocked:
 * clock sync via GET /api/v3/time and a signed GET /api/v3/account for Spot trade permission.
 */
fun interface SessionValidator {
    suspend fun validate(apiKey: CharArray, apiSecret: CharArray): SessionValidationResult

    companion object {
        const val DEFAULT_RECV_WINDOW_MS: Long = 5_000L
        const val MIN_RECV_WINDOW_MS: Long = 1_000L
        const val MAX_RECV_WINDOW_MS: Long = 60_000L
    }
}
