package com.daemonlogic.spotton.work

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ScanSchedule {
    private const val PREFS_NAME: String = "spotton_scan_schedule"
    private const val KEY_NEXT_SCAN_AT_MS: String = "next_scan_at_ms"

    private val _nextScanAtMs = MutableStateFlow<Long?>(null)
    val nextScanAtMs: StateFlow<Long?> = _nextScanAtMs.asStateFlow()

    /** Loads any persisted value into the flow. Safe to call more than once. */
    fun init(context: Context) {
        val stored = context
            .applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_NEXT_SCAN_AT_MS, 0L)
        if (stored > 0L) {
            _nextScanAtMs.value = stored
        }
    }

    /** Test-only reset so tests can reinitialize from a clean state. */
    internal fun resetForTesting() {
        _nextScanAtMs.value = null
    }

    /** Updates the in-memory flow and persists the value. */
    fun update(context: Context, nextScanAtMs: Long) {
        _nextScanAtMs.value = nextScanAtMs
        context
            .applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_NEXT_SCAN_AT_MS, nextScanAtMs)
            .apply()
    }
}
