package com.daemonlogic.spotton.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object UniverseWorkScheduler {
    const val DAILY_SYNC = "spotton_universe_sync_daily"
    const val HOURLY_SCAN = "spotton_universe_scan_hourly"

    // WorkManager has no thermal constraint; thermal/battery floors are enforced at runtime
    // by CpuGuard inside each worker. Network + battery-not-low are the OS-level gates.
    val constraints: Constraints = Constraints
        .Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    fun schedule(context: Context) {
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
