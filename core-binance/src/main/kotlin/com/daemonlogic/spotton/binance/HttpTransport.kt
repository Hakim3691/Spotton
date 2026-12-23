package com.daemonlogic.spotton.binance

data class HttpResult(
    val code: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
)

/**
 * Minimal GET transport. Binance REST calls go through this so session checks are testable
 * with recorded responses and no real network.
 */
fun interface HttpTransport {
    fun get(url: String, headers: Map<String, String>): HttpResult
}
