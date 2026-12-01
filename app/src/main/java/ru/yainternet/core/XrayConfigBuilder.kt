package ru.yainternet.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import ru.yainternet.data.AppSettings
import ru.yainternet.data.Server

/**
 * Builds the Xray config the VPN runs: Xray's own TUN inbound on the VpnService file descriptor,
 * phone DNS answered by Xray, optional direct routing for Russian sites and the local network.
 *
 * A share-link server becomes the "proxy" outbound of a config built here. A server that came as a
 * full Xray config runs that config: its outbounds, balancers, observatory, DNS and routing rules
 * stay, only the inbounds are replaced by the TUN and the rules above go in front of its own.
 */
object XrayConfigBuilder {
    const val TUN_TAG = "tun"
    const val PROXY_TAG = "proxy"
    const val DIRECT_TAG = "direct"
    const val BLOCK_TAG = "block"
    const val DNS_OUT_TAG = "dns-out"
    const val DNS_IN_TAG = "dns-in"
    const val TUN_MTU = 1500

    val PRIVATE_IPS = listOf(
        "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16", "100.64.0.0/10",
        "fc00::/7", "fe80::/10",
    )
    val RU_DOMAINS = listOf("domain:ru", "domain:xn--p1ai", "domain:su")
    /** Used for Russian sites when the geo databases are on the phone (see [GeoData]). */
    val RU_GEOSITE = listOf("geosite:category-ru")
    val RU_GEOIP = listOf("geoip:ru")

    private val gson = GsonBuilder().disableHtmlEscaping().create()

    /** True when the config would reference geoip:/geosite: databases. */
    fun needsGeoData(server: Server, settings: AppSettings): Boolean =
        settings.ruDirect || server.config?.let { it.contains("geoip:") || it.contains("geosite:") } == true

    /**
     * @param geoDir folder holding geoip.dat and geosite.dat, or null when they are not available;
     * Russian sites then go direct by domain only.
     */
    fun build(server: Server, settings: AppSettings, tunFd: Int, geoDir: String? = null): String {
        val root = server.config?.let { fullConfig(JsonParser.parseString(it).asJsonObject) }
            ?: linkConfig(server.outbounds)
        root.add("env", (root.getAsJsonObject("env") ?: JsonObject()).apply {
            addProperty("xray.tun.fd", tunFd.toString())
            if (geoDir != null) addProperty("xray.location.asset", geoDir)
        })
        root.add("log", JsonObject().apply { addProperty("loglevel", "warning") })
        root.add("inbounds", JsonArray().apply { add(tunInbound()) })

        val outbounds = root.getAsJsonArray("outbounds")
        val directTag = outbounds.tagOf("freedom") ?: outbounds.freeTag(DIRECT_TAG).also {
            outbounds.add(obj("tag" to it, "protocol" to "freedom"))
        }
        val dnsTag = outbounds.tagOf("dns") ?: outbounds.freeTag(DNS_OUT_TAG).also {
            outbounds.add(obj("tag" to it, "protocol" to "dns"))
        }

        val ours = JsonArray()
        // Phone DNS queries reach the TUN on port 53: answer them with Xray's DNS.
        ours.add(JsonObject().apply {
            add("inboundTag", arr(listOf(TUN_TAG)))
            addProperty("port", "53")
            addProperty("outboundTag", dnsTag)
        })
        ours.add(JsonObject().apply {
            add("ip", arr(PRIVATE_IPS))
            addProperty("outboundTag", directTag)
        })
        if (settings.ruDirect) {
            val domains = if (geoDir != null) RU_DOMAINS + RU_GEOSITE else RU_DOMAINS
            ours.add(JsonObject().apply {
                add("domain", arr(domains))
                addProperty("outboundTag", directTag)
            })
            if (geoDir != null) {
                ours.add(JsonObject().apply {
                    add("ip", arr(RU_GEOIP))
                    addProperty("outboundTag", directTag)
                })
            }
        }
        val routing = root.getAsJsonObject("routing") ?: JsonObject().also { root.add("routing", it) }
        val theirs = routing.getAsJsonArray("rules") ?: JsonArray()
        routing.add("rules", ours.apply { addAll(theirs) })
        if (!routing.has("domainStrategy")) routing.addProperty("domainStrategy", "AsIs")
        return gson.toJson(root)
    }

    /** A config with only the server's outbounds, for pingBatch. */
    fun pingConfig(serverOutbounds: String): String {
        val root = JsonObject()
        root.add("outbounds", JsonParser.parseString(serverOutbounds).asJsonArray.deepCopy())
        return root.toString()
    }

