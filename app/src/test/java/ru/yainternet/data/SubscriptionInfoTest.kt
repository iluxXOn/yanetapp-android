package ru.yainternet.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.Base64

class SubscriptionInfoTest {

    @Test
    fun readsHappStyleHeaders() {
        val title = "base64:" + Base64.getEncoder().encodeToString("Я Интернет".toByteArray())
        val headers = mapOf(
            "profile-title" to title,
            "subscription-userinfo" to "upload=100; download=200; total=1000; expire=4082227200",
            "support-url" to "https://t.me/support_bot",
            "announce" to "Новые серверы",
            "profile-update-interval" to "12",
        )
        val info = SubscriptionInfo.fromHeaders { headers[it] }
        assertEquals("Я Интернет", info.title)
        assertEquals(4082227200L, info.expire)
        assertEquals(1000L, info.totalBytes)
        assertEquals(200L, info.downloadBytes)
        assertEquals("https://t.me/support_bot", info.supportUrl)
        assertEquals("Новые серверы", info.announce)
        assertEquals(12, info.updateIntervalHours)
    }

    @Test
    fun zeroMeansNoLimitAndNoExpiry() {
        val info = SubscriptionInfo.fromHeaders { if (it == "subscription-userinfo") "upload=0; download=0; total=0; expire=0" else null }
        assertNull(info.expire)
        assertNull(info.totalBytes)
    }

    @Test
    fun ignoresUnsafeSupportLinks() {
        assertNull(SubscriptionInfo.fromHeaders { if (it == "support-url") "javascript:alert(1)" else null }.supportUrl)
    }

    @Test
    fun badBase64TitleIsDropped() {
        assertNull(SubscriptionInfo.decodeText("base64:%%%"))
    }
}
