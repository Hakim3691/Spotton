package com.daemonlogic.spotton.domain.universe

import com.daemonlogic.spotton.domain.model.SymbolRules

class InMemoryUniverseRepository : UniverseRepository {
    private val rules = linkedMapOf<String, SymbolRules>()
    private val histories = linkedMapOf<String, SymbolHistory>()

    override fun allRules(): List<SymbolRules> = rules.values.toList()

    override fun saveRules(rules: List<SymbolRules>) {
        rules.forEach { this.rules[it.symbol] = it }
    }

    override fun history(symbol: String): SymbolHistory? = histories[symbol]

    override fun saveHistory(history: SymbolHistory) {
        histories[history.symbol] = history
    }

    override fun remove(symbol: String) {
        rules.remove(symbol)
        histories.remove(symbol)
    }
}
