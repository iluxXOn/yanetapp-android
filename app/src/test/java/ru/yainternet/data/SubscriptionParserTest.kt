package ru.yainternet.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64

class SubscriptionParserTest {

    /** Stands in for libXray: every "vless://…#Name" line becomes an outbound tagged with its name. */
    private var lastLinksText: String? = null
    private val fakeConvert: (String) -> JsonArray = { text ->
        lastLinksText = text
        JsonArray().apply {
            text.lines().filter { it.contains("://") }.forEach { line ->
                add(JsonObject().apply {
                    addProperty("tag", line.substringAfter('#'))
                    addProperty("protocol", line.substringBefore("://"))
                })
            }
        }
    }
    private val parser = SubscriptionParser(fakeConvert)

    @Test
    fun readsRemnawaveStyleXrayJsonWithRemarksAsNames() {
        val body = """
            [
              {"remarks": "🇪🇪 Эстония", "outbounds": [
                {"tag": "proxy", "protocol": "vless", "settings": {"vnext": []}},
                {"tag": "direct", "protocol": "freedom"},
                {"tag": "block", "protocol": "blackhole"}
              ]},
              {"remarks": "🇳🇱 Нидерланды", "outbounds": [
                {"tag": "proxy", "protocol": "trojan"}
              ]}
            ]
        """.trimIndent()
        val servers = parser.parse("sub1", body)
        assertEquals(listOf("🇪🇪 Эстония", "🇳🇱 Нидерланды"), servers.map { it.name })
        assertEquals(listOf("vless", "trojan"), servers.map { it.protocol })
        assertEquals("proxy", servers[0].pingTag)
        assertTrue(servers.all { it.config != null }, "panel configs are kept whole")
    }

    @Test
    fun keepsBalancerConfigsWholeAndPingsAMemberOfTheBalancer() {
        val body = """
            [{"remarks": "АВТО РЕЖИМ", "outbounds": [
                {"tag": "direct", "protocol": "freedom"},
                {"tag": "node-ee", "protocol": "vless"},
                {"tag": "node-nl", "protocol": "vless"}
              ],
              "observatory": {"subjectSelector": ["node-"]},
              "routing": {
                "balancers": [{"tag": "auto", "selector": ["node-"], "strategy": {"type": "leastPing"}}],
                "rules": [
                  {"domain": ["domain:example.ru"], "outboundTag": "direct"},
                  {"network": "tcp,udp", "balancerTag": "auto"}
                ]
              }
            }]
        """.trimIndent()
        val server = parser.parse("sub", body).single()
        assertEquals("АВТО РЕЖИМ", server.name)
        assertTrue(server.isBalancer)
        assertEquals("node-ee", server.pingTag)
        val config = JsonParser.parseString(server.config).asJsonObject
        assertEquals(2, config.getAsJsonObject("routing").getAsJsonArray("rules").size())
        assertTrue(config.has("observatory"))
    }

    @Test
    fun decodesBase64LinkListsBeforeConverting() {
        val links = "vless://a@h:443?security=reality#Эстония\ntrojan://p@h2:443#Нидерланды"
        val body = Base64.getEncoder().encodeToString(links.toByteArray())
        val servers = parser.parse("sub", body)
        assertEquals(links, lastLinksText)
        assertEquals(listOf("Эстония", "Нидерланды"), servers.map { it.name })
        servers.forEach { server ->
            val proxy = JsonParser.parseString(server.outbounds).asJsonArray[0].asJsonObject
            assertEquals("proxy", proxy.get("tag").asString, "the name moves out of the tag")
        }
    }

    @Test
    fun plainLinkListsGoStraightToTheConverter() {
        val servers = parser.parse("sub", "vless://a@h:443#One\n")
        assertEquals(listOf("One"), servers.map { it.name })
    }

    @Test
    fun idsStayTheSameAcrossUpdatesAndDifferForDuplicates() {
        val body = "vless://a@h:443#Same\nvless://a@h:443#Same"
        val first = parser.parse("sub", body)
        val second = parser.parse("sub", body)
        assertEquals(first.map { it.id }, second.map { it.id })
        assertNotEquals(first[0].id, first[1].id)
    }

    @Test
    fun base64DetectionIgnoresLinksAndHtml() {
        assertNull(SubscriptionParser.decodeBase64List("vless://a@h#x"))
        assertNull(SubscriptionParser.decodeBase64List("<html>Используйте другое приложение</html>"))
        val urlSafe = Base64.getUrlEncoder().withoutPadding().encodeToString("vless://x@y#z".toByteArray())
        assertEquals("vless://x@y#z", SubscriptionParser.decodeBase64List(urlSafe))
    }

    @Test
    fun emptyBodyGivesNoServers() {
        assertTrue(parser.parse("sub", "   ").isEmpty())
    }
}
