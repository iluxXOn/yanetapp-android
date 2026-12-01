package ru.yainternet.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.yainternet.data.AppSettings
import ru.yainternet.data.Server

class XrayConfigBuilderTest {
    private val linkServer = Server(
        id = "1", name = "Link", protocol = "vless",
        outbounds = """[{"tag":"proxy","protocol":"vless","settings":{}},{"tag":"hop","protocol":"shadowsocks"}]""",
    )

    private val panelConfig = """
        {"remarks": "АВТО РЕЖИМ",
         "inbounds": [{"tag": "socks", "protocol": "socks", "port": 10808}],
         "api": {"tag": "api", "services": ["StatsService"]},
         "outbounds": [
           {"tag": "node-ee", "protocol": "vless"},
           {"tag": "node-nl", "protocol": "vless"},
           {"tag": "direct", "protocol": "freedom"},
           {"tag": "block", "protocol": "blackhole"}
         ],
         "observatory": {"subjectSelector": ["node-"]},
         "routing": {
           "domainStrategy": "IPIfNonMatch",
           "balancers": [{"tag": "auto", "selector": ["node-"]}],
           "rules": [
             {"inboundTag": ["socks"], "domain": ["geosite:google"], "balancerTag": "auto"},
             {"domain": ["domain:direct-host.ru"], "outboundTag": "direct"},
             {"network": "tcp,udp", "balancerTag": "auto"}
           ]
         }}
    """.trimIndent()
    private val panelServer = Server(
        id = "2", name = "АВТО РЕЖИМ", protocol = Server.PROTOCOL_BALANCER, outbounds = "[]",
        config = panelConfig, pingTag = "node-ee",
    )

    private fun build(server: Server = linkServer, settings: AppSettings = AppSettings(), geo: String? = null): JsonObject =
        JsonParser.parseString(XrayConfigBuilder.build(server, settings, tunFd = 42, geoDir = geo)).asJsonObject

    private fun rules(config: JsonObject) = config.getAsJsonObject("routing").getAsJsonArray("rules").map { it.asJsonObject }

    @Test
    fun runsXrayOwnTunOnTheVpnDescriptor() {
        val config = build()
        assertEquals("42", config.getAsJsonObject("env").get("xray.tun.fd").asString)
        val inbounds = config.getAsJsonArray("inbounds")
        assertEquals(1, inbounds.size())
        assertEquals("tun", inbounds[0].asJsonObject.get("protocol").asString)
    }

    @Test
    fun linkServerIsTheFirstOutbound() {
        val tags = build().getAsJsonArray("outbounds").map { it.asJsonObject.get("tag").asString }
        assertEquals(listOf("proxy", "hop", "direct", "block", "dns-out"), tags)
    }

    @Test
    fun dnsIsAnsweredByXray() {
        val dnsHijack = rules(build()).first()
        assertEquals("53", dnsHijack.get("port").asString)
        assertEquals("dns-out", dnsHijack.get("outboundTag").asString)
    }

    @Test
    fun panelConfigKeepsBalancerObservatoryAndItsOwnRules() {
        val config = build(panelServer, AppSettings(ruDirect = false))
        assertTrue(config.has("observatory"))
        assertEquals("auto", config.getAsJsonObject("routing").getAsJsonArray("balancers")[0].asJsonObject.get("tag").asString)
        assertEquals("IPIfNonMatch", config.getAsJsonObject("routing").get("domainStrategy").asString)
        val all = rules(config)
        assertTrue(all.any { it.getAsJsonArray("domain")?.any { d -> d.asString == "domain:direct-host.ru" } == true })
        assertEquals("auto", all.last().get("balancerTag").asString, "the panel's catch-all stays last")
    }

    @Test
    fun panelConfigRulesForItsInboundsNowApplyToTheTun() {
        val googleRule = rules(build(panelServer)).first { it.getAsJsonArray("domain")?.any { d -> d.asString == "geosite:google" } == true }
        assertEquals(listOf("tun"), googleRule.getAsJsonArray("inboundTag").map { it.asString })
    }

    @Test
    fun panelConfigReusesItsDirectOutboundAndDropsTheApi() {
        val config = build(panelServer)
        assertNull(config.get("api"))
        assertNull(config.get("remarks"))
        val tags = config.getAsJsonArray("outbounds").map { it.asJsonObject.get("tag").asString }
        assertEquals(listOf("node-ee", "node-nl", "direct", "block", "dns-out"), tags)
        val ruRule = rules(config).first { it.getAsJsonArray("domain")?.any { d -> d.asString == "domain:ru" } == true }
        assertEquals("direct", ruRule.get("outboundTag").asString)
    }

    @Test
    fun geoDatabasesWidenRussianDirectRouting() {
        val config = build(geo = "/data/geo")
        assertEquals("/data/geo", config.getAsJsonObject("env").get("xray.location.asset").asString)
        assertTrue(rules(config).any { it.getAsJsonArray("ip")?.any { ip -> ip.asString == "geoip:ru" } == true })
        val noGeo = build()
        assertFalse(rules(noGeo).any { it.getAsJsonArray("ip")?.any { ip -> ip.asString == "geoip:ru" } == true })
    }

    @Test
    fun russianSitesGoDirectOnlyWhenEnabled() {
        fun hasRuRule(config: JsonObject) = rules(config)
            .any { rule -> rule.getAsJsonArray("domain")?.any { it.asString == "domain:ru" } == true }
        assertTrue(hasRuRule(build(settings = AppSettings(ruDirect = true))))
        assertFalse(hasRuRule(build(settings = AppSettings(ruDirect = false))))
    }

    @Test
    fun knowsWhenGeoDatabasesAreNeeded() {
        assertTrue(XrayConfigBuilder.needsGeoData(panelServer, AppSettings(ruDirect = false)))
        assertFalse(XrayConfigBuilder.needsGeoData(linkServer, AppSettings(ruDirect = false)))
        assertTrue(XrayConfigBuilder.needsGeoData(linkServer, AppSettings(ruDirect = true)))
    }
}
