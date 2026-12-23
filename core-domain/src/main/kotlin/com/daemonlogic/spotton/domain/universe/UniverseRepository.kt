package com.daemonlogic.spotton.domain.universe

import com.daemonlogic.spotton.domain.model.SymbolRules

/**
 * Persistence contract for the universe cache. Room implements this in :core-data;
 * tests use an in-memory implementation.
 */
interface UniverseRepository {
    /** All cached symbol rules. */
    fun allRules(): List<SymbolRules>

    /** Replace the cached rule set for [quoteAsset]. */
    fun saveRules(rules: List<SymbolRules>)

    /** Cached daily closes for a symbol, or empty if none. */
    fun history(symbol: String): SymbolHistory?

    /** Append/replace recorded daily closes for [symbol]. */
    fun saveHistory(history: SymbolHistory)

    /** Remove a symbol from the cache (delisted/halted). */
    fun remove(symbol: String)
}
