package com.daemonlogic.spotton.binance

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Binance Spot HMAC SHA-256 request signing for the API Secret.
 * The secret stays in CharArray until the key bytes are built, and the key bytes are wiped after use.
 */
object BinanceSignature {
    private const val ALGORITHM = "HmacSHA256"
    private val HEX = "0123456789abcdef".toCharArray()

    /**
     * Signs [payload] (the query string without the signature parameter) with [secret].
     * Binance API secrets are ASCII; a non-ASCII character is rejected.
     */
    fun signHex(secret: CharArray, payload: String): String {
        require(secret.isNotEmpty()) { "secret must not be empty" }
        val keyBytes = ByteArray(secret.size) { index ->
            val code = secret[index].code
            require(code in 1..127) { "secret must be ASCII" }
            code.toByte()
        }
        try {
            val mac = Mac.getInstance(ALGORITHM)
            mac.init(SecretKeySpec(keyBytes, ALGORITHM))
            val digest = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
            return toHex(digest)
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun toHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        bytes.forEachIndexed { index, byte ->
            val value = byte.toInt() and 0xFF
            out[index * 2] = HEX[value ushr 4]
            out[index * 2 + 1] = HEX[value and 0x0F]
        }
        return String(out)
    }
}
