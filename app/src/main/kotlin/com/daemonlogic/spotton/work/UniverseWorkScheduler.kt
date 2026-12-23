package com.daemonlogic.spotton.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object UniverseWorkScheduler {
    private const val DAILY_SYNC = "spotton_universe_sync_daily"
    private const val HOURLY_SCAN = "spotton_universe_scan_hourly"

    fun schedule(context: Context) {
        // WorkManager has no thermal constraint; thermal/battery floors are enforced at runtime
        // by CpuGuard inside each worker. Network + battery-not-low are the OS-level gates.
        val constraints = Constraints
            .Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val daily = PeriodicWorkRequestBuilder<UniverseSyncWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        val hourly = PeriodicWorkRequestBuilder<UniverseScanWorker>(1, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(DAILY_SYNC, ExistingPeriodicWorkPolicy.KEEP, daily)
        wm.enqueueUniquePeriodicWork(HOURLY_SCAN, ExistingPeriodicWorkPolicy.KEEP, hourly)
    }
}
