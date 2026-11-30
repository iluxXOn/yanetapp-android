package ru.yainternet.core

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Checks the connection while the VPN is on. Requests from this app go through the tunnel like any
 * other app's (only Xray's own sockets bypass it), so this measures the real path.
 */
object ConnectionChecker {
    data class Result(val delayMs: Int, val ip: String?, val country: String?)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun check(): Result = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        client.newCall(Request.Builder().url(XrayCore.PING_URL).head().build()).execute().use { }
        val delay = ((System.nanoTime() - started) / 1_000_000).toInt()
        val (ip, country) = try {
            client.newCall(Request.Builder().url(IP_API_URL).build()).execute().use { response ->
                val json = JsonParser.parseString(response.body.string()).asJsonObject
                json.get("ip")?.asString to json.get("country")?.asString
            }
        } catch (_: Exception) {
            null to null
        }
        Result(delay, ip, country)
    }

    private const val IP_API_URL = "https://api.ip.sb/geoip"
}
