package com.daemonlogic.spotton.binance

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class BinanceSignatureTest {
    @Test
    fun `signs the Binance documentation example payload`() {
        // Vector from the Binance Spot API documentation (HMAC SHA-256 example).
        val secret = "NhqPtmdSJYdKjVHjA7PZj4Mge3R5YNiP1e3UZjInClVN65XAbvqqM6A7H5fATj0j".toCharArray()
        val payload = "symbol=LTCBTC&side=BUY&type=LIMIT&timeInForce=GTC&quantity=1&price=0.1&recvWindow=5000&timestamp=1499827319559"
        assertEquals(
            "c8db56825ae71d6d79447849e617115f4a920fa2acdcab2b053c4b2838bd6b71",
            BinanceSignature.signHex(secret, payload),
        )
    }

    @Test
    fun `rejects an empty secret`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceSignature.signHex(CharArray(0), "timestamp=1")
        }
    }

    @Test
    fun `rejects a non ASCII secret`() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceSignature.signHex("sécret".toCharArray(), "timestamp=1")
        }
    }
}
