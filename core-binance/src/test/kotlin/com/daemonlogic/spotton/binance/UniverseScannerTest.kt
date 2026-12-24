package com.daemonlogic.spotton.binance

import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.model.SymbolRules
import com.daemonlogic.spotton.domain.universe.InMemoryUniverseRepository
import com.daemonlogic.spotton.domain.universe.ThermalStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class UniverseScannerTest {
    private val settings = SpottonSettings()

    private fun repoWithCandidate(): InMemoryUniverseRepository {
        val repo = InMemoryUniverseRepository()
        repo.saveRules(
            listOf(SymbolRules("BTCUSDT", "USDT", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))),
        )
        return repo
    }

    @Test
    fun `cpu guard blocks scan`() {
        val scanner = UniverseScanner(repoWithCandidate(), settings, clockMs = { 1000L })
        val outcome = scanner.runOnce(BigDecimal("100"), batteryPercent = 10, isCharging = false)
        assertEquals("cpu-guard", outcome.skippedReason)
        assertTrue(outcome.shortlist.isEmpty())
        assertEquals(1000L + 60 * 60 * 1000L, outcome.nextScanAtMs)
    }

    @Test
    fun `no candidates returns no-candidates`() {
        val scanner = UniverseScanner(InMemoryUniverseRepository(), settings, clockMs = { 2000L })
        val outcome = scanner.runOnce(BigDecimal("100"))
        assertEquals("no-candidates", outcome.skippedReason)
        assertTrue(outcome.shortlist.isEmpty())
    }

    @Test
    fun `free capital gate blocks when cannot fund`() {
        val repo = repoWithCandidate()
        val scanner = UniverseScanner(repo, settings, clockMs = { 3000L })
        val outcome = scanner.runOnce(BigDecimal("1")) // too small
        assertEquals("free-capital-gate", outcome.skippedReason)
        assertTrue(outcome.shortlist.isEmpty())
    }

    @Test
    fun `btc regime gate blocks on breakdown`() {
        val repo = repoWithCandidate()
        val scanner = UniverseScanner(repo, settings, clockMs = { 4000L })
        val btc = listOf(
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("100"),
            BigDecimal("90"),
        )
        val outcome = scanner.runOnce(BigDecimal("100"), btcCloses = btc)
        assertEquals("btc-regime-gate", outcome.skippedReason)
        assertTrue(outcome.shortlist.isEmpty())
    }

    @Test
    fun `successful scan returns candidates and next scan time`() {
        val repo = repoWithCandidate()
        val scanner = UniverseScanner(repo, settings, clockMs = { 5000L })
        val outcome = scanner.runOnce(BigDecimal("100"))
        assertNull(outcome.skippedReason)
        assertEquals(1, outcome.shortlist.size)
        assertEquals(5000L + 60 * 60 * 1000L, outcome.nextScanAtMs)
    }

    @Test
    fun `thermal severe blocks`() {
        val repo = repoWithCandidate()
        val scanner = UniverseScanner(repo, settings, clockMs = { 6000L })
        val outcome = scanner.runOnce(BigDecimal("100"), thermalStatus = ThermalStatus.SEVERE)
        assertEquals("cpu-guard", outcome.skippedReason)
    }
}
