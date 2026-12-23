package com.daemonlogic.spotton.work

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.daemonlogic.spotton.binance.UniverseScanner
import com.daemonlogic.spotton.data.db.SpottonDatabaseProvider
import com.daemonlogic.spotton.data.repository.RoomUniverseRepository
import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.universe.ThermalStatus

@Suppress("SwallowedException")
class UniverseScanWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val db = SpottonDatabaseProvider.create(applicationContext)
        val repository = RoomUniverseRepository(db.universeDao())
        val settings = SpottonSettings()
        val scanner = UniverseScanner(repository, settings)
        val availableQuote = settings.capital()
        val outcome = scanner.runOnce(
            availableQuote = availableQuote,
            batteryPercent = batteryPercent(applicationContext),
            isCharging = isCharging(applicationContext),
            thermalStatus = thermalStatus(applicationContext),
        )
        ScanSchedule.update(applicationContext, outcome.nextScanAtMs)
        db.close()
        Result.success(workDataOf("nextScanAtMs" to outcome.nextScanAtMs))
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        fun batteryPercent(context: Context): Int {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                ?: return 100
            val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            return if (percent in 0..100) percent else 100
        }

        fun isCharging(context: Context): Boolean {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                ?: return true
            return manager.isCharging
        }

        fun thermalStatus(context: Context): ThermalStatus {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ThermalStatus.NONE
            val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return ThermalStatus.NONE
            return when (power.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> ThermalStatus.NONE
                PowerManager.THERMAL_STATUS_LIGHT -> ThermalStatus.LIGHT
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalStatus.MODERATE
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalStatus.SEVERE
                PowerManager.THERMAL_STATUS_CRITICAL -> ThermalStatus.CRITICAL
                PowerManager.THERMAL_STATUS_EMERGENCY -> ThermalStatus.EMERGENCY
                PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalStatus.EMERGENCY
                else -> ThermalStatus.NONE
            }
        }
    }
}
