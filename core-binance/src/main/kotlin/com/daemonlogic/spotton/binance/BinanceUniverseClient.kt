@file:Suppress("SwallowedException", "NestedBlockDepth", "LoopWithTooManyJumpStatements", "ComplexMethod", "CyclomaticComplexMethod")

package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.domain.universe.RawSymbol
import java.math.BigDecimal

/**
 * Reads the Binance Spot universe and daily klines through an [HttpTransport], so all calls are
 * testable with recorded responses.
 */
class BinanceUniverseClient(
    private val transport: HttpTransport,
    private val baseUrl: String = BASE_URL,
    private val weightTracker: WeightTracker? = null,
) {
    constructor(
        transport: HttpTransport,
        weightTracker: WeightTracker?,
        baseUrl: String = BASE_URL,
    ) : this(transport, baseUrl, weightTracker)

    /**
     * Fetches GET /api/v3/exchangeInfo and returns the parsed symbol list (unfiltered).
     * Returns null on transport/HTTP failure.
     */
    @Suppress("SwallowedException")
    fun fetchExchangeInfo(): List<RawSymbol>? {
        val result = try {
            transport.get("$baseUrl/api/v3/exchangeInfo", emptyMap())
        } catch (e: Exception) {
            return null
        }
        weightTracker?.record(result)
        if (result.code != HTTP_OK) return null
        return parseExchangeInfo(result.body)
    }

    /** Fetches daily klines for [symbol], returning close prices ascending (oldest first). */
    @Suppress("SwallowedException")
    fun fetchDailyCloses(symbol: String, limit: Int = 1000): List<BigDecimal>? {
        val url = "$baseUrl/api/v3/klines?symbol=$symbol&interval=1d&limit=$limit"
        val result = try {
            transport.get(url, emptyMap())
        } catch (e: Exception) {
            return null
        }
        weightTracker?.record(result)
        if (result.code != HTTP_OK) return null
        return parseKlineCloses(result.body)
    }

    companion object {
        const val BASE_URL: String = "https://api.binance.com"
        private const val HTTP_OK = 200

        /** Parses the "symbols" array of an exchangeInfo response into RawSymbol entries. */
        fun parseExchangeInfo(body: String): List<RawSymbol> {
            val out = mutableListOf<RawSymbol>()
            val arrayContent = extractSymbolsArray(body) ?: return out
            for (block in topLevelObjects(arrayContent)) {
                val symbol = field(block, "symbol") ?: continue
                val status = field(block, "status") ?: continue
                val baseAsset = field(block, "baseAsset") ?: continue
                val quoteAsset = field(block, "quoteAsset") ?: continue
                val tickSize = filterValue(block, "PRICE_FILTER", "tickSize") ?: continue
                val stepSize = filterValue(block, "LOT_SIZE", "stepSize") ?: continue
                val minQty = filterValue(block, "LOT_SIZE", "minQty") ?: continue
                val minNotional = filterValue(block, "NOTIONAL", "minNotional")
                    ?: filterValue(block, "MIN_NOTIONAL", "minNotional")
                    ?: continue
                out += RawSymbol(
                    symbol = symbol,
                    baseAsset = baseAsset,
                    quoteAsset = quoteAsset,
                    status = status,
                    tickSize = tickSize,
                    stepSize = stepSize,
                    minQty = minQty,
                    minNotional = minNotional,
                )
            }
            return out
        }

        private fun extractSymbolsArray(body: String): String? {
            val idx = body.indexOf("\"symbols\"")
            if (idx < 0) return null
            val open = body.indexOf('[', idx)
            if (open < 0) return null
            // find matching close bracket
            @Suppress("LoopWithTooManyJumpStatements")
            var depth = 0
            for (i in open until body.length) {
                when (body[i]) {
                    '[' -> depth++
                    ']' -> {
                        depth--
                        if (depth == 0) return body.substring(open + 1, i)
                    }
                }
            }
            return null
        }

        @Suppress("NestedBlockDepth", "LoopWithTooManyJumpStatements", "ComplexMethod")
        private fun topLevelObjects(content: String): List<String> {
            val out = mutableListOf<String>()
            var i = 0
            // skip to first object
            while (i < content.length) {
                if (content[i] == '{') {
                    var depth = 0
                    val start = i
                    var inString = false
                    var escape = false
                    while (i < content.length) {
                        val c = content[i]
                        if (inString) {
                            if (escape) {
                                escape = false
                            } else if (c == '\\') {
                                escape = true
                            } else if (c == '"') {
                                inString = false
                            }
                        } else {
                            when (c) {
                                '"' -> inString = true
                                '{' -> depth++
                                '}' -> {
                                    depth--
                                    if (depth == 0) {
                                        out += content.substring(start, i + 1)
                                        i++
                                        break
                                    }
                                }
                            }
                        }
                        i++
                    }
                }
                i++
            }
            return out
        }

        /** Parses a klines response array into the list of close prices (index 4 of each row). */
        fun parseKlineCloses(body: String): List<BigDecimal> {
            val out = mutableListOf<BigDecimal>()
            // Each kline is a JSON array; the close price is the 5th element (index 4).
            val rowRegex = Regex("\\[([^\\]]*)\\]")
            for (row in rowRegex.findAll(body)) {
                val cells = row.groupValues[1].split(",")
                if (cells.size < 5) continue
                val close = cells[4].trim().trim('"')
                val value = close.toBigDecimalOrNull() ?: continue
                out += value
            }
            return out
        }

        private fun field(block: String, name: String): String? {
            val regex = Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"")
            return regex.find(block)?.groupValues?.get(1)
        }

        private fun filterValue(block: String, filterType: String, key: String): BigDecimal? {
            // Find a filter object of the given type, then read key from it.
            val filterRegex = Regex("\\{[^{}]*\"filterType\"\\s*:\\s*\"$filterType\"[^{}]*\\}")
            val filterBlock = filterRegex.find(block)?.value ?: return null
            val value = Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(filterBlock)?.groupValues?.get(1)
                ?: Regex("\"$key\"\\s*:\\s*([0-9.eE+-]+)").find(filterBlock)?.groupValues?.get(1)
            return value?.toBigDecimalOrNull()
        }
    }
}
