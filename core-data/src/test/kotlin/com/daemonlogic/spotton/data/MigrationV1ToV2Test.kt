@file:Suppress("MaxLineLength", "EmptyFunctionBlock")

package com.daemonlogic.spotton.data

import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.daemonlogic.spotton.data.db.MIGRATION_1_2
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MigrationV1ToV2Test {
    private val dbName = "migration-v1-to-v2.db"

    @Before
    fun setup() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
    }

    @Test
    fun v1ToV2CreatesSlotsAndLedgerTables() {
        val context = RuntimeEnvironment.getApplication()
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration
            .builder(context)
            .name(dbName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `symbol_rules` (`symbol` TEXT NOT NULL, `quoteAsset` TEXT NOT NULL, `tickSize` TEXT NOT NULL, `stepSize` TEXT NOT NULL, `minQty` TEXT NOT NULL, `minNotional` TEXT NOT NULL, PRIMARY KEY(`symbol`))",
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `symbol_history` (`symbol` TEXT NOT NULL, `closes` TEXT NOT NULL, PRIMARY KEY(`symbol`))",
                        )
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) {
                    }
                },
            ).build()
        val helper = factory.create(config)
        val db = helper.writableDatabase
        MIGRATION_1_2.migrate(db)

        fun columns(table: String): List<String> {
            val cursor = db.query("PRAGMA table_info($table)")
            val names = mutableListOf<String>()
            while (cursor.moveToNext()) {
                names.add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
            cursor.close()
            return names
        }

        val slotColumns = columns("slots")
        assertTrue(slotColumns.containsAll(listOf("slotId", "symbol", "state", "orderQty", "buyPrice", "tBuyEtaMs", "filledQty")))
        val ledgerColumns = columns("trade_ledger")
        assertTrue(
            ledgerColumns.containsAll(
                listOf("id", "symbol", "entryPrice", "exitPrice", "qty", "netPnlQuote", "entryTimestampMs", "exitTimestampMs"),
            ),
        )

        db.close()
        helper.close()
    }
}