    private fun linkConfig(serverOutbounds: String): JsonObject {
        val root = JsonObject()
        root.add("dns", JsonObject().apply {
            addProperty("tag", DNS_IN_TAG)
            addProperty("queryStrategy", "UseIPv4")
            add("servers", arr(listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/dns-query")))
        })
        val outbounds = JsonArray()
        JsonParser.parseString(serverOutbounds).asJsonArray.forEachIndexed { index, element ->
            val outbound = element.asJsonObject.deepCopy()
            if (index == 0) outbound.addProperty("tag", PROXY_TAG)
            outbounds.add(outbound)
        }
        outbounds.add(obj("tag" to DIRECT_TAG, "protocol" to "freedom"))
        outbounds.add(obj("tag" to BLOCK_TAG, "protocol" to "blackhole"))
        outbounds.add(obj("tag" to DNS_OUT_TAG, "protocol" to "dns"))
        root.add("outbounds", outbounds)
        root.add("routing", JsonObject().apply {
            addProperty("domainStrategy", "AsIs")
            add("rules", JsonArray().apply {
                // Xray's own DNS lookups go through the server, so the provider cannot tamper with them.
                add(JsonObject().apply {
                    add("inboundTag", arr(listOf(DNS_IN_TAG)))
                    addProperty("outboundTag", PROXY_TAG)
                })
                add(JsonObject().apply {
                    addProperty("network", "tcp,udp")
                    addProperty("outboundTag", PROXY_TAG)
                })
            })
        })
        return root
    }

    /** The panel's config, with rules that named its own inbounds pointed at the TUN instead. */
    private fun fullConfig(config: JsonObject): JsonObject {
        val root = config.deepCopy()
        val oldInbounds = root.getAsJsonArray("inbounds")
            ?.mapNotNull { it.asJsonObjectOrNull()?.get("tag")?.asStringOrNull() }?.toSet().orEmpty()
        // The API needs an inbound of its own, which is gone; the remark is not an Xray field.
        root.remove("api")
        root.remove("remarks")
        root.getAsJsonObject("routing")?.getAsJsonArray("rules")?.forEach { element ->
            val rule = element.asJsonObjectOrNull() ?: return@forEach
            val tags = rule.getAsJsonArray("inboundTag") ?: return@forEach
            val mapped = tags.mapNotNull { it.asStringOrNull() }
                .map { if (it in oldInbounds) TUN_TAG else it }
                .distinct()
            rule.add("inboundTag", arr(mapped))
        }
        if (!root.has("outbounds")) root.add("outbounds", JsonArray())
        return root
    }

    private fun tunInbound() = JsonObject().apply {
        addProperty("tag", TUN_TAG)
        addProperty("protocol", "tun")
        add("settings", JsonObject().apply {
            addProperty("name", "xray0")
            addProperty("mtu", TUN_MTU)
        })
        add("sniffing", JsonObject().apply {
            addProperty("enabled", true)
            add("destOverride", arr(listOf("http", "tls", "quic")))
            addProperty("routeOnly", true)
        })
    }

    private fun JsonArray.tagOf(protocol: String): String? = firstNotNullOfOrNull { element ->
        val outbound = element.asJsonObjectOrNull() ?: return@firstNotNullOfOrNull null
        if (outbound.get("protocol")?.asStringOrNull() != protocol) return@firstNotNullOfOrNull null
        // A freedom outbound that fragments or redirects is not a plain "direct".
        val settings = outbound.getAsJsonObject("settings")
        if (protocol == "freedom" && settings != null && listOf("fragment", "redirect", "noises").any { settings.has(it) }) {
            return@firstNotNullOfOrNull null
        }
        outbound.get("tag")?.asStringOrNull()
    }

    /** [wanted], or wanted-2, -3… if the config already uses that tag. */
    private fun JsonArray.freeTag(wanted: String): String {
        val used = mapNotNull { it.asJsonObjectOrNull()?.get("tag")?.asStringOrNull() }.toSet()
        return generateSequence(1) { it + 1 }.map { if (it == 1) wanted else "$wanted-$it" }.first { it !in used }
    }

    private fun JsonElement.asJsonObjectOrNull(): JsonObject? = if (isJsonObject) asJsonObject else null
    private fun JsonElement.asStringOrNull(): String? = if (isJsonPrimitive) asString.takeIf { it.isNotBlank() } else null

    private fun obj(vararg pairs: Pair<String, String>) = JsonObject().apply {
        pairs.forEach { (k, v) -> addProperty(k, v) }
    }

    private fun arr(values: List<String>) = JsonArray().apply { values.forEach { add(it) } }
}
