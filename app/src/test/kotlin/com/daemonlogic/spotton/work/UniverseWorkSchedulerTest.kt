package com.daemonlogic.spotton.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UniverseWorkSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `constraints require connected network`() {
        assertEquals(NetworkType.CONNECTED, UniverseWorkScheduler.constraints.requiredNetworkType)
    }

    @Test
    fun `constraints require battery not low`() {
        assertTrue(UniverseWorkScheduler.constraints.requiresBatteryNotLow())
    }

    @Test
    fun `schedule enqueues daily and hourly unique work`() {
        UniverseWorkScheduler.schedule(context)
        val wm = WorkManager.getInstance(context)
        val daily = wm.getWorkInfosForUniqueWork(UniverseWorkScheduler.DAILY_SYNC).get()
        val hourly = wm.getWorkInfosForUniqueWork(UniverseWorkScheduler.HOURLY_SCAN).get()
        assertEquals(1, daily.size)
        assertEquals(1, hourly.size)
    }
}
