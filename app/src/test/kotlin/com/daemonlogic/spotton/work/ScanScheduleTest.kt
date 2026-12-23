package com.daemonlogic.spotton.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScanScheduleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        ScanSchedule.resetForTesting()
        context
            .getSharedPreferences("spotton_scan_schedule", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `init restores persisted value into flow`() {
        context
            .getSharedPreferences("spotton_scan_schedule", Context.MODE_PRIVATE)
            .edit()
            .putLong("next_scan_at_ms", 12345L)
            .commit()

        ScanSchedule.init(context)

        assertEquals(12345L, ScanSchedule.nextScanAtMs.value)
    }

    @Test
    fun `init with no persisted value leaves flow null`() {
        ScanSchedule.init(context)

        assertNull(ScanSchedule.nextScanAtMs.value)
    }

    @Test
    fun `update persists value and updates flow`() {
        ScanSchedule.update(context, 999L)

        assertEquals(999L, ScanSchedule.nextScanAtMs.value)
        val stored = context
            .getSharedPreferences("spotton_scan_schedule", Context.MODE_PRIVATE)
            .getLong("next_scan_at_ms", 0L)
        assertEquals(999L, stored)
    }
}
