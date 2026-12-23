package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.domain.engine.SlotSizing
import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.model.SymbolRules
import com.daemonlogic.spotton.domain.universe.BtcRegimeGate
import com.daemonlogic.spotton.domain.universe.CpuGuard
import com.daemonlogic.spotton.domain.universe.ThermalStatus
import com.daemonlogic.spotton.domain.universe.UniverseRepository
import java.math.BigDecimal

data class ScanOutcome(
    val shortlist: List<SymbolRules>,
    val nextScanAtMs: Long,
    val skippedReason: String? = null,
)

class UniverseScanner(
    private val repository: UniverseRepository,
    private val settings: SpottonSettings,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val scanIntervalMs: Long = 60 * 60 * 1000L,
) {
    fun runOnce(
        availableQuote: BigDecimal,
        batteryPercent: Int = 100,
        isCharging: Boolean = true,
        thermalStatus: ThermalStatus = ThermalStatus.NONE,
        btcCloses: List<BigDecimal> = emptyList(),
    ): ScanOutcome {
        val now = clockMs()
        val nextScan = now + scanIntervalMs

        if (!CpuGuard.canScan(batteryPercent, isCharging, thermalStatus)) {
            return ScanOutcome(emptyList(), nextScan, "cpu-guard")
        }

        val candidates = repository.allRules()
        if (candidates.isEmpty()) {
            return ScanOutcome(emptyList(), nextScan, "no-candidates")
        }

        // Free-capital gate first.
        if (!com.daemonlogic.spotton.domain.engine.SlotSizing
                .canFundAny(availableQuote, candidates, settings)
        ) {
            return ScanOutcome(emptyList(), nextScan, "free-capital-gate")
        }

        // BTC regime gate.
        if (btcCloses.isNotEmpty() && !BtcRegimeGate.allowsNewBuys(btcCloses)) {
            return ScanOutcome(emptyList(), nextScan, "btc-regime-gate")
        }

        // Return the cached shortlist (ranking happens in the trading engine).
        return ScanOutcome(candidates, nextScan, null)
    }
}
