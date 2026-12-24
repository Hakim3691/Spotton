package com.daemonlogic.spotton.data.repository

import com.daemonlogic.spotton.data.db.UniverseDao
import com.daemonlogic.spotton.data.db.entities.SymbolHistoryEntity
import com.daemonlogic.spotton.data.db.entities.SymbolRulesEntity
import com.daemonlogic.spotton.domain.model.SymbolRules
import com.daemonlogic.spotton.domain.universe.SymbolHistory
import com.daemonlogic.spotton.domain.universe.UniverseRepository

class RoomUniverseRepository(
    private val dao: UniverseDao,
) : UniverseRepository {
    override fun allRules(): List<SymbolRules> =
        dao.allRules().map { it.toDomain() }

    override fun saveRules(rules: List<SymbolRules>) {
        rules.forEach { dao.upsertRule(it.toEntity()) }
    }

    override fun history(symbol: String): SymbolHistory? =
        dao.history(symbol)?.toDomain()

    override fun saveHistory(history: SymbolHistory) {
        dao.upsertHistory(history.toEntity())
    }

    override fun remove(symbol: String) {
        dao.deleteRule(symbol)
        dao.deleteHistory(symbol)
    }

    private fun SymbolRulesEntity.toDomain(): SymbolRules = SymbolRules(
        symbol = symbol,
        quoteAsset = quoteAsset,
        tickSize = tickSize.toBigDecimal(),
        stepSize = stepSize.toBigDecimal(),
        minQty = minQty.toBigDecimal(),
        minNotional = minNotional.toBigDecimal(),
        isMature24m = isMature24m,
    )

    private fun SymbolRules.toEntity(): SymbolRulesEntity = SymbolRulesEntity(
        symbol = symbol,
        quoteAsset = quoteAsset,
        tickSize = tickSize.toPlainString(),
        stepSize = stepSize.toPlainString(),
        minQty = minQty.toPlainString(),
        minNotional = minNotional.toPlainString(),
        isMature24m = isMature24m,
    )

    private fun SymbolHistoryEntity.toDomain(): SymbolHistory = SymbolHistory(
        symbol = symbol,
        dailyCloses = if (closes.isBlank()) emptyList() else closes.split(",").map { it.toBigDecimal() },
    )

    private fun SymbolHistory.toEntity(): SymbolHistoryEntity = SymbolHistoryEntity(
        symbol = symbol,
        closes = dailyCloses.joinToString(",") { it.toPlainString() },
    )
}
