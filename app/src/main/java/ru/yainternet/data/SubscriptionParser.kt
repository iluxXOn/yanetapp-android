package ru.yainternet.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest
import java.util.Base64

/**
 * Turns a subscription body into servers.
 *
 * Panels send either full Xray JSON configs (one per server, named by "remarks"; Remnawave does this
 * for Happ-style clients) or share links, possibly Base64-encoded. JSON is handled here; links go
 * through libXray via [convertLinks], which returns outbounds whose tag is the server name.
 */
class SubscriptionParser(private val convertLinks: (String) -> JsonArray) {

    fun parse(subscriptionId: String, body: String): List<Server> {
        val text = body.trim().removePrefix("﻿")
        if (text.isEmpty()) return emptyList()
        parseXrayJson(text)?.let { return withIds(subscriptionId, it) }

        val links = decodeBase64List(text) ?: text
        parseXrayJson(links)?.let { return withIds(subscriptionId, it) }
        val outbounds = convertLinks(links)
        val servers = outbounds.mapNotNull { element ->
            val outbound = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val name = outbound.stringOrNull("tag").orEmpty()
            val proxy = outbound.deepCopy().apply { addProperty("tag", PROXY_TAG) }
            Draft(name, proxy.stringOrNull("protocol").orEmpty(), JsonArray().apply { add(proxy) }, null, PROXY_TAG)
        }
        return withIds(subscriptionId, servers)
    }

    private data class Draft(
        val name: String,
        val protocol: String,
        val outbounds: JsonArray,
        val config: JsonObject?,
        val pingTag: String?,
    )

    /** Full Xray configs: an array of them, or one object. Null when the text is not such JSON. */
    private fun parseXrayJson(text: String): List<Draft>? {
        if (!text.startsWith("[") && !text.startsWith("{")) return null
        val root = try {
            JsonParser.parseString(text)
        } catch (_: Exception) {
            return null
        }
        val configs: List<JsonObject> = when {
            root.isJsonArray -> root.asJsonArray.filter { it.isJsonObject }.map { it.asJsonObject }
            root.isJsonObject -> listOf(root.asJsonObject)
            else -> return null
        }
        val drafts = configs.mapIndexedNotNull { index, config -> draftFromConfig(config, index) }
        return drafts.takeIf { configs.any { it.has("outbounds") } }
    }

    /**
     * A full Xray config is kept whole, so its balancers ("auto" servers), routing rules (direct
     * hosts, blocking) and observatory keep working; only the inbounds are replaced at connect time.
     */
    private fun draftFromConfig(config: JsonObject, index: Int): Draft? {
        val outbounds = config.getAsJsonArray("outbounds") ?: return null
        val all = outbounds.filter { it.isJsonObject }.map { it.asJsonObject }
        val proxies = all.filter { it.stringOrNull("protocol") !in SERVICE_PROTOCOLS }
        if (proxies.isEmpty()) return null
        val selectors = config.getAsJsonObject("routing")?.getAsJsonArray("balancers")
            ?.filter { it.isJsonObject }
            ?.flatMap { b -> b.asJsonObject.getAsJsonArray("selector")?.mapNotNull { it.asStringOrNull() }.orEmpty() }
            .orEmpty()
        val isBalancer = selectors.isNotEmpty()
        val pingTarget = if (isBalancer) {
            proxies.firstOrNull { p -> val tag = p.stringOrNull("tag").orEmpty(); selectors.any { tag.startsWith(it) } }
        } else {
            null
        } ?: proxies.firstOrNull { it.stringOrNull("tag") == PROXY_TAG } ?: proxies.first()
        val name = config.stringOrNull("remarks") ?: pingTarget.stringOrNull("tag")?.takeIf { it != PROXY_TAG }
            ?: "Server ${index + 1}"
        return Draft(
            name = name,
            protocol = if (isBalancer) Server.PROTOCOL_BALANCER else pingTarget.stringOrNull("protocol").orEmpty(),
            outbounds = outbounds.deepCopy(),
            config = config.deepCopy(),
            pingTag = pingTarget.stringOrNull("tag"),
        )
    }

    private fun withIds(subscriptionId: String, drafts: List<Draft>): List<Server> {
        val used = mutableMapOf<String, Int>()
        return drafts.map { draft ->
            val base = stableId(subscriptionId, draft.name, (draft.config ?: draft.outbounds).toString())
            val count = used.merge(base, 1, Int::plus)!!
            Server(
                id = if (count == 1) base else "$base-$count",
                name = draft.name.ifBlank { draft.protocol },
                protocol = draft.protocol,
                outbounds = draft.outbounds.toString(),
                config = draft.config?.toString(),
                pingTag = draft.pingTag,
            )
        }
    }

    companion object {
        const val PROXY_TAG = "proxy"
        private val SERVICE_PROTOCOLS = setOf("freedom", "blackhole", "dns", "loopback")

        /** Same server content -> same ID across updates, so the selection survives a refresh. */
        fun stableId(subscriptionId: String, name: String, outbounds: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$subscriptionId\n$name\n$outbounds".toByteArray(Charsets.UTF_8))
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }

        /** A Base64 body (standard or URL-safe, padding optional) decoded, or null if it is not one. */
        fun decodeBase64List(text: String): String? {
            if (text.contains("://")) return null
            val compact = text.filterNot { it.isWhitespace() }
            if (compact.isEmpty() || compact.any { !(it.isLetterOrDigit() || it in "+/=-_") }) return null
            val normalized = compact.replace('-', '+').replace('_', '/').trimEnd('=')
            val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
            return try {
                String(Base64.getDecoder().decode(padded), Charsets.UTF_8).takeIf { decoded ->
                    decoded.contains("://") || decoded.trimStart().startsWith("[") || decoded.trimStart().startsWith("{")
                }
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun JsonElement.asStringOrNull(): String? =
            if (isJsonPrimitive) asString.takeIf { it.isNotBlank() } else null

        private fun JsonObject.stringOrNull(key: String): String? {
            val value: JsonElement = get(key) ?: return null
            return if (value.isJsonPrimitive) value.asString.takeIf { it.isNotBlank() } else null
        }
    }
}
