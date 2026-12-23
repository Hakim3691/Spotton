package com.daemonlogic.spotton.storage.session

import com.daemonlogic.spotton.domain.session.SessionValidationFailure
import com.daemonlogic.spotton.domain.session.SessionValidationResult
import com.daemonlogic.spotton.domain.session.SessionValidator
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SessionControllerTest {
    private fun chars(value: String): CharArray = value.toCharArray()

    @Test
    fun `successful validation unlocks the vault and clears the failure`() = runBlocking {
        val vault = SessionVault()
        val validator = SessionValidator { _, _ ->
            SessionValidationResult(ok = true, clockOffsetMs = 120L, recvWindowMs = 5_120L, canTrade = true, spotPermission = true)
        }
        val controller = SessionController(vault, validator)

        controller.unlock(chars("key"), chars("secret"))

        assertEquals(SessionPhase.UNLOCKED, controller.state.value.phase)
        assertNull(controller.state.value.failure)
        assertEquals(120L, controller.state.value.clockOffsetMs)
        assertEquals(5_120L, controller.state.value.recvWindowMs)
        assertTrue(vault.isUnlocked)
        assertTrue(controller.isUnlocked)
    }

    @Test
    fun `failed validation keeps the vault locked and reports the failure`() = runBlocking {
        val vault = SessionVault()
        val validator = SessionValidator { _, _ ->
            SessionValidationResult(ok = false, failure = SessionValidationFailure.INVALID_KEY)
        }
        val controller = SessionController(vault, validator)

        controller.unlock(chars("key"), chars("secret"))

        assertEquals(SessionPhase.LOCKED, controller.state.value.phase)
        assertEquals(SessionValidationFailure.INVALID_KEY, controller.state.value.failure)
        assertTrue(vault.isLocked)
    }

    @Test
    fun `blank credentials fail without calling Binance`() = runBlocking {
        val vault = SessionVault()
        var called = false
        val validator = SessionValidator { _, _ ->
            called = true
            SessionValidationResult(ok = true)
        }
        val controller = SessionController(vault, validator)

        controller.unlock(CharArray(0), chars("secret"))

        assertEquals(SessionValidationFailure.BLANK_CREDENTIALS, controller.state.value.failure)
        assertFalse(called)
        assertTrue(vault.isLocked)
    }

    @Test
    fun `validator exception becomes a network failure and leaves the vault locked`() = runBlocking {
        val vault = SessionVault()
        val validator = SessionValidator { _, _ -> throw IllegalStateException("offline") }
        val controller = SessionController(vault, validator)

        controller.unlock(chars("key"), chars("secret"))

        assertEquals(SessionPhase.LOCKED, controller.state.value.phase)
        assertEquals(SessionValidationFailure.NETWORK, controller.state.value.failure)
        assertTrue(vault.isLocked)
    }

    @Test
    fun `explicit lock wipes keys and resets state`() = runBlocking {
        val vault = SessionVault()
        val controller = SessionController(vault, SessionValidator { _, _ -> SessionValidationResult(ok = true) })
        controller.unlock(chars("key"), chars("secret"))
        assertTrue(vault.isUnlocked)

        controller.lock()

        assertEquals(SessionPhase.LOCKED, controller.state.value.phase)
        assertFalse(controller.isUnlocked)
        assertNull(controller.state.value.failure)
    }

    @Test
    fun `background beyond grace wipes the vault and resets state`() = runBlocking {
        val vault = SessionVault(backgroundGraceMs = 30_000L)
        val controller = SessionController(vault, SessionValidator { _, _ -> SessionValidationResult(ok = true) })
        controller.unlock(chars("key"), chars("secret"))

        controller.onAppBackgrounded(nowMs = 1_000L)
        assertFalse(controller.recheckBackgroundTimeout(nowMs = 20_000L))
        assertEquals(SessionPhase.UNLOCKED, controller.state.value.phase)
        assertTrue(controller.recheckBackgroundTimeout(nowMs = 31_000L))
        assertEquals(SessionPhase.LOCKED, controller.state.value.phase)
        assertFalse(controller.isUnlocked)
    }

    @Test
    fun `fail then retry works`() = runBlocking {
        val vault = SessionVault()
        var attempt = 0
        val validator = SessionValidator { _, _ ->
            attempt++
            if (attempt == 1) {
                SessionValidationResult(ok = false, failure = SessionValidationFailure.NETWORK)
            } else {
                SessionValidationResult(ok = true)
            }
        }
        val controller = SessionController(vault, validator)

        controller.unlock(chars("key"), chars("secret"))
        assertEquals(SessionValidationFailure.NETWORK, controller.state.value.failure)

        controller.unlock(chars("key"), chars("secret"))
        assertEquals(SessionPhase.UNLOCKED, controller.state.value.phase)
        assertNull(controller.state.value.failure)
        assertTrue(vault.isUnlocked)
    }
}
