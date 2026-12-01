package ru.yainternet.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.yainternet.BuildConfig
import ru.yainternet.core.XrayConfigBuilder
import ru.yainternet.core.XrayCore
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Downloads subscriptions the way Happ does and keeps their servers in [Store]. */
class SubscriptionRepository(private val context: Context) {

    class SubscriptionException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause)

    enum class Reason { BAD_LINK, NETWORK, HTTP, EMPTY }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val parser = SubscriptionParser(XrayCore::convertShareLinks)

    @SuppressLint("HardwareIds") // The per-app Android ID is what panels use to count devices.
    private fun headers(): Map<String, String> = DeviceHeaders.build(
        hwid = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID),
        osVersion = Build.VERSION.RELEASE,
        model = Build.MODEL,
        appVersion = BuildConfig.VERSION_NAME,
    )

    /** Adds a subscription by link (or refreshes it if it is already there). */
    suspend fun add(rawUrl: String): Subscription {
        val url = normalizeUrl(rawUrl) ?: throw SubscriptionException(Reason.BAD_LINK)
        val existing = Store.state.value.subscriptions.firstOrNull { it.url == url }
        val id = existing?.id ?: UUID.randomUUID().toString()
        val fetched = fetch(id, url, existing)
        Store.update { state ->
            val subs = if (existing == null) state.subscriptions + fetched
            else state.subscriptions.map { if (it.id == id) fetched else it }
            state.copy(
                subscriptions = subs,
                selectedServerId = state.selectedServerId?.takeIf { state.findServer(it) != null }
                    ?: fetched.servers.firstOrNull()?.id,
            )
        }
        return fetched
    }

    suspend fun refresh(id: String) {
        val existing = Store.state.value.subscriptions.firstOrNull { it.id == id } ?: return
        val fetched = fetch(id, existing.url, existing)
        Store.update { state ->
            val updated = state.copy(subscriptions = state.subscriptions.map { if (it.id == id) fetched else it })
            // Keep the selection; if that server disappeared, take one with the same name, else the first.
            val selectedGone = state.findServer(state.selectedServerId)?.first?.id == id &&
                updated.findServer(state.selectedServerId) == null
            if (!selectedGone) updated else {
                val oldName = state.findServer(state.selectedServerId)?.second?.name
                val next = fetched.servers.firstOrNull { it.name == oldName } ?: fetched.servers.firstOrNull()
                updated.copy(selectedServerId = next?.id)
            }
        }
    }

    /** Refreshes every subscription; returns how many failed. */
    suspend fun refreshAll(): Int {
        var failed = 0
        for (sub in Store.state.value.subscriptions) {
            try {
                refresh(sub.id)
            } catch (_: Exception) {
                failed++
            }
        }
        return failed
    }

    fun remove(id: String) {
        Store.update { state ->
            val subs = state.subscriptions.filterNot { it.id == id }
            val next = state.copy(subscriptions = subs)
            if (next.findServer(state.selectedServerId) != null) next
            else next.copy(selectedServerId = subs.firstNotNullOfOrNull { it.servers.firstOrNull()?.id })
        }
    }

    fun rename(id: String, title: String) {
        Store.update { state ->
            state.copy(subscriptions = state.subscriptions.map {
                if (it.id == id) it.copy(title = title.trim().ifEmpty { it.title }) else it
            })
        }
    }

    private suspend fun fetch(id: String, url: String, existing: Subscription?): Subscription =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).apply {
                headers().forEach { (k, v) -> header(k, v) }
            }.build()
            val (body, info) = try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw SubscriptionException(Reason.HTTP)
                    val info = SubscriptionInfo.fromHeaders { name -> response.header(name) }
                    (response.body.string()) to info
                }
            } catch (e: SubscriptionException) {
                throw e
            } catch (e: IOException) {
                throw SubscriptionException(Reason.NETWORK, e)
            }
            val servers = try {
                parser.parse(id, body)
            } catch (e: Exception) {
                throw SubscriptionException(Reason.EMPTY, e)
            }
            if (servers.isEmpty()) throw SubscriptionException(Reason.EMPTY)
            Subscription(
                id = id,
                url = url,
                title = existing?.title?.takeIf { it.isNotBlank() && it != existing.info.title }
                    ?: info.title ?: hostOf(url),
                servers = servers.map { server ->
                    val old = existing?.servers?.firstOrNull { it.id == server.id }
                    server.copy(delayMs = old?.delayMs)
                },
                updatedAt = System.currentTimeMillis(),
                info = info,
                collapsed = existing?.collapsed ?: false,
            )
        }

    /** Measures every server (only while disconnected: libXray refuses pings during a session). */
    suspend fun pingAll() = withContext(Dispatchers.IO) {
        val servers = Store.state.value.allServers
        val results = mutableMapOf<String, Int>()
        servers.chunked(XrayCore.PING_BATCH_LIMIT).forEach { chunk ->
            val delays = try {
                XrayCore.pingBatch(chunk.map { XrayConfigBuilder.pingConfig(it.outbounds) to (it.pingTag ?: "proxy") })
            } catch (_: Exception) {
                chunk.map { -1 }
            }
            chunk.zip(delays).forEach { (server, delay) -> results[server.id] = delay }
            Store.update { state ->
                state.copy(subscriptions = state.subscriptions.map { sub ->
                    sub.copy(servers = sub.servers.map { s -> results[s.id]?.let { s.copy(delayMs = it) } ?: s })
                })
            }
        }
    }

    companion object {
        /** Accepts a plain link or yainternet://add/<link>; returns null if it is not an http(s) link. */
        fun normalizeUrl(raw: String): String? {
            var text = raw.trim()
            val prefix = "yainternet://add/"
            if (text.startsWith(prefix, ignoreCase = true)) text = text.substring(prefix.length)
            if (!text.startsWith("http://", true) && !text.startsWith("https://", true)) return null
            return text.takeIf { it.length > 10 && !it.any { c -> c.isWhitespace() } }
        }

        fun hostOf(url: String): String =
            url.substringAfter("://").substringBefore('/').substringBefore('?').ifEmpty { url }
    }
}
