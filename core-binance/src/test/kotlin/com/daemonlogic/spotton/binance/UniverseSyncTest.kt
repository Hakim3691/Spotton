package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.model.SymbolRules
import com.daemonlogic.spotton.domain.universe.InMemoryUniverseRepository
import com.daemonlogic.spotton.domain.universe.SymbolHistory
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class UniverseSyncTest {
    private val settings = SpottonSettings()

    private fun exchangeInfoBody(symbol: String = "BTCUSDT"): String =
        """
        {
          "symbols": [
            {
              "symbol": "$symbol",
              "status": "TRADING",
              "baseAsset": "BTC",
              "quoteAsset": "USDT",
              "filters": [
                {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                {"filterType": "LOT_SIZE", "stepSize": "0.001", "minQty": "0.001"},
                {"filterType": "NOTIONAL", "minNotional": "5.00"}
              ]
            }
          ]
        }
        """.trimIndent()

    private fun klineBody(closes: List<BigDecimal>): String =
        closes.joinToString(",", "[", "]") { c -> """[0,"1","1","1","$c","1"]""" }

    private fun transport(
        closes: List<BigDecimal>,
        exchangeInfo: String = exchangeInfoBody(),
    ): FakeTransport = FakeTransport { url ->
        when {
            url.contains("exchangeInfo") -> HttpResult(200, exchangeInfo)
            url.contains("klines") -> HttpResult(200, klineBody(closes))
            else -> HttpResult(404, "")
        }
    }

    @Test
    fun `seed ingest stores history and retains profitable symbol`() = runBlocking {
        val repo = InMemoryUniverseRepository()
        val closes = (1..800).map { BigDecimal(it.toString()) }
        val client = BinanceUniverseClient(transport(closes), null, "https://example")
        val sync = UniverseSync(client, repo, settings)

        val result = sync.syncDaily()

        assertEquals(1, result.fetchedSymbols)
        assertEquals(1, result.retainedSymbols)
        assertTrue(result.removedSymbols.isEmpty())
        assertTrue(repo.history("BTCUSDT") != null)
        assertEquals(800, repo.history("BTCUSDT")!!.dailyCloses.size)
        assertTrue(repo.allRules().any { it.symbol == "BTCUSDT" })
        assertTrue(result.computedReturns.containsKey("BTCUSDT"))
    }

    @Test
    fun `delta append avoids duplicate head`() = runBlocking {
        val repo = InMemoryUniverseRepository()
        // Pre-seed 730 closes.
        repo.saveHistory(SymbolHistory("BTCUSDT", (1..730).map { BigDecimal(it.toString()) }))
        val closes = listOf(BigDecimal("730"), BigDecimal("731"))
        val client = BinanceUniverseClient(transport(closes), null, "https://example")
        val sync = UniverseSync(client, repo, settings)

        val result = sync.syncDaily()

        assertEquals(1, result.retainedSymbols)
        assertEquals(731, repo.history("BTCUSDT")!!.dailyCloses.size)
        assertEquals(BigDecimal("731"), repo.history("BTCUSDT")!!.dailyCloses.last())
    }

    @Test
    fun `removes delisted symbols`() = runBlocking {
        val repo = InMemoryUniverseRepository()
        repo.saveRules(
            listOf(SymbolRules("OLDUSDT", "USDT", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))),
        )
        repo.saveHistory(SymbolHistory("OLDUSDT", (1..800).map { BigDecimal(it.toString()) }))

        val closes = (1..800).map { BigDecimal(it.toString()) }
        val client = BinanceUniverseClient(transport(closes), null, "https://example")
        val sync = UniverseSync(client, repo, settings)

        val result = sync.syncDaily()

        assertEquals(listOf("OLDUSDT"), result.removedSymbols)
        assertFalse(repo.allRules().any { it.symbol == "OLDUSDT" })
        assertFalse(repo.history("OLDUSDT") != null)
    }

    @Test
    fun `excludes symbols failing profitability gate`() = runBlocking {
        val repo = InMemoryUniverseRepository()
        val closes = (800 downTo 1).map { BigDecimal(it.toString()) } // decreasing
        val client = BinanceUniverseClient(transport(closes), null, "https://example")
        val sync = UniverseSync(client, repo, settings)

        val result = sync.syncDaily()

        assertEquals(0, result.retainedSymbols)
        assertFalse(repo.allRules().any { it.symbol == "BTCUSDT" })
        assertTrue(result.computedReturns.containsKey("BTCUSDT"))
    }

    @Test
    fun `fetch failure returns early without changes`() = runBlocking {
        val repo = InMemoryUniverseRepository()
        repo.saveRules(
            listOf(SymbolRules("OLDUSDT", "USDT", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))),
        )
        val client = BinanceUniverseClient(FakeTransport { HttpResult(500, "") }, null, "https://example")
        val sync = UniverseSync(client, repo, settings)

        val result = sync.syncDaily()

        assertEquals(0, result.fetchedSymbols)
        assertEquals(1, result.retainedSymbols)
        assertTrue(result.removedSymbols.isEmpty())
    }

    private class FakeTransport(
        val responder: (String) -> HttpResult,
    ) : HttpTransport {
        override fun get(url: String, headers: Map<String, String>): HttpResult = responder(url)
    }
}
