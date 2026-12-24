package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.domain.session.SessionValidationFailure
import com.daemonlogic.spotton.domain.session.SessionValidationResult
import com.daemonlogic.spotton.domain.session.SessionValidator
import kotlin.math.abs

/**
 * Validates Binance Spot credentials without storing them:
 * 1. GET /api/v3/time for clock drift. The offset sizes recvWindow.
 * 2. Signed GET /api/v3/account with header X-MBX-APIKEY to check Spot trade permission.
 *
 * Credentials are only passed to Binance in the request header and signature. Nothing is logged.
 */
class BinanceSessionValidator(
    private val transport: HttpTransport,
    private val baseUrl: String = BASE_URL,
    private val weightTracker: WeightTracker? = null,
    private val localClockMs: () -> Long = System::currentTimeMillis,
) : SessionValidator {
    // Transport errors are reported as a NETWORK failure; the exception type is not exposed to callers.
    @Suppress("SwallowedException")
    override suspend fun validate(apiKey: CharArray, apiSecret: CharArray): SessionValidationResult {
        if (apiKey.isEmpty() || apiSecret.isEmpty()) {
            return SessionValidationResult(ok = false, failure = SessionValidationFailure.BLANK_CREDENTIALS)
        }

        val timeResult: HttpResult = try {
            transport.get("$baseUrl/api/v3/time", emptyMap())
        } catch (e: Exception) {
            return SessionValidationResult(ok = false, failure = SessionValidationFailure.NETWORK)
        }
        weightTracker?.record(timeResult)
        if (timeResult.code != HTTP_OK) {
            return SessionValidationResult(ok = false, failure = SessionValidationFailure.NETWORK)
        }
        val serverTime = SERVER_TIME
            .find(timeResult.body)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?: return SessionValidationResult(ok = false, failure = SessionValidationFailure.CLOCK_SYNC)

        val clockOffsetMs = serverTime - localClockMs()
        val recvWindowMs = recvWindowFor(clockOffsetMs)
        val timestamp = localClockMs() + clockOffsetMs

        val query = "recvWindow=$recvWindowMs&timestamp=$timestamp"
        val signature = BinanceSignature.signHex(apiSecret, query)
        val accountUrl = "$baseUrl/api/v3/account?$query&signature=$signature"
        val accountResult: HttpResult = try {
            transport.get(accountUrl, mapOf(API_KEY_HEADER to apiKey.concatToString()))
        } catch (e: Exception) {
            return failed(clockOffsetMs, recvWindowMs, SessionValidationFailure.NETWORK)
        }
        weightTracker?.record(accountResult)

        return when {
            accountResult.code == HTTP_UNAUTHORIZED || accountResult.code == HTTP_FORBIDDEN ->
                failed(clockOffsetMs, recvWindowMs, SessionValidationFailure.INVALID_KEY)
            accountResult.code != HTTP_OK ->
                failed(clockOffsetMs, recvWindowMs, SessionValidationFailure.NETWORK)
            !CAN_TRADE.containsMatchIn(accountResult.body) || !hasSpotPermission(accountResult.body) ->
                failed(clockOffsetMs, recvWindowMs, SessionValidationFailure.PERMISSION)
            else -> SessionValidationResult(
                ok = true,
                clockOffsetMs = clockOffsetMs,
                recvWindowMs = recvWindowMs,
                canTrade = true,
                spotPermission = true,
            )
        }
    }

    private fun failed(offsetMs: Long, recvWindowMs: Long, failure: SessionValidationFailure): SessionValidationResult =
        SessionValidationResult(
            ok = false,
            clockOffsetMs = offsetMs,
            recvWindowMs = recvWindowMs,
            failure = failure,
        )

    private fun hasSpotPermission(body: String): Boolean {
        val permissions = PERMISSIONS.find(body)?.groupValues?.get(1) ?: return false
        return permissions.contains("\"SPOT\"")
    }

    companion object {
        const val BASE_URL: String = "https://api.binance.com"
        const val API_KEY_HEADER: String = "X-MBX-APIKEY"
        private const val HTTP_OK = 200
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403

        private val SERVER_TIME = Regex("\"serverTime\"\\s*:\\s*(\\d+)")
        private val CAN_TRADE = Regex("\"canTrade\"\\s*:\\s*true")
        private val PERMISSIONS = Regex("\"permissions\"\\s*:\\s*\\[([^\\]]*)\\]")

        /**
         * recvWindow is sized from the measured clock offset so a slow device clock does not
         * produce timestamp errors. Clamped between 1 s and 60 s (Binance maximum).
         */
        fun recvWindowFor(clockOffsetMs: Long): Long {
            val sized = SessionValidator.DEFAULT_RECV_WINDOW_MS + abs(clockOffsetMs)
            return sized.coerceIn(SessionValidator.MIN_RECV_WINDOW_MS, SessionValidator.MAX_RECV_WINDOW_MS)
        }
    }
}
