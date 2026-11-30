package ru.yainternet.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.yainternet.data.AppSettings

class XrayConfigBuilderTest {
    private val server = """[{"tag":"proxy","protocol":"vless","settings":{}},{"tag":"hop","protocol":"shadowsocks"}]"""

    private fun build(settings: AppSettings = AppSettings()): JsonObject =
        JsonParser.parseString(XrayConfigBuilder.build(server, settings, tunFd = 42)).asJsonObject

    @Test
    fun runsXrayOwnTunOnTheVpnDescriptor() {
        val config = build()
        assertEquals("42", config.getAsJsonObject("env").get("xray.tun.fd").asString)
        val tun = config.getAsJsonArray("inbounds")[0].asJsonObject
        assertEquals("tun", tun.get("protocol").asString)
        assertEquals("tun", tun.get("tag").asString)
    }

    @Test
    fun proxyIsFirstSoUnmatchedTrafficUsesTheServer() {
        val tags = build().getAsJsonArray("outbounds").map { it.asJsonObject.get("tag").asString }
        assertEquals(listOf("proxy", "hop", "direct", "block", "dns-out"), tags)
    }

    @Test
    fun dnsIsAnsweredByXrayAndResolvedThroughTheServer() {
        val rules = build().getAsJsonObject("routing").getAsJsonArray("rules").map { it.asJsonObject }
        val dnsHijack = rules.first { it.get("outboundTag").asString == "dns-out" }
        assertEquals("53", dnsHijack.get("port").asString)
        val dnsIn = rules.first { it.getAsJsonArray("inboundTag")?.firstOrNull()?.asString == "dns-in" }
        assertEquals("proxy", dnsIn.get("outboundTag").asString)
    }

    @Test
    fun russianSitesGoDirectOnlyWhenEnabled() {
        fun hasRuRule(config: JsonObject) = config.getAsJsonObject("routing").getAsJsonArray("rules")
            .any { rule -> rule.asJsonObject.getAsJsonArray("domain")?.any { it.asString == "domain:ru" } == true }
        assertTrue(hasRuRule(build(AppSettings(ruDirect = true))))
        assertFalse(hasRuRule(build(AppSettings(ruDirect = false))))
    }

    @Test
    fun pingConfigHoldsOnlyTheServer() {
        val config = JsonParser.parseString(XrayConfigBuilder.pingConfig(server)).asJsonObject
        assertEquals(setOf("outbounds"), config.keySet())
        assertEquals(2, config.getAsJsonArray("outbounds").size())
    }
}
