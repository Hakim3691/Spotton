package com.daemonlogic.spotton.ui.session

import com.daemonlogic.spotton.domain.session.SessionValidator
import com.daemonlogic.spotton.storage.session.SessionPhase
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class SessionUiState(
    val apiKey: String = "",
    val apiSecret: String = "",
    val secretVisible: Boolean = false,
    val phase: SessionPhase = SessionPhase.LOCKED,
    val message: String? = null,
    val clockOffsetMs: Long = 0L,
    val recvWindowMs: Long = SessionValidator.DEFAULT_RECV_WINDOW_MS,
    val clipboardWarning: Boolean = false,
    val paperMode: Boolean = true,
    val paperCapital: BigDecimal = BigDecimal("100.00"),
    val liveCapital: BigDecimal = BigDecimal("100.00"),
    val nextScanAtMs: Long? = null,
) {
    val isLocked: Boolean
        get() = phase == SessionPhase.LOCKED

    val isValidating: Boolean
        get() = phase == SessionPhase.VALIDATING

    val isUnlocked: Boolean
        get() = phase == SessionPhase.UNLOCKED

    /** The CTA is enabled only when both fields are filled and no validation is running. */
    val canUnlock: Boolean
        get() = isLocked && apiKey.isNotBlank() && apiSecret.isNotBlank()

    val statusLabel: String
        get() = if (isUnlocked) STATUS_UNLOCKED else STATUS_LOCKED

    val activeCapital: BigDecimal
        get() = if (paperMode) paperCapital else liveCapital

    val modeChipLabel: String
        get() = if (paperMode) {
            "PAPER MODE (${formatUsd(activeCapital)})"
        } else {
            "LIVE MODE (${formatUsd(activeCapital)} — ${if (isUnlocked) "SESSION UNLOCKED" else "LOCKED"})"
        }

    val nextScanText: String
        get() {
            val ms = nextScanAtMs ?: return "Next scan: not scheduled"
            val instant = java.time.Instant.ofEpochMilli(ms)
            val zoned = instant.atZone(ZoneId.systemDefault())
            val formatter = DateTimeFormatter.ofPattern("MMM d, HH:mm")
            val formatted = zoned.format(formatter)
            return "Next scan: $formatted"
        }

    companion object {
        const val HEADER: String = "SESSION API KEY MANAGER (ZERO PERSISTENCE)"
        const val STATUS_LOCKED: String = "LOCKED / NO KEY"
        const val STATUS_UNLOCKED: String = "SESSION UNLOCKED"
        const val MANDATE: String =
            "Mandate: Keys are never saved to disk, database, or cloud. " +
                "Held in ephemeral memory only during active foreground app usage."
        const val CTA_UNLOCK: String = "Unlock In-Memory Trade Session"
        const val CTA_LOCK: String = "Lock & Wipe Keys"
        const val LABEL_KEY: String = "Binance API Key"
        const val LABEL_SECRET: String = "Binance API Secret"
        const val CLIPBOARD_WARNING: String =
            "Key pasted. Clear the clipboard so the secret does not stay outside the app."
        const val CLIPBOARD_CLEAR: String = "Clear clipboard"

        fun formatUsd(value: BigDecimal): String =
            "$" + value.setScale(2, RoundingMode.HALF_UP).toPlainString()
    }
}
