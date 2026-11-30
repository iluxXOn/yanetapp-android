package ru.yainternet.data

/**
 * Headers sent with every subscription request, the same ones Happ and INCY send. Panels with a
 * per-device limit (Remnawave HWID) refuse requests that do not identify the device.
 */
object DeviceHeaders {
    const val HWID = "x-hwid"
    const val DEVICE_OS = "x-device-os"
    const val OS_VERSION = "x-ver-os"
    const val DEVICE_MODEL = "x-device-model"
    const val USER_AGENT = "User-Agent"

    fun build(hwid: String?, osVersion: String?, model: String?, appVersion: String): Map<String, String> =
        buildMap {
            put(USER_AGENT, "YaInternet/$appVersion (Android; Xray)")
            hwid.toHeaderValue()?.let { put(HWID, it) }
            put(DEVICE_OS, "Android")
            osVersion.toHeaderValue()?.let { put(OS_VERSION, it) }
            model.toHeaderValue()?.let { put(DEVICE_MODEL, it) }
        }

    /** HTTP header values may only hold printable ASCII. */
    private fun String?.toHeaderValue(): String? =
        this?.filter { it in ' '..'~' }?.trim()?.takeIf { it.isNotEmpty() }
}
