package com.daemonlogic.spotton.data

import androidx.room.Room
import com.daemonlogic.spotton.data.db.SlotDao
import com.daemonlogic.spotton.data.db.SpottonDatabase
import com.daemonlogic.spotton.data.db.TradeLedgerDao
import com.daemonlogic.spotton.data.db.entities.SlotEntity
import com.daemonlogic.spotton.data.db.entities.TradeLedgerEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SlotAndLedgerDaoTest {
    private lateinit var db: SpottonDatabase
    private lateinit var slotDao: SlotDao
    private lateinit var ledgerDao: TradeLedgerDao

    @Before
    fun setup() {
        db = Room
            .inMemoryDatabaseBuilder(
                RuntimeEnvironment.getApplication(),
                SpottonDatabase::class.java,
            ).allowMainThreadQueries()
            .build()
        slotDao = db.slotDao()
        ledgerDao = db.tradeLedgerDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun slotRoundTrip() {
        val slot = SlotEntity(
            symbol = "BTCUSDT",
            state = "BUY_PENDING",
            quoteAsset = "USDT",
            tickSize = "0.01",
            stepSize = "0.001",
            minQty = "0.001",
            minNotional = "5",
            orderQty = "0.01",
            buyPrice = "100",
            buyOrderId = 1L,
            tBuyEtaMs = 1000L,
            filledQty = "0",
            avgEntryPrice = null,
            sellOrderId = null,
            sellPrice = null,
            cooldownUntilMs = null,
        )
        val id = slotDao.upsert(slot)
        assertEquals(1L, id)
        assertEquals("BUY_PENDING", slotDao.slotById(id)?.state)
    }

    @Test
    fun ledgerInsertAndCount() {
        ledgerDao.insert(
            TradeLedgerEntity(
                symbol = "BTCUSDT",
                entryPrice = "100",
                exitPrice = "110",
                qty = "0.01",
                netPnlQuote = "0.1",
                entryTimestampMs = 1L,
                exitTimestampMs = 2L,
            ),
        )
        assertEquals(1, ledgerDao.count())
        assertEquals(1, ledgerDao.allEntries().size)
    }
}
