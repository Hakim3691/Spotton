package com.daemonlogic.spotton.domain.universe

/**
 * On-device CPU/battery/thermal guard. Pure function: callers pass the measured values.
 */
enum class ThermalStatus {
    NONE,
    LIGHT,
    MODERATE,
    SEVERE,
    CRITICAL,
    EMERGENCY,
}

object CpuGuard {
    /** True when a scan is allowed to run. */
    fun canScan(
        batteryPercent: Int,
        isCharging: Boolean,
        thermalStatus: ThermalStatus,
        batteryFloorPercent: Int = 15,
    ): Boolean {
        if (thermalStatus.ordinal >= ThermalStatus.SEVERE.ordinal) return false
        if (batteryPercent < batteryFloorPercent && !isCharging) return false
        return true
    }
}
