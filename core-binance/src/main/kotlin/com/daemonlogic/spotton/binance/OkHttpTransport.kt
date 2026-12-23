package com.daemonlogic.spotton.binance

import okhttp3.OkHttpClient
import okhttp3.Request

class OkHttpTransport(
    private val client: OkHttpClient = OkHttpClient(),
) : HttpTransport {
    override fun get(url: String, headers: Map<String, String>): HttpResult {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (name, value) -> builder.header(name, value) }
        client.newCall(builder.build()).execute().use { response ->
            val headers = response.headers.names().associateWith { name -> response.headers[name].orEmpty() }
            return HttpResult(code = response.code, body = response.body?.string().orEmpty(), headers = headers)
        }
    }
}
