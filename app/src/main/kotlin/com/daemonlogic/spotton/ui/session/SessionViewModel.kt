package com.daemonlogic.spotton.ui.session

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.daemonlogic.spotton.SpottonApplication
import com.daemonlogic.spotton.domain.model.SpottonSettings
import com.daemonlogic.spotton.domain.session.SessionValidationFailure
import com.daemonlogic.spotton.storage.session.SessionController
import com.daemonlogic.spotton.storage.session.SessionPhase
import com.daemonlogic.spotton.storage.session.SessionVault
import com.daemonlogic.spotton.work.ScanSchedule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SessionViewModel(
    application: Application,
    controller: SessionController = (application as SpottonApplication).sessionController,
) : AndroidViewModel(application) {
    private val controller: SessionController = controller
    private val defaults = SpottonSettings()

    private val _state = MutableStateFlow(
        SessionUiState(
            paperMode = defaults.paperMode,
            paperCapital = defaults.paperCapital,
            liveCapital = defaults.liveCapital,
        ),
    )
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            ScanSchedule.nextScanAtMs.collect { nextScanAtMs ->
                _state.update { current -> current.copy(nextScanAtMs = nextScanAtMs) }
            }
        }
        viewModelScope.launch {
            controller.state.collect { session ->
                _state.update { current ->
                    if (session.phase == SessionPhase.UNLOCKED) {
                        // Handoff is complete: clear the UI text buffers.
                        current.copy(
                            phase = session.phase,
                            message = null,
                            apiKey = "",
                            apiSecret = "",
                            secretVisible = false,
                            clipboardWarning = false,
                            clockOffsetMs = session.clockOffsetMs,
                            recvWindowMs = session.recvWindowMs,
                        )
                    } else {
                        current.copy(
                            phase = session.phase,
                            message = failureMessage(session.failure),
                            clockOffsetMs = session.clockOffsetMs,
                            recvWindowMs = session.recvWindowMs,
                        )
                    }
                }
            }
        }
    }

    fun onApiKeyChange(value: String) {
        if (_state.value.isUnlocked) return
        val next = value.take(MAX_FIELD_LENGTH)
        _state.update { current ->
            val pasted = isPaste(current.apiKey, next)
            current.copy(apiKey = next, clipboardWarning = current.clipboardWarning || pasted)
        }
    }

    fun onApiSecretChange(value: String) {
        if (_state.value.isUnlocked) return
        val next = value.take(MAX_FIELD_LENGTH)
        _state.update { current ->
            val pasted = isPaste(current.apiSecret, next)
            current.copy(apiSecret = next, clipboardWarning = current.clipboardWarning || pasted)
        }
    }

    fun onToggleSecretVisible() {
        _state.update { it.copy(secretVisible = !it.secretVisible) }
    }

    fun onClearApiKey() {
        _state.update { it.copy(apiKey = "") }
    }

    fun onClearClipboard() {
        clearSystemClipboard()
        _state.update { it.copy(clipboardWarning = false) }
    }

    fun onUnlock() {
        val current = _state.value
        if (!current.canUnlock) return
        val keyChars = current.apiKey.toCharArray()
        val secretChars = current.apiSecret.toCharArray()
        viewModelScope.launch {
            try {
                controller.unlock(keyChars, secretChars)
            } finally {
                SessionVault.wipe(keyChars)
                SessionVault.wipe(secretChars)
            }
        }
    }

    fun onLock() {
        controller.lock()
    }

    private fun clearSystemClipboard() {
        val manager = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.clearPrimaryClip()
        } else {
            manager.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }

    private fun isPaste(previous: String, next: String): Boolean =
        next.length - previous.length >= PASTE_MIN_CHARS && next.isNotBlank()

    private fun failureMessage(failure: SessionValidationFailure?): String? = when (failure) {
        null -> null
        SessionValidationFailure.BLANK_CREDENTIALS -> "Enter both the API Key and API Secret."
        SessionValidationFailure.NETWORK -> "Could not reach Binance. Check the connection and try again."
        SessionValidationFailure.CLOCK_SYNC -> "Could not sync the clock with Binance. Try again."
        SessionValidationFailure.INVALID_KEY -> "Binance rejected the API Key or Secret."
        SessionValidationFailure.PERMISSION -> "This API Key cannot trade Spot. Enable Spot trading permission."
        SessionValidationFailure.UNEXPECTED -> "Validation failed. Nothing was saved."
    }

    companion object {
        private const val MAX_FIELD_LENGTH = 256
        private const val PASTE_MIN_CHARS = 12
    }
}
