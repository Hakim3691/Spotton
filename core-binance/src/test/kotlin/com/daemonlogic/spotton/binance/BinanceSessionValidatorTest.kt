package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.domain.session.SessionValidationFailure
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BinanceSessionValidatorTest {
    private val key = "test-api-key".toCharArray()
    private val secret = "test-api-secret".toCharArray()

    private class FakeTransport(
        private val timeResponse: () -> HttpResult,
        private val accountResponse: () -> HttpResult,
    ) : HttpTransport {
        val calls = mutableListOf<Pair<String, Map<String, String>>>()

        override fun get(url: String, headers: Map<String, String>): HttpResult {
            calls += url to headers
            return if (url.contains("/api/v3/time")) timeResponse() else accountResponse()
        }
    }

    private val accountOk =
        """{"makerCommission":10,"takerCommission":10,"canTrade":true,"canWithdraw":false,"canDeposit":false,""" +
            """"accountType":"SPOT","permissions":["SPOT"],"balances":[]}"""

    private val timeOk = """{"serverTime":1700000002000}"""

    private fun validator(
        time: () -> HttpResult = { HttpResult(200, timeOk) },
        account: () -> HttpResult = { HttpResult(200, accountOk) },
        localNow: Long = 1_700_000_000_000L,
    ): Pair<BinanceSessionValidator, FakeTransport> {
        val transport = FakeTransport(time, account)
        return BinanceSessionValidator(transport, localClockMs = { localNow }) to transport
    }

    @Test
    fun `happy path syncs clock, sizes recvWindow and accepts Spot permission`() = runBlocking {
        val (validator, transport) = validator()

        val result = validator.validate(key, secret)

        assertTrue(result.ok)
        assertEquals(2_000L, result.clockOffsetMs)
        assertEquals(7_000L, result.recvWindowMs)
        assertTrue(result.canTrade)
        assertTrue(result.spotPermission)
        assertEquals(2, transport.calls.size)
        assertEquals("https://api.binance.com/api/v3/time", transport.calls[0].first)

        val accountCall = transport.calls[1]
        val query = "recvWindow=7000&timestamp=1700000002000"
        val signature = BinanceSignature.signHex(secret, query)
        assertEquals(
            "https://api.binance.com/api/v3/account?$query&signature=$signature",
            accountCall.first,
        )
        assertEquals(mapOf("X-MBX-APIKEY" to "test-api-key"), accountCall.second)
    }

    @Test
    fun `recvWindow stays at default when clock matches`() = runBlocking {
        val (validator, _) = validator(time = { HttpResult(200, """{"serverTime":1700000000000}""") })
        val result = validator.validate(key, secret)
        assertTrue(result.ok)
        assertEquals(0L, result.clockOffsetMs)
        assertEquals(5_000L, result.recvWindowMs)
    }

    @Test
    fun `recvWindow is based on drift and clamped to 60 seconds`() {
        assertEquals(5_000L, BinanceSessionValidator.recvWindowFor(0L))
        assertEquals(7_000L, BinanceSessionValidator.recvWindowFor(2_000L))
        assertEquals(8_000L, BinanceSessionValidator.recvWindowFor(-3_000L))
        assertEquals(60_000L, BinanceSessionValidator.recvWindowFor(120_000L))
    }

    @Test
    fun `blank credentials never touch the network`() = runBlocking {
        val (validator, transport) = validator()
        val result = validator.validate(CharArray(0), secret)
        assertEquals(SessionValidationFailure.BLANK_CREDENTIALS, result.failure)
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun `time endpoint failure is a network failure`() = runBlocking {
        val (validator, transport) = validator(time = { throw IllegalStateException("offline") })
        val result = validator.validate(key, secret)
        assertFalse(result.ok)
        assertEquals(SessionValidationFailure.NETWORK, result.failure)
        assertEquals(1, transport.calls.size)
    }

    @Test
    fun `unreadable server time is a clock sync failure`() = runBlocking {
        val (validator, _) = validator(time = { HttpResult(200, "{}") })
        assertEquals(SessionValidationFailure.CLOCK_SYNC, validator.validate(key, secret).failure)
    }

    @Test
    fun `time endpoint rate limit is a network failure`() = runBlocking {
        val (validator, _) = validator(time = { HttpResult(429, "{}") })
        assertEquals(SessionValidationFailure.NETWORK, validator.validate(key, secret).failure)
    }

    @Test
    fun `rejected key is reported as invalid key`() = runBlocking {
        val (validator, _) = validator(account = { HttpResult(401, """{"code":-2015,"msg":"Invalid API-key"}""") })
        val result = validator.validate(key, secret)
        assertFalse(result.ok)
        assertEquals(SessionValidationFailure.INVALID_KEY, result.failure)
        assertEquals(7_000L, result.recvWindowMs)
    }

    @Test
    fun `account endpoint failure is a network failure`() = runBlocking {
        val (validator, _) = validator(account = { throw IllegalStateException("offline") })
        val result = validator.validate(key, secret)
        assertEquals(SessionValidationFailure.NETWORK, result.failure)
        assertEquals(2_000L, result.clockOffsetMs)
    }

    @Test
    fun `missing Spot permission is a permission failure`() = runBlocking {
        val noSpot = """{"canTrade":true,"permissions":["MARGIN"]}"""
        val (validator, _) = validator(account = { HttpResult(200, noSpot) })
        assertEquals(SessionValidationFailure.PERMISSION, validator.validate(key, secret).failure)
    }

    @Test
    fun `trading disabled is a permission failure`() = runBlocking {
        val cannotTrade = """{"canTrade":false,"permissions":["SPOT"]}"""
        val (validator, _) = validator(account = { HttpResult(200, cannotTrade) })
        assertEquals(SessionValidationFailure.PERMISSION, validator.validate(key, secret).failure)
    }

    @Test
    fun `missing permissions field is a permission failure`() = runBlocking {
        val (validator, _) = validator(account = { HttpResult(200, """{"canTrade":true}""") })
        assertEquals(SessionValidationFailure.PERMISSION, validator.validate(key, secret).failure)
    }
}
