package com.daemonlogic.spotton.data

import androidx.room.Room
import com.daemonlogic.spotton.data.db.SpottonDatabase
import com.daemonlogic.spotton.data.repository.RoomUniverseRepository
import com.daemonlogic.spotton.domain.model.SymbolRules
import com.daemonlogic.spotton.domain.universe.SymbolHistory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class RoomUniverseRepositoryTest {
    private lateinit var db: SpottonDatabase
    private lateinit var repo: RoomUniverseRepository

    @Before
    fun setup() {
        db = Room
            .inMemoryDatabaseBuilder(
                RuntimeEnvironment.getApplication(),
                SpottonDatabase::class.java,
            ).allowMainThreadQueries()
            .build()
        repo = RoomUniverseRepository(db.universeDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun saveAndLoadRules() {
        val rules = listOf(
            SymbolRules("BTCUSDT", "USDT", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5")),
        )
        repo.saveRules(rules)
        assertEquals(1, repo.allRules().size)
        assertEquals("BTCUSDT", repo.allRules().first().symbol)
    }

    @Test
    fun historyRoundTrip() {
        val history = SymbolHistory("ETHUSDT", listOf(BigDecimal("100"), BigDecimal("110")))
        repo.saveHistory(history)
        val loaded = repo.history("ETHUSDT")
        assertEquals(listOf(BigDecimal("100"), BigDecimal("110")), loaded?.dailyCloses)
    }

    @Test
    fun removeDeletesBoth() {
        repo.saveRules(listOf(SymbolRules("X", "USDT", BigDecimal("0.01"), BigDecimal("0.001"), BigDecimal("0.001"), BigDecimal("5"))))
        repo.saveHistory(SymbolHistory("X", listOf(BigDecimal("1"))))
        repo.remove("X")
        assertTrue(repo.allRules().isEmpty())
        assertEquals(null, repo.history("X"))
    }
}
