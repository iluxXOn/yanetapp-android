package ru.yainternet

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.yainternet.data.DeviceHeaders
import ru.yainternet.data.SubscriptionRepository
import ru.yainternet.update.UpdateChecker

class MiscTest {

    @Test
    fun deviceHeadersMatchHappAndIncy() {
        val headers = DeviceHeaders.build("a1b2c3d4e5f60718", "15", "Pixel 9", "1.0.0")
        assertEquals("a1b2c3d4e5f60718", headers["x-hwid"])
        assertEquals("Android", headers["x-device-os"])
        assertEquals("15", headers["x-ver-os"])
        assertEquals("Pixel 9", headers["x-device-model"])
        assertTrue(headers.getValue("User-Agent").startsWith("YaInternet/1.0.0"))
    }

    @Test
    fun deviceHeadersStayAsciiAndSkipBlanks() {
        val headers = DeviceHeaders.build(null, " ", "Телефон X1", "1.0.0")
        assertNull(headers["x-hwid"])
        assertNull(headers["x-ver-os"])
        assertEquals("X1", headers["x-device-model"])
    }

    @Test
    fun acceptsPlainAndDeepLinkSubscriptionUrls() {
        assertEquals("https://sub.example.com/abc", SubscriptionRepository.normalizeUrl("  https://sub.example.com/abc "))
        assertEquals("https://sub.example.com/abc", SubscriptionRepository.normalizeUrl("yainternet://add/https://sub.example.com/abc"))
        assertNull(SubscriptionRepository.normalizeUrl("happ://crypt/xyz"))
        assertNull(SubscriptionRepository.normalizeUrl("hello"))
    }

    @Test
    fun updatePicksThePhonesAbiThenUniversal() {
        val names = listOf("YaInternet_1.1.0_universal.apk", "YaInternet_1.1.0_arm64-v8a.apk", "YaInternet_1.1.0_armeabi-v7a.apk")
        assertEquals("YaInternet_1.1.0_arm64-v8a.apk", UpdateChecker.pickAsset(names, listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("YaInternet_1.1.0_universal.apk", UpdateChecker.pickAsset(names, listOf("x86_64")))
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateChecker.compareVersions("1.10.0", "1.9.9") > 0)
        assertTrue(UpdateChecker.compareVersions("1.0.0", "1.0.0") == 0)
        assertTrue(UpdateChecker.compareVersions("1.0", "1.0.1") < 0)
    }
}
