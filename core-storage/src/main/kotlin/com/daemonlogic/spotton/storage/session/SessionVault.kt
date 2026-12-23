package com.daemonlogic.spotton.storage.session

/**
 * Ephemeral in-memory vault for Binance API credentials.
 *
 * Mandate: keys are never written to disk, database, preferences or cloud. They live only
 * in zeroable CharArray buffers while the session is unlocked, and are overwritten with
 * '\u0000' on lock, on background grace expiry, and when the process ends.
 */
class SessionVault(
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val backgroundGraceMs: Long = DEFAULT_BACKGROUND_GRACE_MS,
) {
    private val guard = Any()
    private var keyBuffer: CharArray? = null
    private var secretBuffer: CharArray? = null
    private var backgroundedAtMs: Long? = null

    val isUnlocked: Boolean
        get() = synchronized(guard) { keyBuffer != null && secretBuffer != null }

    val isLocked: Boolean
        get() = !isUnlocked

    /** Copies the credentials into the vault, wiping any previous buffers first. */
    fun unlock(apiKey: CharArray, apiSecret: CharArray) {
        require(apiKey.isNotEmpty()) { "API key must not be empty" }
        require(apiSecret.isNotEmpty()) { "API secret must not be empty" }
        synchronized(guard) {
            wipeLocked()
            keyBuffer = apiKey.copyOf()
            secretBuffer = apiSecret.copyOf()
            backgroundedAtMs = null
        }
    }

    /** Overwrites both buffers with zeros and drops the references. */
    fun lock() {
        synchronized(guard) {
            wipeLocked()
            backgroundedAtMs = null
        }
    }

    /** Marks the moment the app left the foreground. No-op while locked. */
    fun onBackgrounded(nowMs: Long = this.nowMs()) {
        synchronized(guard) {
            if (keyBuffer != null && secretBuffer != null) {
                backgroundedAtMs = nowMs
            }
        }
    }

    /**
     * Call when the app returns to the foreground. Wipes the session and returns true when
     * the background grace window has elapsed.
     */
    fun onForegrounded(nowMs: Long = this.nowMs()): Boolean {
        synchronized(guard) {
            val since = backgroundedAtMs ?: return false
            backgroundedAtMs = null
            if (nowMs - since >= backgroundGraceMs) {
                wipeLocked()
                return true
            }
            return false
        }
    }

    /** Call while still in the background to wipe the session as soon as grace expires. */
    fun lockIfBackgroundExpired(nowMs: Long = this.nowMs()): Boolean {
        synchronized(guard) {
            val since = backgroundedAtMs ?: return false
            if (nowMs - since >= backgroundGraceMs) {
                wipeLocked()
                backgroundedAtMs = null
                return true
            }
            return false
        }
    }

    /**
     * Runs [block] with copies of the credentials and wipes those copies afterwards.
     * Returns null while locked.
     */
    fun <T> withCredentials(block: (CharArray, CharArray) -> T): T? {
        val keyCopy: CharArray
        val secretCopy: CharArray
        synchronized(guard) {
            val key = keyBuffer ?: return null
            val secret = secretBuffer ?: return null
            keyCopy = key.copyOf()
            secretCopy = secret.copyOf()
        }
        return try {
            block(keyCopy, secretCopy)
        } finally {
            wipe(keyCopy)
            wipe(secretCopy)
        }
    }

    /** Test hook: live buffer references, so tests can confirm they are zeroed after a wipe. */
    internal fun buffersForTest(): Pair<CharArray?, CharArray?> =
        synchronized(guard) { keyBuffer to secretBuffer }

    private fun wipeLocked() {
        keyBuffer?.let(::wipe)
        secretBuffer?.let(::wipe)
        keyBuffer = null
        secretBuffer = null
    }

    companion object {
        const val DEFAULT_BACKGROUND_GRACE_MS: Long = 30_000L
        const val ZERO_CHAR: Char = '\u0000'

        fun wipe(buffer: CharArray) {
            buffer.fill(ZERO_CHAR)
            buffer.fill(ZERO_CHAR)
        }
    }
}
