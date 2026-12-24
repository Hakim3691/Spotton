package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.domain.universe.RawSymbol
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class BinanceUniverseClientTest {
    private val sampleExchangeInfo =
        """
        {
          "timezone": "UTC",
          "serverTime": 123,
          "symbols": [
            {
              "symbol": "BTCUSDT",
              "status": "TRADING",
              "baseAsset": "BTC",
              "quoteAsset": "USDT",
              "filters": [
                {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                {"filterType": "LOT_SIZE", "stepSize": "0.001", "minQty": "0.001"},
                {"filterType": "NOTIONAL", "minNotional": "5.00"}
              ]
            },
            {
              "symbol": "ETHBTC",
              "status": "TRADING",
              "baseAsset": "ETH",
              "quoteAsset": "BTC",
              "filters": [
                {"filterType": "PRICE_FILTER", "tickSize": "0.0001"},
                {"filterType": "LOT_SIZE", "stepSize": "0.001", "minQty": "0.001"},
                {"filterType": "MIN_NOTIONAL", "minNotional": "0.001"}
              ]
            }
          ]
        }
        """.trimIndent()

    @Test
    fun `parseExchangeInfo parses symbols and filters`() {
        val parsed = BinanceUniverseClient.parseExchangeInfo(sampleExchangeInfo)
        assertEquals(2, parsed.size)
        val btc = parsed.first { it.symbol == "BTCUSDT" }
        assertEquals("BTC", btc.baseAsset)
        assertEquals("USDT", btc.quoteAsset)
        assertEquals("TRADING", btc.status)
        assertEquals(BigDecimal("0.01"), btc.tickSize)
        assertEquals(BigDecimal("0.001"), btc.stepSize)
        assertEquals(BigDecimal("0.001"), btc.minQty)
        assertEquals(BigDecimal("5.00"), btc.minNotional)
        val eth = parsed.first { it.symbol == "ETHBTC" }
        assertEquals(BigDecimal("0.001"), eth.minNotional)
    }

    @Test
    fun `parseExchangeInfo returns empty on malformed body`() {
        assertEquals(emptyList<RawSymbol>(), BinanceUniverseClient.parseExchangeInfo("not json"))
        assertEquals(emptyList<RawSymbol>(), BinanceUniverseClient.parseExchangeInfo("{}"))
    }

    @Test
    fun `parseKlineCloses parses close prices`() {
        val body = """[[1690000000000,"1.0","2.0","0.5","1.5","100"],[1690086400000,"1.5","2.5","1.0","2.0","200"]]"""
        val closes = BinanceUniverseClient.parseKlineCloses(body)
        assertEquals(2, closes.size)
        assertEquals(BigDecimal("1.5"), closes[0])
        assertEquals(BigDecimal("2.0"), closes[1])
    }

    @Test
    fun `parseKlineCloses skips malformed rows`() {
        val body = """[[1,2,3],[1690000000000,"1.0","2.0","0.5","1.5","100"]]"""
        val closes = BinanceUniverseClient.parseKlineCloses(body)
        assertEquals(1, closes.size)
        assertEquals(BigDecimal("1.5"), closes[0])
    }

    @Test
    fun `fetchExchangeInfo returns parsed symbols and records weight`() {
        val transport = FakeTransport { url ->
            if (url.contains("exchangeInfo")) {
                HttpResult(200, sampleExchangeInfo, mapOf("X-MBX-USED-WEIGHT-1M" to "42"))
            } else {
                HttpResult(404, "")
            }
        }
        val tracker = WeightTracker()
        val client = BinanceUniverseClient(transport, tracker, "https://example")
        val result = client.fetchExchangeInfo()
        assertEquals(2, result?.size)
        assertEquals(42, tracker.usedWeight())
    }

    @Test
    fun `fetchExchangeInfo returns null on http failure`() {
        val transport = FakeTransport { HttpResult(500, "") }
        val client = BinanceUniverseClient(transport, null, "https://example")
        assertNull(client.fetchExchangeInfo())
    }

    @Test
    fun `fetchExchangeInfo returns null on transport exception`() {
        val transport = FakeTransport { throw IllegalStateException("offline") }
        val client = BinanceUniverseClient(transport, null, "https://example")
        assertNull(client.fetchExchangeInfo())
    }

    @Test
    fun `fetchDailyCloses returns closes or null`() {
        val transport = FakeTransport { url ->
            if (url.contains("klines")) {
                HttpResult(200, """[[1,2,3,4,"9.9","5"]]""")
            } else {
                HttpResult(404, "")
            }
        }
        val client = BinanceUniverseClient(transport, null, "https://example")
        val closes = client.fetchDailyCloses("BTCUSDT", 5)
        assertEquals(1, closes?.size)
        assertEquals(BigDecimal("9.9"), closes?.first())

        val failing = BinanceUniverseClient(FakeTransport { HttpResult(404, "") }, null, "https://example")
        assertNull(failing.fetchDailyCloses("BTCUSDT"))
    }

    private class FakeTransport(
        val responder: (String) -> HttpResult,
    ) : HttpTransport {
        override fun get(url: String, headers: Map<String, String>): HttpResult = responder(url)
    }
}
