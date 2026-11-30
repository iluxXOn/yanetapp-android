package ru.yainternet.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import ru.yainternet.data.AppSettings

/**
 * Builds the Xray config the VPN runs: Xray's own TUN inbound on the VpnService file descriptor,
 * the selected server as the "proxy" outbound, DNS through the server, and optional direct routing
 * for Russian sites and the local network.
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

    /** [serverOutbounds] is the server's JSON array: the proxy first, then the hops it dials through. */
    fun build(serverOutbounds: String, settings: AppSettings, tunFd: Int): String {
        val root = JsonObject()
        root.add("log", obj("loglevel" to "warning"))
        root.add("env", obj("xray.tun.fd" to tunFd.toString()))
        root.add("dns", JsonObject().apply {
            addProperty("tag", DNS_IN_TAG)
            addProperty("queryStrategy", "UseIPv4")
            add("servers", arr("https://1.1.1.1/dns-query", "https://8.8.8.8/dns-query"))
        })
        root.add("inbounds", JsonArray().apply {
            add(JsonObject().apply {
                addProperty("tag", TUN_TAG)
                addProperty("protocol", "tun")
                add("settings", JsonObject().apply {
                    addProperty("name", "xray0")
                    addProperty("mtu", TUN_MTU)
                })
                add("sniffing", JsonObject().apply {
                    addProperty("enabled", true)
                    add("destOverride", arr("http", "tls", "quic"))
                    addProperty("routeOnly", true)
                })
            })
        })

        val outbounds = JsonArray()
        val server = JsonParser.parseString(serverOutbounds).asJsonArray
        server.forEachIndexed { index, element ->
            val outbound = element.asJsonObject.deepCopy()
            if (index == 0) outbound.addProperty("tag", PROXY_TAG)
            outbounds.add(outbound)
        }
        outbounds.add(obj("tag" to DIRECT_TAG, "protocol" to "freedom"))
        outbounds.add(obj("tag" to BLOCK_TAG, "protocol" to "blackhole"))
        outbounds.add(obj("tag" to DNS_OUT_TAG, "protocol" to "dns"))
        root.add("outbounds", outbounds)

        val rules = JsonArray()
        // Phone DNS queries reach the TUN on port 53: answer them with Xray's DNS.
        rules.add(JsonObject().apply {
            add("inboundTag", arr(TUN_TAG))
            addProperty("port", "53")
            addProperty("outboundTag", DNS_OUT_TAG)
        })
        // Xray's own DNS lookups go through the server, so the provider cannot tamper with them.
        rules.add(JsonObject().apply {
            add("inboundTag", arr(DNS_IN_TAG))
            addProperty("outboundTag", PROXY_TAG)
        })
        rules.add(JsonObject().apply {
            add("ip", arr(*PRIVATE_IPS.toTypedArray()))
            addProperty("outboundTag", DIRECT_TAG)
        })
        if (settings.ruDirect) {
            rules.add(JsonObject().apply {
                add("domain", arr(*RU_DOMAINS.toTypedArray()))
                addProperty("outboundTag", DIRECT_TAG)
            })
        }
        rules.add(JsonObject().apply {
            addProperty("network", "tcp,udp")
            addProperty("outboundTag", PROXY_TAG)
        })
        root.add("routing", JsonObject().apply {
            addProperty("domainStrategy", "AsIs")
            add("rules", rules)
        })
        return GsonBuilder().disableHtmlEscaping().create().toJson(root)
    }

    /** A config with only the server's outbounds, for pingBatch. */
    fun pingConfig(serverOutbounds: String): String {
        val root = JsonObject()
        root.add("outbounds", JsonParser.parseString(serverOutbounds).asJsonArray.deepCopy())
        return root.toString()
    }

    private fun obj(vararg pairs: Pair<String, String>) = JsonObject().apply {
        pairs.forEach { (k, v) -> addProperty(k, v) }
    }

    private fun arr(vararg values: String) = JsonArray().apply { values.forEach { add(it) } }
}
