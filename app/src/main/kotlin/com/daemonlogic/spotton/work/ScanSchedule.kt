package com.daemonlogic.spotton.work

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ScanSchedule {
    private val _nextScanAtMs = MutableStateFlow<Long?>(null)
    val nextScanAtMs: StateFlow<Long?> = _nextScanAtMs.asStateFlow()

    fun update(nextScanAtMs: Long) {
        _nextScanAtMs.value = nextScanAtMs
    }
}
