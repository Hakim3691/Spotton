package com.daemonlogic.spotton.storage.session

import com.daemonlogic.spotton.domain.session.SessionValidationFailure
import com.daemonlogic.spotton.domain.session.SessionValidationResult
import com.daemonlogic.spotton.domain.session.SessionValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.cancellation.CancellationException

enum class SessionPhase {
    LOCKED,
    VALIDATING,
    UNLOCKED,
}

data class SessionState(
    val phase: SessionPhase = SessionPhase.LOCKED,
    val failure: SessionValidationFailure? = null,
    val clockOffsetMs: Long = 0L,
    val recvWindowMs: Long = SessionValidator.DEFAULT_RECV_WINDOW_MS,
)

/**
 * Coordinates the ephemeral vault and the Binance validator.
 * Validation runs before unlock. A failed validation never leaves credentials in the vault.
 */
class SessionController(
    private val vault: SessionVault,
    private val validator: SessionValidator,
) {
    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    val isUnlocked: Boolean
        get() = vault.isUnlocked

    /** Validator exceptions are reported as a NETWORK failure; no credential detail is exposed. */
    @Suppress("SwallowedException")
    suspend fun unlock(apiKey: CharArray, apiSecret: CharArray) {
        if (apiKey.isEmpty() || apiSecret.isEmpty()) {
            _state.value = SessionState(failure = SessionValidationFailure.BLANK_CREDENTIALS)
            return
        }
        if (_state.value.phase == SessionPhase.VALIDATING) return
        _state.value = SessionState(phase = SessionPhase.VALIDATING)

        val result: SessionValidationResult = try {
            validator.validate(apiKey, apiSecret)
        } catch (e: CancellationException) {
            _state.value = SessionState()
            throw e
        } catch (e: Exception) {
            SessionValidationResult(ok = false, failure = SessionValidationFailure.NETWORK)
        }

        _state.value = if (result.ok) {
            vault.unlock(apiKey, apiSecret)
            SessionState(
                phase = SessionPhase.UNLOCKED,
                clockOffsetMs = result.clockOffsetMs,
                recvWindowMs = result.recvWindowMs,
            )
        } else {
            vault.lock()
            SessionState(
                failure = result.failure ?: SessionValidationFailure.UNEXPECTED,
                clockOffsetMs = result.clockOffsetMs,
                recvWindowMs = result.recvWindowMs,
            )
        }
    }

    /** Lock and wipe keys on explicit user action. */
    fun lock() {
        vault.lock()
        _state.value = SessionState()
    }

    fun onAppBackgrounded(nowMs: Long = System.currentTimeMillis()) {
        vault.onBackgrounded(nowMs)
    }

    /** Returns true when this call wiped the session because background grace expired. */
    fun onAppForegrounded(nowMs: Long = System.currentTimeMillis()): Boolean {
        val wiped = vault.onForegrounded(nowMs)
        if (wiped) _state.value = SessionState()
        return wiped
    }

    /** Returns true when this call wiped the session because background grace expired. */
    fun recheckBackgroundTimeout(nowMs: Long = System.currentTimeMillis()): Boolean {
        val wiped = vault.lockIfBackgroundExpired(nowMs)
        if (wiped) _state.value = SessionState()
        return wiped
    }
}
