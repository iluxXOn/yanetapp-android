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
        val first = JsonParser.parseString(servers[0].outbounds).asJsonArray
        assertEquals(1, first.size(), "direct/block outbounds are not part of the server")
        assertEquals("proxy", first[0].asJsonObject.get("tag").asString)
    }

    @Test
    fun keepsTheDialerProxyChain() {
        val body = """
            {"remarks": "Chain", "outbounds": [
              {"tag": "proxy", "protocol": "vless", "streamSettings": {"sockopt": {"dialerProxy": "hop"}}},
              {"tag": "hop", "protocol": "shadowsocks"},
              {"tag": "direct", "protocol": "freedom"}
            ]}
        """.trimIndent()
        val outbounds = JsonParser.parseString(parser.parse("s", body).single().outbounds).asJsonArray
        assertEquals(listOf("proxy", "hop"), outbounds.map { it.asJsonObject.get("tag").asString })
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
