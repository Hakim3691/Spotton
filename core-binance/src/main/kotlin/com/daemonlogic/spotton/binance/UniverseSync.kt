@file:Suppress("CyclomaticComplexMethod", "LoopWithTooManyJumpStatements")

package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.binance.BinanceUniverseClient
import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.universe.SymbolHistory
import com.daemonlogic.spotton.domain.universe.UniverseFilter
import com.daemonlogic.spotton.domain.universe.UniverseRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal

data class UniverseSyncResult(
    val fetchedSymbols: Int,
    val retainedSymbols: Int,
    val removedSymbols: List<String>,
    val computedReturns: Map<String, List<BigDecimal?>> = emptyMap(),
)

class UniverseSync(
    private val client: BinanceUniverseClient,
    private val repository: UniverseRepository,
    private val settings: SpottonSettings,
) {
    suspend fun syncDaily(): UniverseSyncResult = withContext(Dispatchers.IO) {
        val rawSymbols = client.fetchExchangeInfo() ?: return@withContext UniverseSyncResult(0, repository.allRules().size, emptyList())
        val quoteAsset = settings.quoteAsset

        // Filter exchange info.
        val filtered = UniverseFilter.filterExchangeInfo(rawSymbols, quoteAsset)

        // Track which symbols we keep.
        val retained = mutableListOf<com.daemonlogic.spotton.domain.model.SymbolRules>()
        val newSymbolSet = filtered.map { it.symbol }.toSet()
        val computedReturns = linkedMapOf<String, List<BigDecimal?>>()

        for (raw in filtered) {
            val existing = repository.history(raw.symbol)
            val seed = existing == null || existing.dailyCloses.size < settings.minHistoryDays
            val limit = if (seed) 1000 else 2
            val closes = client.fetchDailyCloses(raw.symbol, limit) ?: continue

            val merged = if (existing == null || seed) {
                closes
            } else {
                // Append only new delta candles, avoiding duplicates.
                val existingList = existing.dailyCloses
                val lastExisting = existingList.lastOrNull()
                // If the fetch returned the last existing plus deltas, drop the duplicate head.
                val delta = if (closes.size > 1 && closes.first() == lastExisting) closes.drop(1) else closes
                existingList + delta
            }

            val history = SymbolHistory(symbol = raw.symbol, dailyCloses = merged)
            repository.saveHistory(history)

            val return1Y = UniverseFilter.rollingReturnPercent(merged, 365)
            val return180D = UniverseFilter.rollingReturnPercent(merged, 180)
            val return90D = UniverseFilter.rollingReturnPercent(merged, 90)
            val return30D = UniverseFilter.rollingReturnPercent(merged, 30)
            computedReturns[raw.symbol] = listOf(return1Y, return180D, return90D, return30D)
            if (return1Y == null || return90D == null) continue
            if (!UniverseFilter.hasEnoughHistory(history, settings.minHistoryDays)) continue
            if (!UniverseFilter.passesProfitability(return1Y, return90D, settings)) continue

            retained += raw.toRules(isMature24m = true)
        }

        // Remove delisted/halted symbols.
        val removed = repository.allRules().map { it.symbol }.filter { it !in newSymbolSet }
        removed.forEach { repository.remove(it) }

        repository.saveRules(retained)
        UniverseSyncResult(
            fetchedSymbols = rawSymbols.size,
            retainedSymbols = retained.size,
            removedSymbols = removed,
            computedReturns = computedReturns,
        )
    }
}
