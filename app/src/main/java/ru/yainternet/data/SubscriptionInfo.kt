package ru.yainternet.data

import java.util.Base64

/** Account details a panel sends in the subscription response headers (Happ-compatible names). */
data class SubscriptionInfo(
    val title: String? = null,
    val supportUrl: String? = null,
    val webPageUrl: String? = null,
    val announce: String? = null,
    /** Expiry as Unix seconds; null or 0 = no expiry. */
    val expire: Long? = null,
    val uploadBytes: Long? = null,
    val downloadBytes: Long? = null,
    val totalBytes: Long? = null,
    val updateIntervalHours: Int? = null,
) {
    companion object {
        /** Reads the headers; [header] returns a header value by (case-insensitive) name. */
        fun fromHeaders(header: (String) -> String?): SubscriptionInfo {
            val usage = parseUserInfo(header("subscription-userinfo"))
            return SubscriptionInfo(
                title = decodeText(header("profile-title")),
                supportUrl = header("support-url")?.trim()?.takeIf { it.startsWith("http") || it.startsWith("tg:") },
                webPageUrl = header("profile-web-page-url")?.trim()?.takeIf { it.startsWith("http") },
                announce = decodeText(header("announce")),
                expire = usage["expire"]?.takeIf { it > 0 },
                uploadBytes = usage["upload"],
                downloadBytes = usage["download"],
                totalBytes = usage["total"]?.takeIf { it > 0 },
                updateIntervalHours = header("profile-update-interval")?.trim()?.toIntOrNull()?.takeIf { it > 0 },
            )
        }

        /** "upload=1; download=2; total=3; expire=4" -> map of numbers. */
        fun parseUserInfo(value: String?): Map<String, Long> {
            if (value.isNullOrBlank()) return emptyMap()
            return value.split(';', ',').mapNotNull { part ->
                val (key, number) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                val parsed = number.trim().toDoubleOrNull()?.toLong() ?: return@mapNotNull null
                key.trim().lowercase() to parsed
            }.toMap()
        }

        /** Header text may be plain or "base64:<utf-8 base64>". */
        fun decodeText(value: String?): String? {
            val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (!text.startsWith("base64:", ignoreCase = true)) return text
            return try {
                String(Base64.getDecoder().decode(text.substring(7).trim()), Charsets.UTF_8).trim().ifEmpty { null }
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
