package com.daemonlogic.spotton.domain.universe

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CpuGuardTest {
    @Test
    fun `scan allowed by default`() {
        assertTrue(CpuGuard.canScan(100, true, ThermalStatus.NONE))
    }

    @Test
    fun `battery below floor and not charging blocks`() {
        assertFalse(CpuGuard.canScan(14, false, ThermalStatus.NONE))
        assertTrue(CpuGuard.canScan(14, true, ThermalStatus.NONE))
        assertTrue(CpuGuard.canScan(15, false, ThermalStatus.NONE))
    }

    @Test
    fun `thermal severe or worse blocks`() {
        assertFalse(CpuGuard.canScan(100, true, ThermalStatus.SEVERE))
        assertFalse(CpuGuard.canScan(100, true, ThermalStatus.CRITICAL))
        assertFalse(CpuGuard.canScan(100, true, ThermalStatus.EMERGENCY))
        assertTrue(CpuGuard.canScan(100, true, ThermalStatus.MODERATE))
    }

    @Test
    fun `custom floor`() {
        assertFalse(CpuGuard.canScan(19, false, ThermalStatus.NONE, 20))
        assertTrue(CpuGuard.canScan(20, false, ThermalStatus.NONE, 20))
    }
}
